package com.hospital.api.registration.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

/**
 * 挂号单计数查询（prepare 的准入判断都用它）。
 * <p>
 * 全部直接吃 {@code registration} 的冗余字段（doctor_id / department_id / work_date），
 * 不 join {@code doctor_schedule}——这正是 12/02 决定冗余的原因：
 * 准入校验是高频读，join 三张表不划算。
 * <p>
 * 计数口径固定为 {@code active_flag = 1}：取消 / 过期 / 停诊都会把 active_flag 置 NULL，
 * 所以历史单天然不计入限购与重复挂号。
 */
@Mapper
public interface RegistrationMapper {

    /** 同一号源是否已有有效单（重复挂号） */
    @Select("""
            SELECT COUNT(*) FROM registration
            WHERE user_id = #{userId} AND schedule_id = #{scheduleId} AND active_flag = 1
            """)
    int countActiveBySchedule(@Param("userId") Long userId, @Param("scheduleId") Long scheduleId);

    /** 同一用户同一天的有效单数（当日总限购） */
    @Select("""
            SELECT COUNT(*) FROM registration
            WHERE user_id = #{userId} AND active_flag = 1 AND work_date = #{workDate}
            """)
    int countActiveByDate(@Param("userId") Long userId, @Param("workDate") LocalDate workDate);

    /** 同一用户同一天同一医生的有效单数（同医生限购） */
    @Select("""
            SELECT COUNT(*) FROM registration
            WHERE user_id = #{userId} AND active_flag = 1
              AND work_date = #{workDate} AND doctor_id = #{doctorId}
            """)
    int countActiveByDoctor(@Param("userId") Long userId,
                            @Param("doctorId") Long doctorId,
                            @Param("workDate") LocalDate workDate);

    /** 同一用户同一天同一科室的有效单数（同科室限购） */
    @Select("""
            SELECT COUNT(*) FROM registration
            WHERE user_id = #{userId} AND active_flag = 1
              AND work_date = #{workDate} AND department_id = #{departmentId}
            """)
    int countActiveByDepartment(@Param("userId") Long userId,
                                @Param("departmentId") Long departmentId,
                                @Param("workDate") LocalDate workDate);
}
