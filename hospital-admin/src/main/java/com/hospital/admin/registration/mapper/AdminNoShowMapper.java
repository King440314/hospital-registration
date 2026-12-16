package com.hospital.admin.registration.mapper;

import com.hospital.admin.registration.model.RegistrationRow;
import com.hospital.admin.registration.model.UserCounterRow;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 管理端爽约 / 黑名单自动判定所需 SQL。
 * <p>
 * hospital-admin 只依赖 hospital-common，不反向依赖 hospital-api，
 * 所以这里用注解 SQL 直接操作 registration / sys_user / no_show_record / blacklist。
 */
@Mapper
public interface AdminNoShowMapper {

    @Select("""
            SELECT id, order_no, user_id, schedule_id, doctor_id, department_id,
                   work_date, period, status
            FROM registration WHERE order_no = #{orderNo} LIMIT 1
            """)
    RegistrationRow selectByOrderNo(@Param("orderNo") String orderNo);

    /** 锁用户行：串行化同一用户的爽约计数与黑名单判定 */
    @Select("SELECT id FROM sys_user WHERE id = #{userId} FOR UPDATE")
    Long lockUser(@Param("userId") Long userId);

    /** 状态守卫：只有 PAID 能流转为 NO_SHOW；影响行数 0 说明已被并发处理 */
    @Update("""
            UPDATE registration
            SET status = 'NO_SHOW', active_flag = NULL, update_time = NOW()
            WHERE id = #{id} AND status = 'PAID'
            """)
    int markNoShow(@Param("id") Long id);

    @Insert("""
            INSERT INTO no_show_record
                (order_no, user_id, schedule_id, doctor_id, department_id,
                 work_date, period, reason, operator_id)
            VALUES
                (#{orderNo}, #{userId}, #{scheduleId}, #{doctorId}, #{departmentId},
                 #{workDate}, #{period}, #{reason}, #{operatorId})
            """)
    int insertNoShowRecord(@Param("orderNo") String orderNo,
                           @Param("userId") Long userId,
                           @Param("scheduleId") Long scheduleId,
                           @Param("doctorId") Long doctorId,
                           @Param("departmentId") Long departmentId,
                           @Param("workDate") LocalDate workDate,
                           @Param("period") String period,
                           @Param("reason") String reason,
                           @Param("operatorId") Long operatorId);

    /** 爽约次数 +1、信用分扣减（下限 0）；这行 UPDATE 同时锁住用户行 */
    @Update("""
            UPDATE sys_user
            SET no_show_count = no_show_count + 1,
                credit_score = GREATEST(0, credit_score - #{deduct})
            WHERE id = #{userId}
            """)
    int incrementNoShow(@Param("userId") Long userId, @Param("deduct") int deduct);

    @Select("SELECT no_show_count, credit_score FROM sys_user WHERE id = #{userId}")
    UserCounterRow selectUserCounters(@Param("userId") Long userId);

    @Select("""
            SELECT COUNT(*) FROM blacklist
            WHERE user_id = #{userId} AND status = 1 AND expire_time > #{now}
            """)
    int countActiveBlacklist(@Param("userId") Long userId, @Param("now") LocalDateTime now);

    @Select("""
            SELECT expire_time FROM blacklist
            WHERE user_id = #{userId} AND status = 1 AND expire_time > #{now}
            ORDER BY expire_time DESC LIMIT 1
            """)
    LocalDateTime selectActiveBlacklistExpire(@Param("userId") Long userId, @Param("now") LocalDateTime now);

    /** 自动拉黑：operator_id 为 NULL 表示系统判定 */
    @Insert("""
            INSERT INTO blacklist (user_id, reason, expire_time, operator_id, status)
            VALUES (#{userId}, #{reason}, #{expireTime}, NULL, 1)
            """)
    int insertBlacklist(@Param("userId") Long userId,
                        @Param("reason") String reason,
                        @Param("expireTime") LocalDateTime expireTime);
}
