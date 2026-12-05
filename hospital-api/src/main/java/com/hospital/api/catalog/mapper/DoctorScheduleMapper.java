package com.hospital.api.catalog.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.hospital.api.catalog.dto.ScheduleQuery;
import com.hospital.api.catalog.dto.ScheduleVO;
import org.apache.ibatis.annotations.Param;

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
}
