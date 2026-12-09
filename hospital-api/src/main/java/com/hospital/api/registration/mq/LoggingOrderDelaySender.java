package com.hospital.api.registration.mq;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 12/09 的占位实现：只打日志，不连 MQ。
 * <p>
 * 作用有二：① 让下单链路先把"消息在事务提交后发出"这个结构定下来；
 * ② 12/11 换 RocketMQ 实现时，删掉这个类（或把它标成 {@code @ConditionalOnMissingBean}）
 * 即可，业务代码零改动。
 */
@Component
public class LoggingOrderDelaySender implements OrderDelaySender {

    private static final Logger log = LoggerFactory.getLogger(LoggingOrderDelaySender.class);

    @Override
    public void sendExpireCheck(String orderNo, Long registrationId, LocalDateTime expireAt, long delaySeconds) {
        log.info("[MQ 占位] 应投递延迟消息 orderNo={} registrationId={} expireAt={} delay={}s（12/11 接 RocketMQ）",
                orderNo, registrationId, expireAt, delaySeconds);
    }
}
