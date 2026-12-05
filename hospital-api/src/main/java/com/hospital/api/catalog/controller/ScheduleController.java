package com.hospital.api.catalog.controller;

import com.hospital.api.catalog.dto.ScheduleQuery;
import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.common.api.PageResult;
import com.hospital.common.api.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/schedules")
public class ScheduleController {

    private final ScheduleService scheduleService;

    public ScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @GetMapping
    public Result<PageResult<ScheduleVO>> page(@ModelAttribute ScheduleQuery query) {
        return Result.ok(scheduleService.page(query));
    }

    @GetMapping("/{id}")
    public Result<ScheduleVO> detail(@PathVariable("id") Long id) {
        return Result.ok(scheduleService.detail(id));
    }
}
