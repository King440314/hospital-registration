package com.hospital.api.registration.mq;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * MQ 配置（application.yml 的 hospital.mq.*）。
 * <p>
 * 全部带默认值：即使 yml 里没写，也能用本地 namesrv + 默认 topic 跑起来，
 * 免得"配置漏了导致启动失败"这种低级问题。
 */
@Component
@ConfigurationProperties(prefix = "hospital.mq")
public class MqProperties {

    /** 是否启用真实 MQ；false 时退化成只打日志的实现（本地无 MQ 也能跑） */
    private boolean enabled = true;

    private String nameServer = "127.0.0.1:9876";

    private String producerGroup = "hospital-order-producer";

    private String consumerGroup = "hospital-order-expire-consumer";

    /** 超时取消主题 */
    private String topic = "hospital-order-expire";

    /**
     * RocketMQ 延迟级别：1=1s 2=5s 3=10s 4=30s 5=1m … 16=30m 17=1h 18=2h。
     * 生产用 16（30 分钟）；自测时临时改成 3（10 秒），不然要等半小时。
     */
    private int delayLevel = 16;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getNameServer() {
        return nameServer;
    }

    public void setNameServer(String nameServer) {
        this.nameServer = nameServer;
    }

    public String getProducerGroup() {
        return producerGroup;
    }

    public void setProducerGroup(String producerGroup) {
        this.producerGroup = producerGroup;
    }

    public String getConsumerGroup() {
        return consumerGroup;
    }

    public void setConsumerGroup(String consumerGroup) {
        this.consumerGroup = consumerGroup;
    }

    public String getTopic() {
        return topic;
    }

    public void setTopic(String topic) {
        this.topic = topic;
    }

    public int getDelayLevel() {
        return delayLevel;
    }

    public void setDelayLevel(int delayLevel) {
        this.delayLevel = delayLevel;
    }
}
