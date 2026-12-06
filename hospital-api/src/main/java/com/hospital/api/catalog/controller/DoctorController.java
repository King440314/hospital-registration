package com.hospital.api.catalog.controller;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.common.api.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@Tag(name = "医生", description = "医生排班查询（公开）")
@RestController
@RequestMapping("/api/v1/doctors")
public class DoctorController {

    private final ScheduleService scheduleService;

    public DoctorController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @Operation(summary = "医生排班", description = "查询指定医生在日期区间内的排班，跨度不能超过 14 天")
    @GetMapping("/{id}/schedules")
    public Result<List<ScheduleVO>> schedules(
            @Parameter(description = "医生 ID") @PathVariable("id") Long doctorId,
            @Parameter(description = "开始日期，yyyy-MM-dd")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "结束日期，yyyy-MM-dd")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.ok(scheduleService.listByDoctor(doctorId, startDate, endDate));
    }
}
