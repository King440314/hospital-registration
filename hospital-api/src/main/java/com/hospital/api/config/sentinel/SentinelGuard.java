package com.hospital.api.config.sentinel;

import com.alibaba.csp.sentinel.Entry;
import com.alibaba.csp.sentinel.EntryType;
import com.alibaba.csp.sentinel.SphU;
import com.alibaba.csp.sentinel.Tracer;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/**
 * Sentinel 统一埋点 + 兜底。
 * <p>
 * 选原生 sentinel-core + SphU 手动埋点，而不是 Spring Cloud Alibaba starter + @SentinelResource：
 * 避免 Boot 3.2 自动装配兼容问题，也不受 AOP 自调用失效影响。
 * <p>
 * 兜底口径：
 * <ul>
 *   <li>FlowException / ParamFlowException（接口级/热点参数限流）→ 42900“请求过于频繁，请稍后重试”；</li>
 *   <li>DegradeException（熔断降级打开）→ 42900“系统繁忙，请稍后重试”；</li>
 *   <li>业务异常 BizException（409xx）不计入熔断统计，直接原样抛出；</li>
 *   <li>其他 RuntimeException（DB/Redis 等基础设施异常）调用 Tracer.trace 计入降级统计后原样抛出。</li>
 * </ul>
 * 埋点必须在调用业务之前，被拦截的请求不会消耗 ticket、不会扣库存、不会写库。
 */
@Component
public class SentinelGuard {

    private static final Logger log = LoggerFactory.getLogger(SentinelGuard.class);

    /**
     * @param resource 资源名（SentinelResources 常量）
     * @param hotParam 热点参数（接口级规则可传 null；热点规则按 paramIdx=0 取 userId）
     */
    public <T> T execute(String resource, Long hotParam, Supplier<T> action) {
        // 热点参数规则要求参数列表第 0 位存在；公开接口无 userId 时用 0 占位
        Long param = hotParam == null ? 0L : hotParam;
        Entry entry = null;
        try {
            entry = SphU.entry(resource, EntryType.IN, 1, param);
            return action.get();
        } catch (BlockException ex) {
            log.warn("Sentinel 拦截 resource={} hotParam={} type={}",
                    resource, hotParam, ex.getClass().getSimpleName());
            String message = ex instanceof DegradeException
                    ? "系统繁忙，请稍后重试"
                    : "请求过于频繁，请稍后重试";
            throw BizException.of(ErrorCode.RATE_LIMITED, message);
        } catch (BizException ex) {
            // 业务失败（限购/重复/无库存等）是正常业务分支，不能触发熔断
            throw ex;
        } catch (DataAccessException ex) {
            // 12/25 故障演练补齐：Redis/DB 连接等基础设施异常统一降级为“暂停服务”，
            // 返回 42900（HTTP 429）而不是 50000/500；业务上仍然 fail-closed，不降级查 DB 抢号。
            Tracer.trace(ex);
            log.warn("基础设施异常，降级返回 resource={} hotParam={} err={}",
                    resource, hotParam, ex.getMessage());
            throw BizException.of(ErrorCode.RATE_LIMITED, "系统繁忙，请稍后重试");
        } catch (RuntimeException ex) {
            Tracer.trace(ex);
            throw ex;
        } finally {
            if (entry != null) {
                // exit 的参数必须与 entry 一致，否则热点参数指标与并发数会泄漏
                entry.exit(1, param);
            }
        }
    }

    public void execute(String resource, Long hotParam, Runnable action) {
        execute(resource, hotParam, () -> {
            action.run();
            return null;
        });
    }
}
