package com.hospital.api.registration.service;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.mapper.DoctorScheduleMapper;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.api.registration.entity.Registration;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.api.waitlist.service.WaitlistNotifyService;
import com.hospital.common.stock.SlotStockRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

/**
 * 超时未支付取消的单笔处理逻辑。被两个入口复用：
 * <ul>
 *   <li>{@code OrderExpireConsumer}：RocketMQ 延迟消息（主路径）</li>
 *   <li>{@code OrderTimeoutScanner}：定时扫表兜底（消息丢失/消费组重装时）</li>
 * </ul>
 * <p>
 * 生产级的幂等写在这里，两道保险：
 * <ol>
 *   <li>先查状态：不是 {@code PENDING_PAY} 直接跳过（已支付/已取消/已过期）；</li>
 *   <li>状态流转带 {@code WHERE status='PENDING_PAY'} 守卫：并发的两个消费者只有一个改得动。</li>
 * </ol>
 * Redis 回补放在事务<b>之后</b>：回补失败最多"少卖一个号"，对账能修；
 * 反过来放进事务里，一旦回滚就变成"多卖"。而 {@code release} 本身靠 {@code SREM}
 * 判重，重复调用不会让库存越退越多。
 */
@Service
public class OrderExpireHandler {

    private static final Logger log = LoggerFactory.getLogger(OrderExpireHandler.class);

    private static final String PENDING_PAY = "PENDING_PAY";
    private static final String EXPIRED = "EXPIRED";

    private final RegistrationMapper registrationMapper;
    private final DoctorScheduleMapper scheduleMapper;
    private final RegistrationStateService stateService;
    private final ScheduleService scheduleService;
    private final SlotStockRepository stockRepository;
    private final TransactionTemplate transactionTemplate;
    private final WaitlistNotifyService waitlistNotifyService;

    public OrderExpireHandler(RegistrationMapper registrationMapper,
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
     * 处理一笔超时检查。业务上已处理（已支付/已取消/已过期）时正常返回，不算失败；
     * 只有基础设施抖动（DB/Redis 异常）才向上抛，让 MQ 重投或定时任务下轮重试。
     */
    public void handle(String orderNo) {
        if (orderNo == null || orderNo.isBlank()) {
            log.warn("空单号，忽略");
            return;
        }
        Registration reg = registrationMapper.selectByOrderNo(orderNo);
        if (reg == null) {
            log.warn("延迟消息对应的订单不存在，忽略 orderNo={}", orderNo);
            return;
        }
        if (!PENDING_PAY.equals(reg.getStatus())) {
            log.info("订单状态已是 {}，跳过取消 orderNo={}", reg.getStatus(), orderNo);
            return;
        }
        // 防御"消息来得比支付窗口早"（比如把 delay-level 调小了、或 MQ 重投）
        // 提前取消会剥夺用户的支付时间，比晚取消严重得多；晚取消有扫表兜底
        if (reg.getExpireTime() != null && LocalDateTime.now().isBefore(reg.getExpireTime())) {
            log.info("尚未到支付截止时间，跳过 orderNo={} expireAt={}", orderNo, reg.getExpireTime());
            return;
        }

        Boolean expired = transactionTemplate.execute(status -> {
            boolean changed = stateService.transit(reg.getId(), PENDING_PAY, EXPIRED);
            if (!changed) {
                // 并发下被别的消费者/定时任务先改了
                return false;
            }
            int updated = scheduleMapper.increaseAvailable(reg.getScheduleId());
            if (updated == 0) {
                log.warn("DB 余量回补未生效（可能已达上限或号源不存在） scheduleId={} orderNo={}",
                        reg.getScheduleId(), orderNo);
            }
            return true;
        });

        if (!Boolean.TRUE.equals(expired)) {
            return;
        }

        // 事务已提交，再回补 Redis；失败只记日志，交给对账（12/19）
        boolean inventoryReleased = false;
        try {
            ScheduleVO slot = scheduleService.detail(reg.getScheduleId());
            SlotStockRepository.ReleaseOutcome outcome =
                    stockRepository.release(reg.getScheduleId(), reg.getUserId(), slot.getTotalSlots());
            inventoryReleased = outcome == SlotStockRepository.ReleaseOutcome.RELEASED;
            log.info("超时取消完成 orderNo={} scheduleId={} userId={} redisRelease={}",
                    orderNo, reg.getScheduleId(), reg.getUserId(), outcome);
        } catch (Exception ex) {
            log.error("Redis 库存回补失败，等对账修复 orderNo={} scheduleId={}",
                    orderNo, reg.getScheduleId(), ex);
        }

        // Redis 回补成功后异步通知候补队列；通知失败不影响超时取消
        if (inventoryReleased) {
            try {
                waitlistNotifyService.notifyStockRestored(reg.getScheduleId());
            } catch (Exception ex) {
                log.error("触发候补捡漏通知失败 scheduleId={} orderNo={}", reg.getScheduleId(), orderNo, ex);
            }
        }
    }
}
