package com.hospital.api.registration.service;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.api.registration.dto.CreateOrderRequest;
import com.hospital.api.registration.dto.CreateOrderResponse;
import com.hospital.api.registration.entity.Registration;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.api.registration.mq.OrderDelaySender;
import com.hospital.api.user.entity.PatientProfile;
import com.hospital.api.user.mapper.PatientProfileMapper;
import com.hospital.api.waitlist.service.WaitlistService;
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
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 下单（核心链路）：一次性消费 token → Lua 原子预扣 → 本地事务落库 → 失败回补 → 提交后发延迟消息。
 * <p>
 * <b>顺序是设计决定，不是实现细节</b>：
 * <ol>
 *   <li>先 Redis 后 DB：最坏情况是"少卖一个号"，对账能把 Redis 拉回来；
 *       反过来（先 DB 后 Redis）会产生"已售但用户拿不到号"，只能人工介入。</li>
 *   <li>Redis 扣减放在事务外：Lua 不是事务资源，放进事务只会让人误以为能一起回滚。</li>
 *   <li>事务失败必须显式回补：这里用 try/catch 主动 {@code release}，
 *       不依赖"对账兜底"——对账是最后一道，不是第一道。</li>
 *   <li>消息在事务<b>提交之后</b>发：事务内发消息会出现"消息发出去了、事务回滚了"。</li>
 * </ol>
 * 并发正确性的三道防线：Redis Lua 原子预扣（性能）、唯一索引 {@code uk_user_schedule}
 * （数据正确性，兜住击穿 Lua 的极端情况）、对账 Job（最终一致）。
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private static final String STATUS_PENDING_PAY = "PENDING_PAY";
    private static final String STATUS_OPEN = "OPEN";
    private static final int ACTIVE_FLAG = 1;
    private static final String TICKET_SEPARATOR = ":";
    private static final DateTimeFormatter ORDER_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final RegistrationMapper registrationMapper;
    private final PatientProfileMapper profileMapper;
    private final ScheduleService scheduleService;
    private final SlotStockRepository stockRepository;
    private final StringRedisTemplate redis;
    private final TransactionTemplate transactionTemplate;
    private final OrderDelaySender delaySender;
    private final WaitlistService waitlistService;
    private final RegistrationLimitService limitService;

    /** 支付截止窗口，可配置：生产 30 分钟，自测可临时改成 1 分钟 */
    private final int payTimeoutMinutes;
    private final long payTimeoutSeconds;

    public OrderService(RegistrationMapper registrationMapper,
                        PatientProfileMapper profileMapper,
                        ScheduleService scheduleService,
                        SlotStockRepository stockRepository,
                        StringRedisTemplate redis,
                        TransactionTemplate transactionTemplate,
                        OrderDelaySender delaySender,
                        WaitlistService waitlistService,
                        RegistrationLimitService limitService,
                        @Value("${hospital.order.pay-timeout-minutes:30}") int payTimeoutMinutes) {
        this.registrationMapper = registrationMapper;
        this.profileMapper = profileMapper;
        this.scheduleService = scheduleService;
        this.stockRepository = stockRepository;
        this.redis = redis;
        this.transactionTemplate = transactionTemplate;
        this.delaySender = delaySender;
        this.waitlistService = waitlistService;
        this.limitService = limitService;
        this.payTimeoutMinutes = payTimeoutMinutes;
        this.payTimeoutSeconds = payTimeoutMinutes * 60L;
    }

    /** 下单主流程：核心步骤按接口文档顺序线性展开，便于对照与排障；分支由单测覆盖。 */
    @SuppressWarnings("PMD.MethodTooLongRule")
    public CreateOrderResponse create(CreateOrderRequest request) {
        Long userId = UserContext.userId();
        if (userId == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "请先登录");
        }

        // ① 幂等：先 Redis（只存 orderNo），未命中回库查 idempotent_key
        Registration exist = findByIdempotentKeyFast(request.idempotentKey());
        if (exist != null) {
            checkIdempotentScope(exist, userId, request);
            log.info("下单幂等命中 orderNo={} idempotentKey={}", exist.getOrderNo(), request.idempotentKey());
            return toResponse(exist);
        }

        // ② 就诊人一律以实名档案为准
        PatientProfile profile = profileMapper.selectByUserId(userId);
        if (profile == null) {
            throw BizException.of(ErrorCode.FORBIDDEN, "请先完成实名认证");
        }
        checkPatientConsistency(request, profile);

        // ③ 一次性消费 token（GETDEL：读与删在同一次往返里完成）
        consumeTicket(request.token(), userId, request.scheduleId());

        // ④ 号源信息与状态
        ScheduleVO slot = scheduleService.detail(request.scheduleId());
        if (!STATUS_OPEN.equals(slot.getStatus())) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "号源当前不可预约：" + slot.getStatus());
        }

        // ⑤ Lua 原子预扣（事务外）
        Instant deadline = SlotStockRepository.deadlineOf(slot.getWorkDate());
        SlotStockRepository.HoldOutcome held = stockRepository.hold(slot.getScheduleId(), userId, deadline);
        if (held != SlotStockRepository.HoldOutcome.OK) {
            // 预扣失败也可能是"重复提交"：先按幂等键回查，命中就返回原单而不是报错
            Registration replay = findByIdempotentKeyFast(request.idempotentKey());
            if (replay != null) {
                checkIdempotentScope(replay, userId, request);
                log.info("预扣未成功但命中幂等，返回原单 orderNo={} outcome={}", replay.getOrderNo(), held);
                return toResponse(replay);
            }
            if (held == SlotStockRepository.HoldOutcome.SOLD_OUT) {
                throw BizException.of(ErrorCode.NO_STOCK, "号源已约满");
            }
            if (held == SlotStockRepository.HoldOutcome.DUPLICATE) {
                throw BizException.of(ErrorCode.DUPLICATE_REGISTRATION, "你已经占用了该号源");
            }
            if (held == SlotStockRepository.HoldOutcome.NOT_PREHEATED) {
                log.warn("号源未预热就被下单 scheduleId={} userId={}", slot.getScheduleId(), userId);
                throw BizException.of(ErrorCode.NO_STOCK, "号源尚未放号");
            }
            throw BizException.of(ErrorCode.SYSTEM_ERROR, "库存状态异常：" + held);
        }

        // ⑥ 单号在事务外生成：Redis INCR 不再占用数据库连接和排班行锁；
        //    事务失败最多跳过一个单号，不影响唯一性（12/23 优化，基线事务内持锁期间调 Redis）
        String orderNo = nextOrderNo();

        // ⑥b 本地事务落库；任何失败都必须把 Redis 回补回去
        CreateOrderResponse response;
        try {
            response = transactionTemplate.execute(status -> insertOrder(userId, slot, profile, request, orderNo));
        } catch (DuplicateKeyException dup) {
            stockRepository.release(slot.getScheduleId(), userId, slot.getTotalSlots());
            // 撞的是哪个唯一索引？重查幂等键即可区分，不用解析 MySQL 的错误文案
            Registration dupOrder = registrationMapper.selectByIdempotentKey(request.idempotentKey());
            if (dupOrder != null) {
                checkIdempotentScope(dupOrder, userId, request);
                cacheIdempotentKey(request.idempotentKey(), dupOrder.getOrderNo());
                log.info("并发重复提交，命中幂等 orderNo={} idempotentKey={}",
                        dupOrder.getOrderNo(), request.idempotentKey());
                return toResponse(dupOrder);
            }
            log.warn("唯一索引兜底拦截重复挂号 scheduleId={} userId={}", slot.getScheduleId(), userId);
            throw BizException.of(ErrorCode.DUPLICATE_REGISTRATION, "你已挂过该号源");
        } catch (RuntimeException ex) {
            stockRepository.release(slot.getScheduleId(), userId, slot.getTotalSlots());
            throw ex;
        }
        if (response == null) {
            throw BizException.of(ErrorCode.SYSTEM_ERROR, "下单失败，请重试");
        }

        // ⑦ 事务提交之后才写幂等缓存：事务内写会出现"缓存有、库里没有"的脏数据
        cacheIdempotentKey(request.idempotentKey(), response.orderNo());

        // ⑦b 候补履约清理：抢到号后从候补队列移除并置 FULFILLED（best-effort，失败不影响下单）
        waitlistService.onOrderFulfilled(userId, slot.getScheduleId());

        // ⑧ 事务提交之后再投递延迟消息：失败不回滚订单，靠对账/补偿兜底
        try {
            delaySender.sendExpireCheck(response.orderNo(), response.expireTime(), payTimeoutSeconds);
        } catch (Exception ex) {
            log.error("延迟消息投递失败，订单保留 orderNo={}", response.orderNo(), ex);
        }
        return response;
    }

    /** 事务内：限购复检 + DB 余量 -1 + 插入挂号单。抛异常即回滚，由调用方负责回补 Redis。 */
    private CreateOrderResponse insertOrder(Long userId, ScheduleVO slot, PatientProfile profile,
                                            CreateOrderRequest request, String orderNo) {
        // 事务内第一句：锁用户行并复检限购（防 prepare 后并发下单绕过限购）
        limitService.lockAndCheckLimits(userId, slot);

        int updated = registrationMapper.decreaseAvailable(slot.getScheduleId());
        if (updated == 0) {
            throw BizException.of(ErrorCode.NO_STOCK, "号源已约满");
        }

        LocalDateTime expireTime = LocalDateTime.now().plusMinutes(payTimeoutMinutes);

        Registration reg = new Registration();
        reg.setOrderNo(orderNo);
        reg.setUserId(userId);
        reg.setScheduleId(slot.getScheduleId());
        reg.setDoctorId(slot.getDoctorId());
        reg.setDepartmentId(slot.getDepartmentId());
        reg.setPatientName(profile.getRealName());
        reg.setPatientIdCard(profile.getIdCard());
        reg.setWorkDate(slot.getWorkDate());
        reg.setPeriod(slot.getPeriod());
        reg.setRegType(slot.getRegType());
        reg.setAmount(slot.getPrice());
        reg.setStatus(STATUS_PENDING_PAY);
        reg.setActiveFlag(ACTIVE_FLAG);
        reg.setIdempotentKey(request.idempotentKey());
        reg.setExpireTime(expireTime);
        registrationMapper.insert(reg);

        log.info("下单成功 orderNo={} userId={} scheduleId={} expireAt={}",
                orderNo, userId, slot.getScheduleId(), expireTime);
        return new CreateOrderResponse(orderNo, STATUS_PENDING_PAY, slot.getScheduleId(),
                slot.getDoctorName(), slot.getDepartmentName(), slot.getWorkDate(), slot.getPeriod(),
                slot.getRegType(), null, slot.getPrice(), expireTime);
    }

    /** 一次性消费凭证：值必须等于 {@code userId:scheduleId}，防止 A 的 token 被 B 用。 */
    private void consumeTicket(String token, Long userId, Long scheduleId) {
        String ticket = redis.opsForValue().getAndDelete(RedisKey.ticket(token));
        if (ticket == null) {
            throw BizException.of(ErrorCode.TICKET_INVALID, "凭证无效或已使用，请重新发起抢号");
        }
        String expected = userId + TICKET_SEPARATOR + scheduleId;
        if (!ticket.equals(expected)) {
            log.warn("凭证与账号/号源不匹配 token={} expected={} actual={}", token, expected, ticket);
            throw BizException.of(ErrorCode.TICKET_INVALID, "凭证与账号或号源不匹配");
        }
    }

    /** 客户端传了就校验一致性：防止替他人挂号，也防止两端数据打架。 */
    private void checkPatientConsistency(CreateOrderRequest request, PatientProfile profile) {
        if (StringUtils.hasText(request.patientName()) && !request.patientName().equals(profile.getRealName())) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "就诊人姓名与实名档案不一致");
        }
        if (StringUtils.hasText(request.patientIdCard()) && !request.patientIdCard().equals(profile.getIdCard())) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "就诊人身份证与实名档案不一致");
        }
    }

    /** 单号：REG + 日期 + 6 位日内序列（Redis INCR），可读且天然唯一。 */    private String nextOrderNo() {
        String day = LocalDate.now().format(ORDER_DATE);
        String seqKey = RedisKey.orderSeq(day);
        Long seq = redis.opsForValue().increment(seqKey);
        if (seq != null && seq == 1L) {
            redis.expire(seqKey, Duration.ofDays(2));
        }
        return String.format("REG%s%06d", day, seq == null ? 0L : seq);
    }

    /** 幂等查找：先 Redis（只存 orderNo，省一次库查），未命中再回库。 */
    private Registration findByIdempotentKeyFast(String idempotentKey) {
        String cachedOrderNo = redis.opsForValue().get(RedisKey.idem(idempotentKey));
        if (cachedOrderNo != null) {
            Registration cached = registrationMapper.selectByOrderNo(cachedOrderNo);
            if (cached != null) {
                return cached;
            }
            // 缓存有、库里没有 = 事务回滚后残留的脏缓存，删掉继续走正常流程
            log.warn("幂等缓存指向不存在的单号，清理缓存 idempotentKey={} orderNo={}",
                    idempotentKey, cachedOrderNo);
            redis.delete(RedisKey.idem(idempotentKey));
        }
        return registrationMapper.selectByIdempotentKey(idempotentKey);
    }

    /** 幂等缓存 best-effort：写失败不影响下单结果，DB 的唯一索引才是权威。 */
    private void cacheIdempotentKey(String idempotentKey, String orderNo) {
        try {
            redis.opsForValue().set(RedisKey.idem(idempotentKey), orderNo, Duration.ofHours(24));
        } catch (Exception ex) {
            log.warn("幂等缓存写入失败 idempotentKey={} orderNo={}", idempotentKey, orderNo, ex);
        }
    }

    /**
     * 幂等键必须绑定"账号 + 号源"：既防 A 拿到 B 的单（信息泄漏），
     * 也防同一个键被复用到别的号源（客户端 bug）。
     */
    private void checkIdempotentScope(Registration exist, Long userId, CreateOrderRequest request) {
        if (!userId.equals(exist.getUserId())) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "幂等键已被其它账号使用，请重新生成");
        }
        if (exist.getScheduleId() == null || !exist.getScheduleId().equals(request.scheduleId())) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "幂等键已用于其它号源，请重新生成后重试");
        }
    }

    /** 幂等返回时也要把医生/科室补全；号源已被停诊删掉时降级为 null，不阻断返回。 */
    private CreateOrderResponse toResponse(Registration reg) {
        String doctorName = null;
        String departmentName = null;
        try {
            ScheduleVO slot = scheduleService.detail(reg.getScheduleId());
            doctorName = slot.getDoctorName();
            departmentName = slot.getDepartmentName();
        } catch (RuntimeException ex) {
            log.warn("幂等返回时补全号源信息失败 scheduleId={}", reg.getScheduleId());
        }
        return new CreateOrderResponse(reg.getOrderNo(), reg.getStatus(), reg.getScheduleId(),
                doctorName, departmentName, reg.getWorkDate(), reg.getPeriod(), reg.getRegType(),
                reg.getQueueNo(), reg.getAmount(), reg.getExpireTime());
    }
}
