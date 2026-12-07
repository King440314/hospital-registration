package com.hospital.api.catalog.controller;

import com.hospital.api.catalog.dto.ScheduleQuery;
import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.dto.StockVO;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.common.api.PageResult;
import com.hospital.common.api.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "号源", description = "号源列表与详情查询（公开）")
@RestController
@RequestMapping("/api/v1/schedules")
public class ScheduleController {

    private final ScheduleService scheduleService;

    public ScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @Operation(summary = "号源列表", description = "分页查询号源；onlyAvailable 默认 true，只返回有余量的号源")
    @GetMapping
    public Result<PageResult<ScheduleVO>> page(@ParameterObject @ModelAttribute ScheduleQuery query) {
        return Result.ok(scheduleService.page(query));
    }

    @Operation(summary = "号源详情", description = "按号源 ID 查询单条排班")
    @GetMapping("/{id}")
    public Result<ScheduleVO> detail(
            @Parameter(description = "号源 ID") @PathVariable("id") Long id) {
        return Result.ok(scheduleService.detail(id));
    }

    @Operation(summary = "号源余量",
            description = "同时返回 DB 余量与 Redis 快照，diff 为对账雏形；preheated=false 表示该号源还未预热")
    @GetMapping("/{id}/stock")
    public Result<StockVO> stock(
            @Parameter(description = "号源 ID") @PathVariable("id") Long id) {
        return Result.ok(scheduleService.stock(id));
    }
}
