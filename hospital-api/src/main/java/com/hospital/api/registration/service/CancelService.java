package com.hospital.api.registration.service;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.mapper.DoctorScheduleMapper;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.api.registration.dto.CancelResponse;
import com.hospital.api.registration.entity.Registration;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.api.waitlist.service.WaitlistNotifyService;
import com.hospital.common.enums.CancelReason;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.stock.SlotStockRepository;
import com.hospital.common.web.UserContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Locale;

/**
 * 取消 / 退号：状态机守卫 + DB 回补 + Redis 回补 + 重复取消幂等。
 * <p>
 * 四条设计约束：
 * <ol>
 *   <li><b>状态映射</b>：{@code PENDING_PAY → CANCELLED}（未支付取消，退款 0）；
 *       {@code PAID → REFUNDED}（已支付退号，走 mock 退款）。规则由 domain 的状态机定义。</li>
 *   <li><b>幂等</b>：当前已是 CANCELLED / REFUNDED 直接返回，不再流转也不再回补；
 *       重复调用返回同一状态、{@code stockRestored=false}。并发下靠
 *       {@code WHERE id=? AND status=?} 守卫保证只有一个请求真正流转。</li>
 *   <li><b>顺序</b>：事务内只做状态流转 + DB {@code available_slots + 1}；Redis 回补放事务提交之后。
 *       反过来一旦 DB 回滚就变成"多卖"。Redis 回补本身靠 Lua 的 SREM 判重 + 封顶，重复调用不会越退越多。</li>
 *   <li><b>就诊序号不回收</b>：{@code queue_no} 与 Redis {@code queue:{id}} 均保持不变，
 *       否则同一天会出现两个相同的就诊序号。</li>
 * </ol>
 * 取消/退号后原来那条延迟超时消息仍会到达，但 {@link OrderExpireHandler} 会按
 * "状态不是 PENDING_PAY 就跳过"处理，无需额外清理消息。
 */
@Service
public class CancelService {

    private static final Logger log = LoggerFactory.getLogger(CancelService.class);

    private static final String PENDING_PAY = "PENDING_PAY";
    private static final String PAID = "PAID";
    private static final String CANCELLED = "CANCELLED";
    private static final String REFUNDED = "REFUNDED";

    private final RegistrationMapper registrationMapper;
    private final DoctorScheduleMapper scheduleMapper;
    private final RegistrationStateService stateService;
    private final ScheduleService scheduleService;
    private final SlotStockRepository stockRepository;
    private final TransactionTemplate transactionTemplate;
    private final WaitlistNotifyService waitlistNotifyService;

    public CancelService(RegistrationMapper registrationMapper,
                         DoctorScheduleMapper scheduleMapper,
                         RegistrationStateService stateService,
                         ScheduleService scheduleService,
                         SlotStockRepository stockRepository,
                         TransactionTemplate transactionTemplate,
                         WaitlistNotifyService waitlistNotifyService) {
        this.registrationMapper = registrationMapper;
        this.scheduleMapper = scheduleMapper;
        this.stateService = stateService;
        this.scheduleService = scheduleService;
        this.stockRepository = stockRepository;
        this.transactionTemplate = transactionTemplate;
        this.waitlistNotifyService = waitlistNotifyService;
    }

    /**
     * 取消 / 退号。只有本人的单可操作；重复取消幂等返回当前状态。
     */
    @SuppressWarnings("PMD.MethodTooLongRule")
    public CancelResponse cancel(String orderNo, String rawReason) {
        Long userId = UserContext.userId();
        if (userId == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "请先登录");
        }
        if (orderNo == null || orderNo.isBlank()) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "单号不能为空");
        }

        Registration reg = registrationMapper.selectByOrderNo(orderNo);
        // 不区分"不存在"和"不是你的"，避免单号被探测
        if (reg == null || !userId.equals(reg.getUserId())) {
            throw BizException.of(ErrorCode.NOT_FOUND, "挂号单不存在");
        }

        String reason = normalizeReason(rawReason);
        String from = reg.getStatus();

        // ① 幂等：已取消 / 已退号直接返回当前状态，不再回补
        if (isCancelledOrRefunded(from)) {
            log.info("重复取消，幂等返回 orderNo={} status={}", orderNo, from);
            return idempotentResponse(reg);
        }

        // ② 只允许 PENDING_PAY / PAID；EXPIRED / COMPLETED / SUSPENDED 一律 40905
        String to = switch (from) {
            case PENDING_PAY -> CANCELLED;
            case PAID -> REFUNDED;
            default -> throw BizException.of(ErrorCode.ILLEGAL_STATE, "当前状态不允许取消：" + from);
        };

        // ③ 事务内：状态守卫流转 + DB 余量 +1
        Boolean changed = transactionTemplate.execute(status -> {
            if (!stateService.cancel(reg.getId(), from, to, reason)) {
                return false;
            }
            int updated = scheduleMapper.increaseAvailable(reg.getScheduleId());
            if (updated == 0) {
                log.warn("DB 余量回补未生效（可能已达上限或号源不存在） orderNo={} scheduleId={}",
                        orderNo, reg.getScheduleId());
            }
            return true;
        });

        if (!Boolean.TRUE.equals(changed)) {
            // 并发下被别的请求（重复取消 / 支付 / 超时）先处理了
            Registration latest = registrationMapper.selectByOrderNo(orderNo);
            if (latest != null && isCancelledOrRefunded(latest.getStatus())) {
                log.info("并发取消，另一请求已生效，幂等返回 orderNo={} status={}",
                        orderNo, latest.getStatus());
                return idempotentResponse(latest);
            }
            throw BizException.of(ErrorCode.ILLEGAL_STATE,
                    "订单状态已变化，请刷新后重试：" + (latest == null ? "已删除" : latest.getStatus()));
        }

        // ④ 事务提交之后再回补 Redis；失败只记日志，交给对账（12/19）
        boolean stockRestored = false;
        try {
            ScheduleVO slot = scheduleService.detail(reg.getScheduleId());
            SlotStockRepository.ReleaseOutcome outcome =
                    stockRepository.release(reg.getScheduleId(), reg.getUserId(), slot.getTotalSlots());
            stockRestored = outcome == SlotStockRepository.ReleaseOutcome.RELEASED;
            if (outcome == SlotStockRepository.ReleaseOutcome.CAPPED) {
                log.warn("取消回补触发封顶 orderNo={} scheduleId={} userId={}",
                        orderNo, reg.getScheduleId(), reg.getUserId());
            } else if (outcome == SlotStockRepository.ReleaseOutcome.NOT_HELD) {
                log.warn("取消回补未找到用户占位 orderNo={} scheduleId={} userId={}",
                        orderNo, reg.getScheduleId(), reg.getUserId());
            }
            log.info("取消完成 orderNo={} status={} scheduleId={} userId={} redisRelease={}",
                    orderNo, to, reg.getScheduleId(), reg.getUserId(), outcome);
        } catch (Exception ex) {
            log.error("Redis 库存回补失败，等对账修复 orderNo={} scheduleId={}",
                    orderNo, reg.getScheduleId(), ex);
        }

        // ④b Redis 回补成功后异步通知候补队列（草稿口径：仅本次真正释放成功才通知）
        if (stockRestored) {
            try {
                waitlistNotifyService.notifyStockRestored(reg.getScheduleId());
            } catch (Exception ex) {
                // 异步调用本身通常不会抛；这里兜底，通知失败绝不能影响取消结果
                log.error("触发候补捡漏通知失败 scheduleId={} orderNo={}", reg.getScheduleId(), orderNo, ex);
            }
        }

        // ⑤ 已支付走 mock 退款（本期没有真实支付网关，只记录并返回金额）
        if (REFUNDED.equals(to)) {
            log.info("模拟退款成功 orderNo={} amount={} reason={}", orderNo, reg.getAmount(), reason);
        }

        return new CancelResponse(orderNo, to, REFUNDED.equals(to) ? reg.getAmount() : 0, stockRestored);
    }

    private boolean isCancelledOrRefunded(String status) {
        return CANCELLED.equals(status) || REFUNDED.equals(status);
    }

    /** 不传或空白按 OTHER；非法值 40001。 */
    private String normalizeReason(String raw) {
        if (raw == null || raw.isBlank()) {
            return CancelReason.OTHER.name();
        }
        try {
            return CancelReason.valueOf(raw.trim().toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException ex) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "非法的取消原因：" + raw);
        }
    }

    private CancelResponse idempotentResponse(Registration reg) {
        boolean refunded = REFUNDED.equals(reg.getStatus());
        return new CancelResponse(reg.getOrderNo(), reg.getStatus(),
                refunded ? reg.getAmount() : 0, false);
    }
}
