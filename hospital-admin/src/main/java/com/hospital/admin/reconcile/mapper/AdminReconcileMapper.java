package com.hospital.admin.reconcile.mapper;

import com.hospital.admin.reconcile.model.ScheduleReconcileRow;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;

/**
 * 对账 Job / 管理端接口所需 SQL。admin 不反向依赖 hospital-api，沿用注解 SQL。
 */
@Mapper
public interface AdminReconcileMapper {

    /** 定时 Job 候选：OPEN、已到放号时间、今明 scopeDays 天内 */
    @Select("""
            SELECT s.id, s.total_slots, s.available_slots, s.work_date, s.status, s.version,
                   (SELECT COUNT(*) FROM registration r
                     WHERE r.schedule_id = s.id AND r.active_flag = 1) AS active_count
            FROM doctor_schedule s
            WHERE s.status = 'OPEN'
              AND s.open_time <= NOW()
              AND s.work_date >= CURDATE()
              AND s.work_date <= DATE_ADD(CURDATE(), INTERVAL #{scopeDays} DAY)
            ORDER BY s.id
            """)
    List<ScheduleReconcileRow> selectJobCandidates(@Param("scopeDays") int scopeDays);

    /** 管理端按就诊日扫描 */
    @Select("""
            SELECT s.id, s.total_slots, s.available_slots, s.work_date, s.status, s.version,
                   (SELECT COUNT(*) FROM registration r
                     WHERE r.schedule_id = s.id AND r.active_flag = 1) AS active_count
            FROM doctor_schedule s
            WHERE s.status = 'OPEN' AND s.work_date = #{workDate}
            ORDER BY s.id
            """)
    List<ScheduleReconcileRow> selectCandidatesByWorkDate(@Param("workDate") LocalDate workDate);

    /** 乐观锁写绝对值：只修复 DB 派生列，不能用 Redis 反推 */
    @Update("""
            UPDATE doctor_schedule
            SET available_slots = #{expected}, version = version + 1
            WHERE id = #{id} AND version = #{version}
            """)
    int updateAvailableSlots(@Param("id") Long id,
                             @Param("expected") int expected,
                             @Param("version") int version);

    @Insert("""
            INSERT INTO reconcile_record
                (schedule_id, work_date, db_available, stored_db_before, redis_before,
                 redis_after, diff, action, alert_level, operator)
            VALUES
                (#{scheduleId}, #{workDate}, #{dbAvailable}, #{storedDbBefore}, #{redisBefore},
                 #{redisAfter}, #{diff}, #{action}, #{alertLevel}, #{operator})
            """)
    int insertReconcileRecord(@Param("scheduleId") Long scheduleId,
                              @Param("workDate") LocalDate workDate,
                              @Param("dbAvailable") int dbAvailable,
                              @Param("storedDbBefore") Integer storedDbBefore,
                              @Param("redisBefore") Integer redisBefore,
                              @Param("redisAfter") Integer redisAfter,
                              @Param("diff") Integer diff,
                              @Param("action") String action,
                              @Param("alertLevel") String alertLevel,
                              @Param("operator") String operator);
}
