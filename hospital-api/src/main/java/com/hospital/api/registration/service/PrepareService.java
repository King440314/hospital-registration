package com.hospital.api.registration.service;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.api.registration.dto.PrepareResponse;
import com.hospital.api.registration.mapper.BlacklistMapper;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.api.user.entity.SysUser;
import com.hospital.api.user.mapper.SysUserMapper;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.stock.RedisKey;
import com.hospital.common.stock.SlotStockRepository;
import com.hospital.common.web.UserContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 抢号前置校验（prepare）：只做准入和发凭证，**不扣库存、不落单**。
 * <p>
 * 校验顺序是接口文档 4.4 写的六条，顺序不能换，因为错误码语义要对得上：
 * 登录态（拦截器已保证）→ 实名（40300）→ 黑名单（40904）→ 限购（40903）
 * → 重复挂号（40902）→ 号源状态（40905）→ Redis 余量（40901）。
 * <p>
 * 三个设计取舍：
 * <ol>
 *   <li><b>限购用 DB 计数，不用 Redis 计数器</b>：DB 里 {@code active_flag=1} 的单数是权威，
 *       退号/取消天然不计入；Redis 计数器要和回补双写，容易不一致。</li>
 *   <li><b>prepare 允许多发 token</b>：用户刷新页面就会再发一个，旧 token 到期自然失效。
 *       真正防重复靠 12/09 的 {@code user:hold} Lua 判重 + {@code uk_user_schedule} 唯一索引。</li>
 *   <li><b>不在这里查 user:hold</b>：占位集合是 12/09 落库后写的，prepare 阶段还没有，
 *       在这里查只会误导（看起来"没人占位"）。</li>
 * </ol>
 */
@Service
public class PrepareService {

    private static final Logger log = LoggerFactory.getLogger(PrepareService.class);

    /** 凭证有效期，与接口文档一致 */
    private static final int TOKEN_TTL_SECONDS = 300;

    private static final String STATUS_OPEN = "OPEN";

    private final SysUserMapper userMapper;
    private final BlacklistMapper blacklistMapper;
    private final RegistrationMapper registrationMapper;
    private final ScheduleService scheduleService;
    private final SlotStockRepository stockRepository;
    private final StringRedisTemplate redis;

    private final int dailyLimit;
    private final int sameDoctorLimit;
    private final int sameDepartmentLimit;

    public PrepareService(SysUserMapper userMapper,
                          BlacklistMapper blacklistMapper,
                          RegistrationMapper registrationMapper,
                          ScheduleService scheduleService,
                          SlotStockRepository stockRepository,
                          StringRedisTemplate redis,
                          @Value("${hospital.limit.daily:3}") int dailyLimit,
                          @Value("${hospital.limit.same-doctor:1}") int sameDoctorLimit,
                          @Value("${hospital.limit.same-department:1}") int sameDepartmentLimit) {
        this.userMapper = userMapper;
        this.blacklistMapper = blacklistMapper;
        this.registrationMapper = registrationMapper;
        this.scheduleService = scheduleService;
        this.stockRepository = stockRepository;
        this.redis = redis;
        this.dailyLimit = dailyLimit;
        this.sameDoctorLimit = sameDoctorLimit;
        this.sameDepartmentLimit = sameDepartmentLimit;
    }

    public PrepareResponse prepare(Long scheduleId) {
        Long userId = UserContext.userId();
        if (userId == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "请先登录");
        }

        // 1. 实名认证（用例 1a：40300，不是 409）
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "登录用户不存在");
        }
        if (!Integer.valueOf(1).equals(user.getRealNameVerified())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "请先完成实名认证");
        }

        // 2. 黑名单
        if (blacklistMapper.countActive(userId, LocalDateTime.now()) > 0) {
            throw BizException.of(ErrorCode.BLACKLISTED, "账号存在爽约记录，暂时无法挂号");
        }

        // 3. 号源存在性与信息（限购判断需要日期/医生/科室）
        ScheduleVO slot = scheduleService.detail(scheduleId);
        if (slot.getWorkDate() == null) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "号源数据异常：缺少就诊日期");
        }

        // 4. 限购：同医生同日 ≤ N、同科室同日 ≤ N、同日总数 ≤ N
        if (registrationMapper.countActiveByDoctor(userId, slot.getDoctorId(), slot.getWorkDate())
                >= sameDoctorLimit) {
            throw BizException.of(ErrorCode.LIMIT_EXCEEDED,
                    "同一医生同一天只能挂 " + sameDoctorLimit + " 个号");
        }
        if (registrationMapper.countActiveByDepartment(userId, slot.getDepartmentId(), slot.getWorkDate())
                >= sameDepartmentLimit) {
            throw BizException.of(ErrorCode.LIMIT_EXCEEDED,
                    "同一科室同一天只能挂 " + sameDepartmentLimit + " 个号");
        }
        if (registrationMapper.countActiveByDate(userId, slot.getWorkDate()) >= dailyLimit) {
            throw BizException.of(ErrorCode.LIMIT_EXCEEDED,
                    "同一天最多挂 " + dailyLimit + " 个号");
        }

        // 5. 重复挂号
        if (registrationMapper.countActiveBySchedule(userId, scheduleId) > 0) {
            throw BizException.of(ErrorCode.DUPLICATE_REGISTRATION, "你已挂过该号源");
        }

        // 6. 号源状态与放号时间
        if (!STATUS_OPEN.equals(slot.getStatus())) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "号源当前不可预约：" + slot.getStatus());
        }
        if (slot.getOpenTime() != null && LocalDateTime.now().isBefore(slot.getOpenTime())) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "尚未到放号时间");
        }

        // 7. Redis 余量：null = 未预热（运维/配置问题），0 = 售罄（业务事实），两者文案必须区分
        Integer stock = stockRepository.remaining(scheduleId);
        if (stock == null) {
            log.warn("号源未预热就收到 prepare 请求 scheduleId={} userId={}", scheduleId, userId);
            throw BizException.of(ErrorCode.NO_STOCK, "号源尚未放号，请稍后再试");
        }
        if (stock <= 0) {
            throw BizException.of(ErrorCode.NO_STOCK, "号源已约满");
        }

        // 8. 发凭证：SETNX + 300s，值为 userId:scheduleId（12/09 消费时要校验归属）
        String token = UUID.randomUUID().toString().replace("-", "");
        Boolean created = redis.opsForValue().setIfAbsent(
                RedisKey.ticket(token),
                userId + ":" + scheduleId,
                Duration.ofSeconds(TOKEN_TTL_SECONDS));
        if (!Boolean.TRUE.equals(created)) {
            // UUID 碰撞的概率可以忽略，发生就说明 Redis 异常，让客户端重试
            log.error("抢号凭证写入失败 scheduleId={} userId={}", scheduleId, userId);
            throw BizException.of(ErrorCode.SYSTEM_ERROR, "生成抢号凭证失败，请重试");
        }

        log.info("prepare 通过 scheduleId={} userId={} stock={} token={}",
                scheduleId, userId, stock, token);
        return new PrepareResponse(
                token,
                scheduleId,
                TOKEN_TTL_SECONDS,
                slot.getPrice(),
                slot.getRegType(),
                slot.getDoctorName(),
                slot.getDepartmentName(),
                slot.getWorkDate(),
                slot.getPeriod());
    }
}
