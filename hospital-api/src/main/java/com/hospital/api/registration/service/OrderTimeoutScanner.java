package com.hospital.api.registration.service;

import com.hospital.api.registration.mapper.RegistrationMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 超时订单兜底扫描（每分钟一批）。
 * <p>
 * 为什么 MQ 之外还要这个：延迟消息可能因为 broker 抖动、消费组重建、生产者发送失败而丢失，
 * 而"未支付订单永远挂着"会一直占着号源。扫描是无状态、可重复执行的，和 MQ 消费并行不冲突
 * ——两者最终都走 {@link OrderExpireHandler#handle}，靠状态守卫保证只有一次生效。
 * <p>
 * 生产上更常见的做法是分片扫表 + 游标，这里单机 demo 用 {@code LIMIT 100} 足够。
 */
@Component
public class OrderTimeoutScanner {

    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutScanner.class);

    private static final int BATCH_SIZE = 100;

    private final RegistrationMapper registrationMapper;
    private final OrderExpireHandler handler;

    public OrderTimeoutScanner(RegistrationMapper registrationMapper, OrderExpireHandler handler) {
        this.registrationMapper = registrationMapper;
        this.handler = handler;
    }

    @Scheduled(fixedDelayString = "${hospital.mq.scan-interval-ms:60000}",
            initialDelayString = "${hospital.mq.scan-initial-delay-ms:30000}")
    public void scan() {
        List<String> orderNos = registrationMapper.selectExpiredPendingOrderNos(BATCH_SIZE);
        if (orderNos.isEmpty()) {
            return;
        }
        log.info("超时扫描：发现 {} 笔待取消订单", orderNos.size());
        for (String orderNo : orderNos) {
            try {
                handler.handle(orderNo);
            } catch (Exception ex) {
                log.error("超时扫描处理失败，下一轮重试 orderNo={}", orderNo, ex);
            }
        }
    }
}
