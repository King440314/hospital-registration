package com.hospital.api.waitlist.service;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.api.registration.mapper.BlacklistMapper;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.api.user.entity.SysUser;
import com.hospital.api.user.mapper.SysUserMapper;
import com.hospital.api.waitlist.dto.WaitlistItemResponse;
import com.hospital.api.waitlist.dto.WaitlistJoinResponse;
import com.hospital.api.waitlist.dto.WaitlistNotificationResponse;
import com.hospital.api.waitlist.entity.Waitlist;
import com.hospital.api.waitlist.mapper.WaitlistMapper;
import com.hospital.common.enums.WaitlistStatus;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.stock.RedisKey;
import com.hospital.common.stock.SlotStockRepository;
import com.hospital.common.web.UserContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 候补队列（Redis ZSet + MySQL 记录）。
 * <p>
 * 设计口径：
 * <ol>
 *   <li><b>MySQL 存记录</b>：waitlistId、状态、通知时间留痕；唯一索引
 *       {@code (user_id, schedule_id, active_flag)} 保证一人一号源一条有效候补。</li>
 *   <li><b>Redis ZSet 存顺序</b>：{@code waitlist:{scheduleId}}，member=userId，
 *       score=入队毫秒时间戳；位置用 ZRANK + 1 计算；TTL 到就诊日次日 23:59:59。</li>
 *   <li><b>准入</b>：已实名、未进黑名单、号源 OPEN 且未过期、未持有该号源有效挂号单、
 *       Redis 余量为 0（售罄）才可候补；未预热（null）与售罄（<=0）分开提示。</li>
 *   <li><b>幂等</b>：重复加入返回原记录与当前排名；重复取消返回成功；
 *       抢到号后 best-effort 置 FULFILLED 并 ZREM，失败不影响下单。</li>
 *   <li><b>通知采用轮询</b>：退号/超时回补后由 {@link WaitlistNotifyService}
 *       异步把队首 N 人置 NOTIFIED，前端轮询 {@code GET /waitlist/notifications}；
 *       5 分钟过期后在查询/下一次扫描时惰性重置回 WAITING。</li>
 * </ol>
 */
@Service
public class WaitlistService {

    private static final Logger log = LoggerFactory.getLogger(WaitlistService.class);

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String STATUS_OPEN = "OPEN";
    private static final String STATUS_WAITING = WaitlistStatus.WAITING.name();
    private static final String STATUS_FULFILLED = WaitlistStatus.FULFILLED.name();
    private static final String STATUS_CANCELLED = WaitlistStatus.CANCELLED.name();
    private static final int ACTIVE_FLAG = 1;

    private final WaitlistMapper waitlistMapper;
    private final SysUserMapper userMapper;
    private final BlacklistMapper blacklistMapper;
    private final RegistrationMapper registrationMapper;
    private final ScheduleService scheduleService;
    private final SlotStockRepository stockRepository;
    private final StringRedisTemplate redis;
    private final TransactionTemplate transactionTemplate;

    private final int notifyWindowMinutes;

    public WaitlistService(WaitlistMapper waitlistMapper,
                           SysUserMapper userMapper,
                           BlacklistMapper blacklistMapper,
                           RegistrationMapper registrationMapper,
                           ScheduleService scheduleService,
                           SlotStockRepository stockRepository,
                           StringRedisTemplate redis,
                           TransactionTemplate transactionTemplate,
                           @Value("${hospital.waitlist.notify-window-minutes:5}") int notifyWindowMinutes) {
        this.waitlistMapper = waitlistMapper;
        this.userMapper = userMapper;
        this.blacklistMapper = blacklistMapper;
        this.registrationMapper = registrationMapper;
        this.scheduleService = scheduleService;
        this.stockRepository = stockRepository;
        this.redis = redis;
        this.transactionTemplate = transactionTemplate;
        this.notifyWindowMinutes = notifyWindowMinutes;
    }

    /**
     * 加入候补。只有售罄（Redis 余量 <= 0）的 OPEN 号源可加入；重复加入幂等。
     */
    @SuppressWarnings("PMD.MethodTooLongRule")
    public WaitlistJoinResponse join(Long scheduleId) {
        Long userId = requireLogin();
        if (scheduleId == null || scheduleId <= 0) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "号源 ID 不合法");
        }

        // 1. 实名认证（与 prepare 口径一致：40300）
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "登录用户不存在");
        }
        if (!Integer.valueOf(1).equals(user.getRealNameVerified())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "请先完成实名认证");
        }
        // 2. 黑名单（与 prepare 口径一致：40904）
        if (blacklistMapper.countActive(userId, LocalDateTime.now()) > 0) {
            throw BizException.of(ErrorCode.BLACKLISTED, "账号存在爽约记录，暂时无法挂号");
        }

        // 3. 号源存在与状态
        ScheduleVO slot = scheduleService.detail(scheduleId);
        if (!STATUS_OPEN.equals(slot.getStatus())) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "号源当前不可候补：" + slot.getStatus());
        }
        if (slot.getWorkDate() == null || slot.getWorkDate().isBefore(LocalDate.now())) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "号源就诊日期已过，不能候补");
        }

        // 4. 已持有该号源有效挂号单，无需候补
        if (registrationMapper.countActiveBySchedule(userId, scheduleId) > 0) {
            throw BizException.of(ErrorCode.DUPLICATE_REGISTRATION, "你已挂过该号源，无需候补");
        }

        // 5. 幂等：已在候补中直接返回原记录与当前排名
        Waitlist exist = waitlistMapper.selectActiveByUserAndSchedule(userId, scheduleId);
        if (exist != null) {
            log.info("重复加入候补，幂等返回 waitlistId={} scheduleId={} userId={} status={}",
                    exist.getId(), scheduleId, userId, exist.getStatus());
            return toJoinResponse(exist, slot);
        }

        // 6. 只有售罄才可候补：null = 未预热（运维问题），>0 = 有余量应直接预约
        Integer stock = stockRepository.remaining(scheduleId);
        if (stock == null) {
            log.warn("号源未预热就收到候补请求 scheduleId={} userId={}", scheduleId, userId);
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "号源尚未放号，暂不能加入候补");
        }
        if (stock > 0) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "当前号源有余量，请直接预约");
        }

        // 7. 事务内落库（事务外再写 Redis，失败要补偿 DB）
        Waitlist record = new Waitlist();
        record.setUserId(userId);
        record.setScheduleId(scheduleId);
        record.setStatus(STATUS_WAITING);
        record.setActiveFlag(ACTIVE_FLAG);
        LocalDateTime now = LocalDateTime.now();
        record.setCreateTime(now);
        try {
            transactionTemplate.executeWithoutResult(status -> waitlistMapper.insert(record));
        } catch (DuplicateKeyException dup) {
            // 并发重复加入：唯一索引兜底，返回已存在的那条
            Waitlist existing = waitlistMapper.selectActiveByUserAndSchedule(userId, scheduleId);
            if (existing != null) {
                log.info("并发重复加入候补，返回已存在记录 waitlistId={}", existing.getId());
                return toJoinResponse(existing, slot);
            }
            throw dup;
        }

        // 8. 写 ZSet：member=userId，score=入队时间毫秒；失败补偿 DB 并报错
        String key = RedisKey.waitlist(scheduleId);
        String member = String.valueOf(userId);
        long score = now.atZone(ZONE).toInstant().toEpochMilli();
        try {
            redis.opsForZSet().add(key, member, score);
            redis.expireAt(key, Date.from(SlotStockRepository.deadlineOf(slot.getWorkDate())));
        } catch (Exception ex) {
            log.error("候补 ZSet 写入失败，回滚 DB 记录 waitlistId={} scheduleId={} userId={}",
                    record.getId(), scheduleId, userId, ex);
            try {
                waitlistMapper.cancel(record.getId(), userId);
            } catch (Exception rollbackEx) {
                log.error("候补 DB 补偿取消失败 waitlistId={}", record.getId(), rollbackEx);
            }
            throw BizException.of(ErrorCode.SYSTEM_ERROR, "加入候补失败，请重试");
        }

        Long rank = redis.opsForZSet().rank(key, member);
        Integer position = rank == null ? null : rank.intValue() + 1;
        log.info("加入候补成功 waitlistId={} scheduleId={} userId={} position={}",
                record.getId(), scheduleId, userId, position);
        return new WaitlistJoinResponse(record.getId(), scheduleId, position, STATUS_WAITING);
    }

    /**
     * 取消候补：仅本人；重复取消/已抢到号均为幂等成功。
     */
    public void cancel(Long waitlistId) {
        Long userId = requireLogin();
        if (waitlistId == null || waitlistId <= 0) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "候补记录 ID 不合法");
        }
        Waitlist row = waitlistMapper.selectById(waitlistId);
        if (row == null || !userId.equals(row.getUserId())) {
            throw BizException.of(ErrorCode.NOT_FOUND, "候补记录不存在");
        }
        if (isFinished(row.getStatus())) {
            log.info("重复取消候补，幂等返回 waitlistId={} status={}", waitlistId, row.getStatus());
            return;
        }

        int rows = waitlistMapper.cancel(waitlistId, userId);
        if (rows == 0) {
            // 并发下已被取消或已抢到号
            Waitlist latest = waitlistMapper.selectById(waitlistId);
            if (latest != null && isFinished(latest.getStatus())) {
                log.info("并发取消候补，幂等返回 waitlistId={} status={}", waitlistId, latest.getStatus());
                return;
            }
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "候补状态已变化，请刷新后重试");
        }

        try {
            redis.opsForZSet().remove(RedisKey.waitlist(row.getScheduleId()), String.valueOf(userId));
        } catch (Exception ex) {
            // DB 已取消，ZSet 残留由通知扫描清理（查不到有效记录时 ZREM）
            log.error("取消候补后 ZSet 移除失败 waitlistId={} scheduleId={} userId={}",
                    waitlistId, row.getScheduleId(), userId, ex);
        }
        log.info("取消候补成功 waitlistId={} scheduleId={} userId={}", waitlistId, row.getScheduleId(), userId);
    }

    /**
     * 我的有效候补列表。过期的 NOTIFIED 先惰性重置回 WAITING。
     */
    public List<WaitlistItemResponse> listMine() {
        Long userId = requireLogin();
        LocalDateTime now = LocalDateTime.now();
        waitlistMapper.resetExpiredByUser(userId, now);

        List<Waitlist> rows = waitlistMapper.selectActiveByUser(userId);
        List<WaitlistItemResponse> result = new ArrayList<>(rows.size());
        for (Waitlist row : rows) {
            ScheduleVO slot = safeDetail(row.getScheduleId());
            Integer position = positionOf(row.getScheduleId(), userId);
            result.add(new WaitlistItemResponse(
                    row.getId(),
                    row.getScheduleId(),
                    slot == null ? null : slot.getDoctorName(),
                    slot == null ? null : slot.getWorkDate(),
                    slot == null ? null : slot.getPeriod(),
                    position,
                    row.getStatus(),
                    row.getCreateTime(),
                    row.getNotifyTime(),
                    row.getNotifyExpireTime()));
        }
        return result;
    }

    /**
     * 捡漏通知轮询：返回当前用户 5 分钟窗口内有效的 NOTIFIED 记录。
     */
    public List<WaitlistNotificationResponse> notifications() {
        Long userId = requireLogin();
        LocalDateTime now = LocalDateTime.now();
        waitlistMapper.resetExpiredByUser(userId, now);

        List<Waitlist> rows = waitlistMapper.selectActiveNotifications(userId, now);
        List<WaitlistNotificationResponse> result = new ArrayList<>(rows.size());
        for (Waitlist row : rows) {
            ScheduleVO slot = safeDetail(row.getScheduleId());
            String doctorName = slot == null ? null : slot.getDoctorName();
            String workDate = slot == null || slot.getWorkDate() == null ? null : slot.getWorkDate().toString();
            String period = slot == null ? null : slot.getPeriod();
            String message = String.format("%s %s %s 有号源释放，请在 %d 分钟内预约",
                    doctorName == null ? "号源" : doctorName,
                    workDate == null ? "" : workDate,
                    period == null ? "" : period,
                    notifyWindowMinutes);
            result.add(new WaitlistNotificationResponse(
                    row.getId(),
                    row.getScheduleId(),
                    doctorName,
                    slot == null ? null : slot.getWorkDate(),
                    period,
                    row.getNotifyTime(),
                    row.getNotifyExpireTime(),
                    message));
        }
        return result;
    }

    /**
     * 抢到号后的候补清理：FULFILLED + 移出 ZSet。best-effort，失败只记日志。
     * 由 OrderService 在下单事务提交后调用；重复调用无副作用。
     */
    public void onOrderFulfilled(Long userId, Long scheduleId) {
        try {
            int rows = waitlistMapper.fulfill(userId, scheduleId);
            redis.opsForZSet().remove(RedisKey.waitlist(scheduleId), String.valueOf(userId));
            if (rows > 0) {
                log.info("候补已履约 scheduleId={} userId={}", scheduleId, userId);
            }
        } catch (Exception ex) {
            log.error("候补履约清理失败 scheduleId={} userId={}", scheduleId, userId, ex);
        }
    }

    private WaitlistJoinResponse toJoinResponse(Waitlist row, ScheduleVO slot) {
        Long userId = row.getUserId();
        String key = RedisKey.waitlist(row.getScheduleId());
        String member = String.valueOf(userId);
        Long rank = redis.opsForZSet().rank(key, member);
        if (rank == null) {
            // 修复：DB 有效但 ZSet 缺失（例如 Redis 重启），按原始入队时间补回
            LocalDateTime base = row.getCreateTime() == null ? LocalDateTime.now() : row.getCreateTime();
            try {
                redis.opsForZSet().add(key, member, base.atZone(ZONE).toInstant().toEpochMilli());
                redis.expireAt(key, Date.from(SlotStockRepository.deadlineOf(slot.getWorkDate())));
                rank = redis.opsForZSet().rank(key, member);
            } catch (Exception ex) {
                log.error("候补 ZSet 修复失败 waitlistId={} scheduleId={} userId={}",
                        row.getId(), row.getScheduleId(), userId, ex);
            }
        }
        return new WaitlistJoinResponse(row.getId(), row.getScheduleId(),
                rank == null ? null : rank.intValue() + 1, row.getStatus());
    }

    private Integer positionOf(Long scheduleId, Long userId) {
        try {
            Long rank = redis.opsForZSet().rank(RedisKey.waitlist(scheduleId), String.valueOf(userId));
            return rank == null ? null : rank.intValue() + 1;
        } catch (Exception ex) {
            log.warn("查询候补位置失败 scheduleId={} userId={}", scheduleId, userId, ex);
            return null;
        }
    }

    /** 号源不存在/查询异常时降级为 null，不阻断我的候补列表 */
    private ScheduleVO safeDetail(Long scheduleId) {
        try {
            return scheduleService.detail(scheduleId);
        } catch (RuntimeException ex) {
            log.warn("候补记录补全号源信息失败 scheduleId={}", scheduleId);
            return null;
        }
    }

    private boolean isFinished(String status) {
        return STATUS_CANCELLED.equals(status) || STATUS_FULFILLED.equals(status);
    }

    private Long requireLogin() {
        Long userId = UserContext.userId();
        if (userId == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "请先登录");
        }
        return userId;
    }
}
