package com.hospital.common.stock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 号源库存的 Redis 原子操作（扣减 / 回补 / 预热 / 查余量）。
 * <p>
 * 为什么放在 common：管理端要预热、患者端要扣减与查余量，两端共用同一套 Lua 与 key，
 * 放进任一业务模块都会逼另一个模块反向依赖。这里定位是"共享基础设施组件"，
 * 与 JWT / token 黑名单同级。
 * <p>
 * 设计口径（详见《接口文档》第 5 节）：
 * <ul>
 *   <li>Redis 余量是"能不能抢"的唯一判据，抢号不读 DB；</li>
 *   <li>DB {@code available_slots} 是对账基准，差异以 DB 为准回写 Redis；</li>
 *   <li>不变量：{@code 0 <= Redis 余量 <= total_slots}，回补必须封顶；</li>
 *   <li>TTL 一律用绝对截止时间（就诊日次日 23:59:59），不用"每次操作重置"。</li>
 * </ul>
 */
@Component
public class SlotStockRepository {

    private static final Logger log = LoggerFactory.getLogger(SlotStockRepository.class);

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final long FALLBACK_TTL_SECONDS = 86_400L;

    /** 扣减结果。NOT_PREHEATED 必须与 SOLD_OUT 分开，否则线上排查方向会错。 */
    public enum HoldOutcome {
        /** 扣减成功 */
        OK,
        /** 库存不足 */
        SOLD_OUT,
        /** 该用户已占位 */
        DUPLICATE,
        /** 库存未预热 */
        NOT_PREHEATED
    }

    /** 回补结果。CAPPED 是异常信号：说明有重复回补或少扣，必须告警。 */
    public enum ReleaseOutcome {
        /** 回补成功 */
        RELEASED,
        /** 触发封顶保护，未回补 */
        CAPPED,
        /** 未找到用户占位，未回补 */
        NOT_HELD
    }

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> holdScript;
    private final DefaultRedisScript<Long> releaseScript;
    private final DefaultRedisScript<Long> initScript;

    public SlotStockRepository(StringRedisTemplate redis) {
        this.redis = redis;
        this.holdScript = loadScript("lua/stock_hold.lua");
        this.releaseScript = loadScript("lua/stock_release.lua");
        this.initScript = loadScript("lua/stock_init.lua");
    }

    private static DefaultRedisScript<Long> loadScript(String classpathLocation) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(classpathLocation));
        script.setResultType(Long.class);
        return script;
    }

    /**
     * 预热截止时间：就诊日次日 23:59:59（东八区），转成 epoch 秒供 Lua 的 EXPIREAT 使用。
     * 用绝对时间而不是 Duration，是为了让 TTL 不随访问次数漂移。
     */
    public static Instant deadlineOf(LocalDate workDate) {
        if (workDate == null) {
            throw new IllegalArgumentException("workDate 不能为空");
        }
        return LocalDateTime.of(workDate.plusDays(1), LocalTime.of(23, 59, 59))
                .atZone(ZONE)
                .toInstant();
    }

    /**
     * 放号预热：把 DB 余量写成 Redis 快照。
     *
     * @param force true = 覆盖已有快照（放号接口重放、对账修复时用）；
     *              false = 已预热就跳过（纯初始化场景）
     * @return true 表示本次真正写入
     */
    public boolean preheat(long scheduleId, int stock, Instant deadline, boolean force) {
        Long result = redis.execute(initScript,
                List.of(RedisKey.stock(scheduleId), RedisKey.stockInit(scheduleId)),
                String.valueOf(ttlSeconds(deadline)),
                String.valueOf(stock),
                force ? "1" : "0");
        if (result == null) {
            throw new IllegalStateException("库存预热脚本返回空值，scheduleId=" + scheduleId);
        }
        if (result == 0L && log.isDebugEnabled()) {
            log.debug("号源已预热，跳过写入 scheduleId={} stock={}", scheduleId, stock);
        }
        return result == 1L;
    }

    /**
     * 原子预扣一个号。
     *
     * @param deadline 回补/过期清理的截止时间，用于 user:hold 集合的 EXPIREAT
     */
    public HoldOutcome hold(long scheduleId, long userId, Instant deadline) {
        Long result = redis.execute(holdScript,
                List.of(RedisKey.stock(scheduleId), RedisKey.userHold(scheduleId)),
                String.valueOf(userId),
                String.valueOf(deadline.getEpochSecond()));
        if (result == null) {
            throw new IllegalStateException("库存扣减脚本返回空值，scheduleId=" + scheduleId + ", userId=" + userId);
        }
        return switch (result.intValue()) {
            case 1 -> HoldOutcome.OK;
            case 0 -> HoldOutcome.SOLD_OUT;
            case -1 -> HoldOutcome.DUPLICATE;
            default -> HoldOutcome.NOT_PREHEATED;
        };
    }

    /**
     * 幂等回补一个号：只有该用户确实占过位才加库存，且不会超过 totalSlots。
     *
     * @param totalSlots 封顶值，必须是号源总量（不是余量）
     */
    public ReleaseOutcome release(long scheduleId, long userId, int totalSlots) {
        Long result = redis.execute(releaseScript,
                List.of(RedisKey.stock(scheduleId), RedisKey.userHold(scheduleId)),
                String.valueOf(userId),
                String.valueOf(totalSlots));
        if (result == null) {
            throw new IllegalStateException("库存回补脚本返回空值，scheduleId=" + scheduleId + ", userId=" + userId);
        }
        ReleaseOutcome outcome = switch (result.intValue()) {
            case 1 -> ReleaseOutcome.RELEASED;
            case 2 -> ReleaseOutcome.CAPPED;
            default -> ReleaseOutcome.NOT_HELD;
        };
        if (outcome == ReleaseOutcome.CAPPED) {
            log.warn("库存回补触发封顶，可能存在重复回补或少扣 scheduleId={} userId={} totalSlots={}",
                    scheduleId, userId, totalSlots);
        }
        return outcome;
    }

    /**
     * 查 Redis 余量。
     *
     * @return null 表示**未预热**（key 不存在）。不要用 0 表示未预热，否则和"售罄"混为一谈
     */
    public Integer remaining(long scheduleId) {
        String value = redis.opsForValue().get(RedisKey.stock(scheduleId));
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException ex) {
            log.warn("库存值不是整数，按未预热处理 scheduleId={} value={}", scheduleId, value);
            return null;
        }
    }

    /** 是否已预热（读 stock:init 标记），运维自检用。 */
    public boolean preheated(long scheduleId) {
        return Boolean.TRUE.equals(redis.hasKey(RedisKey.stockInit(scheduleId)));
    }

    /** SET key value EX 不接受 0/负数，所以这里必须兜底。 */
    private static long ttlSeconds(Instant deadline) {
        long ttl = deadline.getEpochSecond() - Instant.now().getEpochSecond();
        return ttl > 0 ? ttl : FALLBACK_TTL_SECONDS;
    }
}
