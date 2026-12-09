package com.hospital.api.registration.mq;

import java.time.LocalDateTime;

/**
 * "超时未支付检查"消息的发送口子。
 * <p>
 * 今天（12/09）只定义接口 + 一个只打日志的实现，不引任何 MQ 依赖：
 * 项目里目前没有 rocketmq client，且 rocketmq-spring-boot-starter 与 Spring Boot 3.2 的
 * 兼容性有坑。12/11 做"延迟消息 + 消费幂等"时，只需要再写一个
 * {@code RocketMqOrderDelaySender implements OrderDelaySender} 并标 {@code @Primary}，
 * 下单链路一行都不用改。
 * <p>
 * 约定：**在本地事务提交之后调用**（事务内发消息会出现"消息发出去了、事务回滚了"）。
 */
public interface OrderDelaySender {

    /**
     * 投递"30 分钟未支付则取消"的消息。
     *
     * @param orderNo        业务单号，消费端按它加锁/幂等
     * @param registrationId 挂号单主键，消费端按它查状态
     * @param expireAt       支付截止时间
     * @param delaySeconds   延迟秒数（正常 1800）
     */
    void sendExpireCheck(String orderNo, Long registrationId, LocalDateTime expireAt, long delaySeconds);
}
