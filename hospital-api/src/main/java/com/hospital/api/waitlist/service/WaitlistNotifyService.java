package com.hospital.api.waitlist.service;

import com.hospital.api.waitlist.entity.Waitlist;
import com.hospital.api.waitlist.mapper.WaitlistMapper;
import com.hospital.common.enums.WaitlistStatus;
import com.hospital.common.stock.RedisKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 捡漏通知扫描：退号 / 取消 / 超时回补 Redis 库存成功后调用。
 * <p>
 * 单独成 Bean 是为了让 {@code @Async} 走代理（同类自调用不会异步）；
 * 调用方在 Redis 回补成功之后调用，本方法内部吞掉所有异常，
 * 通知失败绝不能影响取消/超时主流程。
 * <p>
 * 扫描逻辑：先惰性重置过期 NOTIFIED → 取 ZSet 队首候选 → 只对 DB 中仍是
 * WAITING 的有效记录执行 {@code WAITING → NOTIFIED}（条件更新守卫并发）→
 * 最多通知 notifyCount 人。ZSet 中已无有效记录的 member 顺手清理。
 */
@Service
public class WaitlistNotifyService {

    private static final Logger log = LoggerFactory.getLogger(WaitlistNotifyService.class);

    private static final String STATUS_WAITING = WaitlistStatus.WAITING.name();

    private final WaitlistMapper waitlistMapper;
    private final StringRedisTemplate redis;
    private final int notifyCount;
    private final int notifyWindowMinutes;

    public WaitlistNotifyService(WaitlistMapper waitlistMapper,
                                 StringRedisTemplate redis,
                                 @Value("${hospital.waitlist.notify-count:3}") int notifyCount,
                                 @Value("${hospital.waitlist.notify-window-minutes:5}") int notifyWindowMinutes) {
        this.waitlistMapper = waitlistMapper;
        this.redis = redis;
        this.notifyCount = Math.max(1, notifyCount);
        this.notifyWindowMinutes = Math.max(1, notifyWindowMinutes);
    }

    /**
     * 异步扫描某号源的候补队列并发捡漏通知。
     * 通知记录写入 waitlist 的 status=NOTIFIED / notify_time / notify_expire_time，
     * 前端通过轮询 GET /waitlist/notifications 获取。
     */
    @Async
    public void notifyStockRestored(long scheduleId) {
        try {
            LocalDateTime now = LocalDateTime.now();
            int expiredReset = waitlistMapper.resetExpired(scheduleId, now);

            String key = RedisKey.waitlist(scheduleId);
            // 候选窗口放大 3 倍：跳过 NOTIFIED / 已取消等非 WAITING 记录
            long candidateSize = Math.max((long) notifyCount * 3L, notifyCount);
            Set<String> members = redis.opsForZSet().range(key, 0, candidateSize - 1);
            if (members == null || members.isEmpty()) {
                log.info("捡漏通知扫描：无候补用户 scheduleId={} expiredReset={}", scheduleId, expiredReset);
                return;
            }

            int notified = 0;
            List<Long> notifiedUsers = new ArrayList<>();
            for (String member : members) {
                if (notified >= notifyCount) {
                    break;
                }
                long userId;
                try {
                    userId = Long.parseLong(member);
                } catch (NumberFormatException ex) {
                    log.warn("候补 ZSet 存在非法 member，清理 scheduleId={} member={}", scheduleId, member);
                    redis.opsForZSet().remove(key, member);
                    continue;
                }

                Waitlist row = waitlistMapper.selectActiveByUserAndSchedule(userId, scheduleId);
                if (row == null) {
                    // DB 已无有效记录（已取消/已完成但 ZREM 失败），顺手清理脏 member
                    redis.opsForZSet().remove(key, member);
                    continue;
                }
                if (!STATUS_WAITING.equals(row.getStatus())) {
                    continue;
                }

                int updated = waitlistMapper.markNotified(row.getId(), now,
                        now.plusMinutes(notifyWindowMinutes));
                if (updated == 1) {
                    notified++;
                    notifiedUsers.add(userId);
                }
            }

            log.info("捡漏通知扫描完成 scheduleId={} candidates={} notified={} users={} windowMinutes={} expiredReset={}",
                    scheduleId, members.size(), notified, notifiedUsers, notifyWindowMinutes, expiredReset);
        } catch (Exception ex) {
            log.error("捡漏通知扫描失败 scheduleId={}", scheduleId, ex);
        }
    }
}
