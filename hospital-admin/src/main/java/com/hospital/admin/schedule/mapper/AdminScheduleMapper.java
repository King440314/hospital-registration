package com.hospital.admin.schedule.mapper;

import com.hospital.admin.schedule.model.ScheduleRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 放号相关的最小 SQL 集。只用注解 SQL：
 * 放号就两条语句（查一行、改一行），为它建 XML 和实体不划算。
 * <p>
 * 乐观锁：UPDATE 带 {@code version = #{version}}，并发点两次放号只有一次能成功。
 */
@Mapper
public interface AdminScheduleMapper {

    @Select("""
            SELECT id, total_slots, available_slots, work_date, status, open_time, version
            FROM doctor_schedule
            WHERE id = #{id}
            """)
    ScheduleRow selectRow(@Param("id") Long id);

    /**
     * DRAFT -> OPEN，带状态和版本双重条件。
     *
     * @return 1 成功；0 说明已被别人改过（状态或版本变了）
     */
    @Update("""
            UPDATE doctor_schedule
            SET status = 'OPEN', version = version + 1
            WHERE id = #{id} AND status = 'DRAFT' AND version = #{version}
            """)
    int openByIdAndVersion(@Param("id") Long id, @Param("version") int version);
}
