package com.hospital.api.registration.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.common.message.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * RocketMQ 延迟消息生产者（12/11）。
 * <p>
 * 用原生 client 而不引 starter：starter 2.3.x 面向 Boot 2，和 3.2 的自动装配容易打架，
 * 而这里只需要一个 {@link DefaultMQProducer}，生命周期自己管反而更清楚。
 * <p>
 * 延迟靠 {@code setDelayTimeLevel}：RocketMQ 的固定 18 档（1s/5s/10s/30s/1m…30m/1h/2h），
 * 30 分钟 = level 16。要测取消逻辑时把 {@code hospital.mq.delay-level} 改成 3（10 秒）。
 */
@Component
@Primary
@ConditionalOnProperty(prefix = "hospital.mq", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RocketMqOrderDelaySender implements OrderDelaySender, InitializingBean, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(RocketMqOrderDelaySender.class);

    private final MqProperties props;
    private final ObjectMapper objectMapper;
    private final DefaultMQProducer producer;

    public RocketMqOrderDelaySender(MqProperties props, ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;
        this.producer = new DefaultMQProducer(props.getProducerGroup());
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        producer.setNamesrvAddr(props.getNameServer());
        producer.setSendMsgTimeout(3000);
        // 启动失败就让应用起不来：宁可启动期暴露，也不要下单时才发现 MQ 不可用
        producer.start();
        log.info("RocketMQ 生产者已启动 group={} namesrv={} topic={} delayLevel={}",
                props.getProducerGroup(), props.getNameServer(), props.getTopic(), props.getDelayLevel());
    }

    @Override
    public void sendExpireCheck(String orderNo, LocalDateTime expireAt, long delaySeconds) {
        try {
            String body = objectMapper.writeValueAsString(Map.of(
                    "orderNo", orderNo,
                    "expireAt", expireAt.toString()));
            Message message = new Message(props.getTopic(), body.getBytes(StandardCharsets.UTF_8));
            message.setKeys(orderNo);
            message.setTags("EXPIRE_CHECK");
            message.setDelayTimeLevel(props.getDelayLevel());
            var result = producer.send(message);
            log.info("延迟消息已投递 orderNo={} msgId={} delayLevel={} 期望延迟={}s",
                    orderNo, result.getMsgId(), props.getDelayLevel(), delaySeconds);
        } catch (Exception ex) {
            // 抛出去让 OrderService 记日志：订单保留，由超时扫描兜底
            throw new IllegalStateException("延迟消息投递失败 orderNo=" + orderNo, ex);
        }
    }

    @Override
    public void destroy() {
        producer.shutdown();
        log.info("RocketMQ 生产者已关闭");
    }
}
