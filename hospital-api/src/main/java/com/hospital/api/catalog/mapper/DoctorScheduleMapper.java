package com.hospital.api.catalog.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.hospital.api.catalog.dto.ScheduleQuery;
import com.hospital.api.catalog.dto.ScheduleVO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;

/**
 * 排班查询走手写 SQL（需要 join 医生/科室名称），SQL 在 mapper/DoctorScheduleMapper.xml。
 */
public interface DoctorScheduleMapper {

    IPage<ScheduleVO> selectSchedulePage(IPage<ScheduleVO> page, @Param("query") ScheduleQuery query);

    List<ScheduleVO> selectByDoctorAndRange(@Param("doctorId") Long doctorId,
                                            @Param("startDate") LocalDate startDate,
                                            @Param("endDate") LocalDate endDate);

    ScheduleVO selectDetail(@Param("id") Long id);

    /**
     * DB 侧余量 +1（退号 / 超时取消回补）。条件 {@code available_slots < total_slots} 是封顶，
     * 防止重复回补把余量顶到超过放号总量。
     *
     * @return 1 成功；0 说明已经回满（重复回补或数据异常）
     */
    @Update("""
            UPDATE doctor_schedule
            SET available_slots = available_slots + 1
            WHERE id = #{id} AND available_slots < total_slots
            """)
    int increaseAvailable(@Param("id") Long scheduleId);

    /** 监控用：OPEN 且就诊日 >= 今天的号源 DB 余量总和（聚合指标，避免按 scheduleId 高基数打标签） */
    @Select("""
            SELECT COALESCE(SUM(available_slots), 0) FROM doctor_schedule
            WHERE status = 'OPEN' AND work_date >= CURDATE()
            """)
    long sumOpenAvailable();

    /** 监控用：OPEN 且就诊日 >= 今天的号源数量 */
    @Select("""
            SELECT COUNT(*) FROM doctor_schedule
            WHERE status = 'OPEN' AND work_date >= CURDATE()
            """)
    long countOpenFuture();
}
