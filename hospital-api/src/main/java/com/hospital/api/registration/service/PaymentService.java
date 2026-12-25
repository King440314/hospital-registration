package com.hospital.api.registration.service;

import com.hospital.api.registration.dto.PayResponse;
import com.hospital.api.registration.entity.Registration;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.stock.RedisKey;
import com.hospital.common.stock.SlotStockRepository;
import com.hospital.common.web.UserContext;
import com.hospital.domain.reservation.ReservationStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 模拟支付 + 就诊序号分配。
 * <p>
 * 四条设计约束：
 * <ol>
 *   <li><b>支付不动库存</b>：库存在下单时已预扣，支付只改状态；只有退号/取消/超时才回补。</li>
 *   <li><b>支付幂等</b>：已是 PAID 直接返回原 queueNo / payTime，绝不重新分配序号。</li>
 *   <li><b>状态守卫</b>：{@code WHERE status='PENDING_PAY'} 保证并发支付只成功一次，
 *       影响行数 0 时先回查——若已被改成 PAID 就按幂等返回，否则报 40905。</li>
 *   <li><b>超时单不许支付</b>：过了 expire_time 先触发取消（回补库存），再报 40905，
 *       避免留下"已超时却还能付"的脏单。</li>
 * </ol>
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private static final String STATUS_PENDING_PAY = "PENDING_PAY";
    private static final String STATUS_PAID = "PAID";
    private static final String DEFAULT_PAY_CHANNEL = "MOCK";

    private final RegistrationMapper registrationMapper;
    private final OrderExpireHandler expireHandler;
    private final StringRedisTemplate redis;
    private final TransactionTemplate transactionTemplate;

    public PaymentService(RegistrationMapper registrationMapper,
                          OrderExpireHandler expireHandler,
                          StringRedisTemplate redis,
                          TransactionTemplate transactionTemplate) {
        this.registrationMapper = registrationMapper;
        this.expireHandler = expireHandler;
        this.redis = redis;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * 模拟支付。重复调用返回同一结果；超时/已取消的单会被状态机拦住。
     */
    public PayResponse pay(String orderNo, String payChannel) {
        Long userId = UserContext.userId();
        if (userId == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "请先登录");
        }
        Registration reg = registrationMapper.selectByOrderNo(orderNo);
        // 不区分"不存在"和"不是你的"，避免单号被探测
        if (reg == null || !userId.equals(reg.getUserId())) {
            throw BizException.of(ErrorCode.NOT_FOUND, "挂号单不存在");
        }

        // ① 幂等：已支付直接返回原结果
        if (STATUS_PAID.equals(reg.getStatus())) {
            log.info("重复支付，幂等返回 orderNo={} queueNo={}", orderNo, reg.getQueueNo());
            return toPayResponse(reg);
        }

        // ② 状态机规则：只有 PENDING_PAY 能到 PAID（规则在 domain，不在这里重写）
        if (!STATUS_PENDING_PAY.equals(reg.getStatus())) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "当前状态不可支付：" + reg.getStatus());
        }
        if (!ReservationStatus.PENDING_PAY.canGoTo(ReservationStatus.PAID)) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "非法状态流转：PENDING_PAY -> PAID");
        }

        // ③ 已过支付截止时间：先取消（回补库存），再拒绝支付
        LocalDateTime now = LocalDateTime.now();
        if (reg.getExpireTime() != null && now.isAfter(reg.getExpireTime())) {
            log.info("支付时发现订单已超时，触发取消 orderNo={} expireAt={}", orderNo, reg.getExpireTime());
            expireHandler.handle(orderNo);
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "订单已超时并自动取消，请重新挂号");
        }

        // ④ 事务内两段式：先抢状态，抢到才分配序号（避免并发下白拿号、序号出现空洞）
        Integer queueNo = transactionTemplate.execute(status -> {
            int updated = registrationMapper.markPaid(reg.getId(), now);
            if (updated == 0) {
                return null;
            }
            int no;
            try {
                no = nextQueueNo(reg.getScheduleId(), reg.getWorkDate());
            } catch (DataAccessException ex) {
                // 12/25 故障演练补齐：Redis 分配序号失败时抛出 42900，事务回滚为 PENDING_PAY
                log.warn("支付分配就诊序号失败，事务回滚 orderNo={} err={}", orderNo, ex.getMessage());
                throw BizException.of(ErrorCode.RATE_LIMITED, "系统繁忙，请稍后重试");
            }
            registrationMapper.updateQueueNo(reg.getId(), no);
            return no;
        });
        if (queueNo == null) {
            Registration latest = registrationMapper.selectByOrderNo(orderNo);
            if (latest != null && STATUS_PAID.equals(latest.getStatus())) {
                log.info("并发支付，另一请求已成功，幂等返回 orderNo={} queueNo={}",
                        orderNo, latest.getQueueNo());
                return toPayResponse(latest);
            }
            throw BizException.of(ErrorCode.ILLEGAL_STATE,
                    "订单状态已变化：" + (latest == null ? "已删除" : latest.getStatus()));
        }

        log.info("支付成功 orderNo={} userId={} queueNo={} channel={}",
                orderNo, userId, queueNo, payChannel == null ? DEFAULT_PAY_CHANNEL : payChannel);
        return new PayResponse(orderNo, STATUS_PAID, queueNo, now);
    }

    /**
     * 就诊序号：Redis {@code INCR queue:{scheduleId}}。
     * <p>
     * 序号只增不减：退号也不回收，否则同一天会出现两个"第 5 号"。
     * TTL 到就诊日次日 23:59:59，与库存 key 用同一套截止时间算法。
     */
    private int nextQueueNo(Long scheduleId, LocalDate workDate) {
        String key = RedisKey.queue(scheduleId);
        Long seq = redis.opsForValue().increment(key);
        if (seq != null && seq == 1L && workDate != null) {
            long ttl = SlotStockRepository.deadlineOf(workDate).getEpochSecond() - Instant.now().getEpochSecond();
            redis.expire(key, Duration.ofSeconds(Math.max(ttl, 3600)));
        }
        return seq == null ? 1 : seq.intValue();
    }

    private PayResponse toPayResponse(Registration reg) {
        return new PayResponse(reg.getOrderNo(), reg.getStatus(), reg.getQueueNo(), reg.getPayTime());
    }
}
