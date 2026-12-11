package com.hospital.api.registration.mq;

import java.time.LocalDateTime;

/**
 * "超时未支付检查"消息的发送口子。
 * <p>
 * 两个实现：
 * <ul>
 *   <li>{@link RocketMqOrderDelaySender}：真发 RocketMQ 延迟消息（hospital.mq.enabled=true）</li>
 *   <li>{@link LoggingOrderDelaySender}：只打日志，本地没起 MQ 时用（enabled=false）</li>
 * </ul>
 * 约定：**在本地事务提交之后调用**（事务内发消息会出现"消息发出去了、事务回滚了"）。
 */
public interface OrderDelaySender {

    /**
     * 投递"30 分钟未支付则取消"的消息。
     *
     * @param orderNo      业务单号，消费端按它查单（有 uk_order_no 索引）
     * @param expireAt     支付截止时间
     * @param delaySeconds 期望延迟秒数，仅用于日志与自检（实际延迟由 delayLevel 决定）
     */
    void sendExpireCheck(String orderNo, LocalDateTime expireAt, long delaySeconds);
}
