package com.hospital.api.waitlist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.api.waitlist.entity.Waitlist;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 候补记录的读写。
 * <p>
 * 状态流转全部带 {@code WHERE ... AND active_flag = 1} 守卫，并发下只有一条 SQL 生效；
 * 通知相关更新额外带 {@code status = 'WAITING'}，避免并发退号重复通知同一用户。
 */
@Mapper
public interface WaitlistMapper extends BaseMapper<Waitlist> {

    /** 同一用户同一号源当前有效的候补记录 */
    @Select("""
            SELECT * FROM waitlist
            WHERE user_id = #{userId} AND schedule_id = #{scheduleId} AND active_flag = 1
            LIMIT 1
            """)
    Waitlist selectActiveByUserAndSchedule(@Param("userId") Long userId,
                                           @Param("scheduleId") Long scheduleId);

    /** 我的有效候补（WAITING / NOTIFIED） */
    @Select("""
            SELECT * FROM waitlist
            WHERE user_id = #{userId} AND active_flag = 1
            ORDER BY create_time DESC, id DESC
            """)
    List<Waitlist> selectActiveByUser(@Param("userId") Long userId);

    /** 取消候补：带归属与有效态守卫，返回 1 表示本次流转生效 */
    @Update("""
            UPDATE waitlist
            SET status = 'CANCELLED', active_flag = NULL, update_time = NOW()
            WHERE id = #{id} AND user_id = #{userId} AND active_flag = 1
            """)
    int cancel(@Param("id") Long id, @Param("userId") Long userId);

    /** 标记已通知：只允许 WAITING → NOTIFIED，返回 1 表示本次标记生效 */
    @Update("""
            UPDATE waitlist
            SET status = 'NOTIFIED',
                notify_time = #{notifyTime},
                notify_expire_time = #{notifyExpireTime},
                update_time = NOW()
            WHERE id = #{id} AND status = 'WAITING' AND active_flag = 1
            """)
    int markNotified(@Param("id") Long id,
                     @Param("notifyTime") LocalDateTime notifyTime,
                     @Param("notifyExpireTime") LocalDateTime notifyExpireTime);

    /** 某号源过期的通知惰性重置回 WAITING（位置仍在 ZSet 里） */
    @Update("""
            UPDATE waitlist
            SET status = 'WAITING', notify_time = NULL, notify_expire_time = NULL, update_time = NOW()
            WHERE schedule_id = #{scheduleId}
              AND status = 'NOTIFIED' AND active_flag = 1
              AND notify_expire_time IS NOT NULL AND notify_expire_time < #{now}
            """)
    int resetExpired(@Param("scheduleId") Long scheduleId, @Param("now") LocalDateTime now);

    /** 某用户过期的通知惰性重置回 WAITING */
    @Update("""
            UPDATE waitlist
            SET status = 'WAITING', notify_time = NULL, notify_expire_time = NULL, update_time = NOW()
            WHERE user_id = #{userId}
              AND status = 'NOTIFIED' AND active_flag = 1
              AND notify_expire_time IS NOT NULL AND notify_expire_time < #{now}
            """)
    int resetExpiredByUser(@Param("userId") Long userId, @Param("now") LocalDateTime now);

    /** 抢到号：候补置 FULFILLED 并释放唯一索引 */
    @Update("""
            UPDATE waitlist
            SET status = 'FULFILLED', active_flag = NULL, update_time = NOW()
            WHERE user_id = #{userId} AND schedule_id = #{scheduleId} AND active_flag = 1
            """)
    int fulfill(@Param("userId") Long userId, @Param("scheduleId") Long scheduleId);

    /** 当前有效的捡漏通知（轮询接口用） */
    @Select("""
            SELECT * FROM waitlist
            WHERE user_id = #{userId}
              AND status = 'NOTIFIED' AND active_flag = 1
              AND notify_expire_time IS NOT NULL AND notify_expire_time > #{now}
            ORDER BY notify_time DESC, id DESC
            """)
    List<Waitlist> selectActiveNotifications(@Param("userId") Long userId,
                                             @Param("now") LocalDateTime now);
}
