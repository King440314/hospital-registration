package com.hospital.api.catalog.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hospital.api.catalog.dto.ScheduleQuery;
import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.mapper.DoctorMapper;
import com.hospital.api.catalog.mapper.DoctorScheduleMapper;
import com.hospital.common.api.PageResult;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class ScheduleService {

    private static final int MAX_RANGE_DAYS = 14;

    private final DoctorScheduleMapper scheduleMapper;
    private final DoctorMapper doctorMapper;

    public ScheduleService(DoctorScheduleMapper scheduleMapper, DoctorMapper doctorMapper) {
        this.scheduleMapper = scheduleMapper;
        this.doctorMapper = doctorMapper;
    }

    public List<ScheduleVO> listByDoctor(Long doctorId, LocalDate startDate, LocalDate endDate) {
        if (doctorId == null) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "医生 ID 不能为空");
        }
        if (startDate == null || endDate == null) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "startDate 和 endDate 不能为空");
        }
        if (endDate.isBefore(startDate)) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "endDate 不能早于 startDate");
        }
        long days = ChronoUnit.DAYS.between(startDate, endDate) + 1;
        if (days > MAX_RANGE_DAYS) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "查询跨度不能超过 14 天");
        }
        if (doctorMapper.selectById(doctorId) == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "医生不存在");
        }
        return scheduleMapper.selectByDoctorAndRange(doctorId, startDate, endDate);
    }

    public PageResult<ScheduleVO> page(ScheduleQuery query) {
        if (query.getPageNum() < 1) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "pageNum 必须大于 0");
        }
        if (query.getPageSize() < 1 || query.getPageSize() > 100) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "pageSize 必须在 1~100 之间");
        }
        if (query.getOnlyAvailable() == null) {
            query.setOnlyAvailable(Boolean.TRUE);
        }
        Page<ScheduleVO> page = new Page<>(query.getPageNum(), query.getPageSize());
        IPage<ScheduleVO> result = scheduleMapper.selectSchedulePage(page, query);
        return PageResult.of(result.getCurrent(), result.getSize(), result.getTotal(), result.getRecords());
    }

    public ScheduleVO detail(Long id) {
        ScheduleVO schedule = scheduleMapper.selectDetail(id);
        if (schedule == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "号源不存在");
        }
        return schedule;
    }
}
