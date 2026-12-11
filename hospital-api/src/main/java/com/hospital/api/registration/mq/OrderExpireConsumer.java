package com.hospital.api.registration.mq;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hospital.api.registration.service.OrderExpireHandler;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.common.consumer.ConsumeFromWhere;
import org.apache.rocketmq.common.message.MessageExt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * 延迟消息消费者：收到"超时检查"就调 {@link OrderExpireHandler} 取消订单并回补库存。
 * <p>
 * 重试语义（很关键）：
 * <ul>
 *   <li>业务上已处理（已支付/已取消/单不存在）→ {@code CONSUME_SUCCESS}，
 *       否则会白白重试到死信队列；</li>
 *   <li>基础设施异常（DB/Redis 抖动）→ {@code RECONSUME_LATER}，让 MQ 按退避策略重投。</li>
 * </ul>
 * 消费组从最早位点开始消费：新建消费组时不会漏掉应用启动前就已经投递的消息。
 */
@Component
@ConditionalOnProperty(prefix = "hospital.mq", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OrderExpireConsumer implements InitializingBean, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(OrderExpireConsumer.class);

    private final MqProperties props;
    private final ObjectMapper objectMapper;
    private final OrderExpireHandler handler;
    private final DefaultMQPushConsumer consumer;

    public OrderExpireConsumer(MqProperties props, ObjectMapper objectMapper, OrderExpireHandler handler) {
        this.props = props;
        this.objectMapper = objectMapper;
        this.handler = handler;
        this.consumer = new DefaultMQPushConsumer(props.getConsumerGroup());
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        consumer.setNamesrvAddr(props.getNameServer());
        consumer.setConsumeFromWhere(ConsumeFromWhere.CONSUME_FROM_FIRST_OFFSET);
        consumer.setMaxReconsumeTimes(3);
        consumer.subscribe(props.getTopic(), "*");
        consumer.registerMessageListener((MessageListenerConcurrently) (msgs, context) -> {
            for (MessageExt msg : msgs) {
                String orderNo = null;
                try {
                    String body = new String(msg.getBody(), StandardCharsets.UTF_8);
                    JsonNode node = objectMapper.readTree(body);
                    orderNo = node.path("orderNo").asText(null);
                    log.info("收到超时检查消息 orderNo={} msgId={} reconsumeTimes={}",
                            orderNo, msg.getMsgId(), msg.getReconsumeTimes());
                    handler.handle(orderNo);
                } catch (Exception ex) {
                    log.error("超时取消处理失败，稍后重投 orderNo={} msgId={}", orderNo, msg.getMsgId(), ex);
                    return ConsumeConcurrentlyStatus.RECONSUME_LATER;
                }
            }
            return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
        });
        consumer.start();
        log.info("RocketMQ 消费者已启动 group={} topic={} namesrv={}",
                props.getConsumerGroup(), props.getTopic(), props.getNameServer());
    }

    @Override
    public void destroy() throws Exception {
        consumer.shutdown();
        log.info("RocketMQ 消费者已关闭");
    }
}
