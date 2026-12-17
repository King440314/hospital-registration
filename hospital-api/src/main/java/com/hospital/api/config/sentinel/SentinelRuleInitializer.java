package com.hospital.api.config.sentinel;

import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRuleManager;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 启动时加载 Sentinel 规则（接口级 FlowRule + 热点参数 ParamFlowRule + 熔断 DegradeRule）。
 * <p>
 * 规则阈值全部来自 application.yml 的 hospital.sentinel.*，可通过启动参数覆盖做测试；
 * hospital.sentinel.enabled=false 时加载空规则，作为应急开关。
 * 注意：Dashboard 推送的规则默认内存保存，重启丢失；重启后以本类加载的配置为准。
 */
@Component
public class SentinelRuleInitializer {

    private static final Logger log = LoggerFactory.getLogger(SentinelRuleInitializer.class);

    private final boolean enabled;

    private final double prepareQps;
    private final double createQps;
    private final double cancelQps;
    private final double waitlistQps;
    private final double stockQps;

    private final double preparePerUserQps;
    private final double createPerUserQps;
    private final double cancelPerUserQps;
    private final double waitlistPerUserQps;

    private final double prepareRtMs;
    private final double createRtMs;
    private final int statIntervalMs;
    private final int minRequestAmount;
    private final int timeWindowSeconds;

    public SentinelRuleInitializer(
            @Value("${hospital.sentinel.enabled:true}") boolean enabled,
            @Value("${hospital.sentinel.flow.prepare-qps:300}") double prepareQps,
            @Value("${hospital.sentinel.flow.create-qps:500}") double createQps,
            @Value("${hospital.sentinel.flow.cancel-qps:20}") double cancelQps,
            @Value("${hospital.sentinel.flow.waitlist-qps:20}") double waitlistQps,
            @Value("${hospital.sentinel.flow.stock-qps:500}") double stockQps,
            @Value("${hospital.sentinel.param.prepare-per-user-qps:2}") double preparePerUserQps,
            @Value("${hospital.sentinel.param.create-per-user-qps:2}") double createPerUserQps,
            @Value("${hospital.sentinel.param.cancel-per-user-qps:2}") double cancelPerUserQps,
            @Value("${hospital.sentinel.param.waitlist-per-user-qps:2}") double waitlistPerUserQps,
            @Value("${hospital.sentinel.degrade.prepare-rt-ms:1000}") double prepareRtMs,
            @Value("${hospital.sentinel.degrade.create-rt-ms:1500}") double createRtMs,
            @Value("${hospital.sentinel.degrade.stat-interval-ms:10000}") int statIntervalMs,
            @Value("${hospital.sentinel.degrade.min-request-amount:5}") int minRequestAmount,
            @Value("${hospital.sentinel.degrade.time-window-seconds:10}") int timeWindowSeconds) {
        this.enabled = enabled;
        this.prepareQps = prepareQps;
        this.createQps = createQps;
        this.cancelQps = cancelQps;
        this.waitlistQps = waitlistQps;
        this.stockQps = stockQps;
        this.preparePerUserQps = preparePerUserQps;
        this.createPerUserQps = createPerUserQps;
        this.cancelPerUserQps = cancelPerUserQps;
        this.waitlistPerUserQps = waitlistPerUserQps;
        this.prepareRtMs = prepareRtMs;
        this.createRtMs = createRtMs;
        this.statIntervalMs = statIntervalMs;
        this.minRequestAmount = minRequestAmount;
        this.timeWindowSeconds = timeWindowSeconds;
    }

    @PostConstruct
    public void init() {
        if (!enabled) {
            FlowRuleManager.loadRules(Collections.emptyList());
            ParamFlowRuleManager.loadRules(Collections.emptyList());
            DegradeRuleManager.loadRules(Collections.emptyList());
            log.info("Sentinel 已关闭（hospital.sentinel.enabled=false）");
            return;
        }

        List<FlowRule> flowRules = new ArrayList<>();
        addFlow(flowRules, SentinelResources.PREPARE, prepareQps);
        addFlow(flowRules, SentinelResources.CREATE, createQps);
        addFlow(flowRules, SentinelResources.CANCEL, cancelQps);
        addFlow(flowRules, SentinelResources.WAITLIST_JOIN, waitlistQps);
        addFlow(flowRules, SentinelResources.STOCK, stockQps);

        List<ParamFlowRule> paramRules = new ArrayList<>();
        addParamRule(paramRules, SentinelResources.PREPARE, preparePerUserQps);
        addParamRule(paramRules, SentinelResources.CREATE, createPerUserQps);
        addParamRule(paramRules, SentinelResources.CANCEL, cancelPerUserQps);
        addParamRule(paramRules, SentinelResources.WAITLIST_JOIN, waitlistPerUserQps);

        List<DegradeRule> degradeRules = new ArrayList<>();
        addDegradeRule(degradeRules, SentinelResources.PREPARE, prepareRtMs);
        addDegradeRule(degradeRules, SentinelResources.CREATE, createRtMs);

        FlowRuleManager.loadRules(flowRules);
        ParamFlowRuleManager.loadRules(paramRules);
        DegradeRuleManager.loadRules(degradeRules);
        log.info("Sentinel 规则加载完成 flow={} param={} degrade={}",
                flowRules.size(), paramRules.size(), degradeRules.size());
    }

    private void addFlow(List<FlowRule> rules, String resource, double qps) {
        if (qps <= 0) {
            return;
        }
        FlowRule rule = new FlowRule();
        rule.setResource(resource);
        rule.setGrade(RuleConstant.FLOW_GRADE_QPS);
        rule.setCount(qps);
        rule.setLimitApp("default");
        rules.add(rule);
    }

    private void addParamRule(List<ParamFlowRule> rules, String resource, double qps) {
        if (qps <= 0) {
            return;
        }
        ParamFlowRule rule = new ParamFlowRule();
        rule.setResource(resource);
        rule.setParamIdx(0);
        rule.setGrade(RuleConstant.FLOW_GRADE_QPS);
        rule.setCount(qps);
        rules.add(rule);
    }

    private void addDegradeRule(List<DegradeRule> rules, String resource, double rtMs) {
        if (rtMs <= 0) {
            return;
        }
        DegradeRule rule = new DegradeRule();
        rule.setResource(resource);
        rule.setGrade(RuleConstant.DEGRADE_GRADE_RT);
        rule.setCount(rtMs);
        rule.setStatIntervalMs(statIntervalMs);
        rule.setMinRequestAmount(minRequestAmount);
        rule.setTimeWindow(timeWindowSeconds);
        rules.add(rule);
    }
}
