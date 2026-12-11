package com.hospital.api.registration.mq;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 退化实现：只打日志，不连 MQ。
 * <p>
 * 触发条件：{@code hospital.mq.enabled=false}。用于本地没有 RocketMQ 的场景，
 * 保证下单链路照常工作（订单会一直挂 PENDING_PAY，由超时扫描兜底）。
 */
@Component
@ConditionalOnProperty(prefix = "hospital.mq", name = "enabled", havingValue = "false")
public class LoggingOrderDelaySender implements OrderDelaySender {

    private static final Logger log = LoggerFactory.getLogger(LoggingOrderDelaySender.class);

    @Override
    public void sendExpireCheck(String orderNo, LocalDateTime expireAt, long delaySeconds) {
        log.info("[MQ 关闭] 未投递延迟消息 orderNo={} expireAt={} delay={}s", orderNo, expireAt, delaySeconds);
    }
}
