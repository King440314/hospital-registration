package com.hospital.metrics;

import com.hospital.api.catalog.mapper.DoctorScheduleMapper;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 库存可观测性自定义 Gauge（聚合口径，单条时间序列，避免按 scheduleId 打 label 高基数）。
 * <p>
 * 指标：
 * <ul>
 *   <li>{@code hospital_stock_db_available}：OPEN 且就诊日 &gt;= 今天的号源 DB available_slots 总和；</li>
 *   <li>{@code hospital_stock_redis_available}：Redis {@code stock:schedule:*} 快照总和（SCAN，不用 KEYS）；</li>
 *   <li>{@code hospital_stock_open_schedules}：OPEN 且就诊日 &gt;= 今天的号源数量。</li>
 * </ul>
 * Gauge 只读 AtomicLong，真实数据由定时任务刷新（默认 15s），不做在 scrape 路径里查库/扫 Redis；
 * 刷新失败只记 warn 并保留上次值，绝不影响业务接口。
 */
@Component
public class InventoryMetrics {

    private static final Logger log = LoggerFactory.getLogger(InventoryMetrics.class);
    private static final String REDIS_STOCK_PATTERN = "stock:schedule:*";

    private final DoctorScheduleMapper scheduleMapper;
    private final StringRedisTemplate redis;
    private final AtomicLong dbAvailable = new AtomicLong();
    private final AtomicLong redisAvailable = new AtomicLong();
    private final AtomicLong openSchedules = new AtomicLong();

    public InventoryMetrics(MeterRegistry registry,
                            DoctorScheduleMapper scheduleMapper,
                            StringRedisTemplate redis) {
        this.scheduleMapper = scheduleMapper;
        this.redis = redis;
        Gauge.builder("hospital.stock.db.available", dbAvailable, AtomicLong::get)
                .description("SUM(available_slots) of OPEN future schedules (DB)")
                .register(registry);
        Gauge.builder("hospital.stock.redis.available", redisAvailable, AtomicLong::get)
                .description("SUM of Redis stock:schedule:* snapshots")
                .register(registry);
        Gauge.builder("hospital.stock.open.schedules", openSchedules, AtomicLong::get)
                .description("Count of OPEN future schedules")
                .register(registry);
        refresh();
    }

    @Scheduled(fixedDelayString = "${hospital.metrics.stock-refresh-ms:15000}",
            initialDelayString = "${hospital.metrics.stock-refresh-ms:15000}")
    public void refresh() {
        try {
            dbAvailable.set(scheduleMapper.sumOpenAvailable());
            openSchedules.set(scheduleMapper.countOpenFuture());
            redisAvailable.set(sumRedisStock());
        } catch (Exception ex) {
            log.warn("库存指标刷新失败，保留上次值", ex);
        }
    }

    private long sumRedisStock() {
        Set<String> keys = new HashSet<>();
        try (Cursor<String> cursor = redis.scan(ScanOptions.scanOptions()
                .match(REDIS_STOCK_PATTERN).count(200).build())) {
            cursor.forEachRemaining(keys::add);
        }
        if (keys.isEmpty()) {
            return 0L;
        }
        long sum = 0L;
        List<String> values = redis.opsForValue().multiGet(keys);
        if (values != null) {
            for (String value : values) {
                if (value == null) {
                    continue;
                }
                try {
                    sum += Long.parseLong(value);
                } catch (NumberFormatException ignore) {
                    // 非数字库存值跳过，不影响其他号源聚合
                }
            }
        }
        return sum;
    }
}
