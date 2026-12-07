package com.hospital.admin.schedule.controller;

import com.hospital.admin.schedule.dto.OpenResultVO;
import com.hospital.admin.schedule.service.AdminScheduleService;
import com.hospital.common.api.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端号源接口。路径在 /api/v1/** 下，已被 AuthInterceptor 拦截，必须带 token；
 * 管理员身份在 Service 里校验（患者 token 会得到 40300）。
 */
@Tag(name = "管理端-号源", description = "放号：DRAFT → OPEN 并把余量预热到 Redis")
@RestController
@RequestMapping("/api/v1/admin/schedules")
public class AdminScheduleController {

    private final AdminScheduleService adminScheduleService;

    public AdminScheduleController(AdminScheduleService adminScheduleService) {
        this.adminScheduleService = adminScheduleService;
    }

    @Operation(summary = "放号",
            description = "DRAFT 改为 OPEN 并把剩余量预热到 Redis；已是 OPEN 时重复调用幂等返回当前余量")
    @PostMapping("/{id}/open")
    public Result<OpenResultVO> open(
            @Parameter(description = "号源 ID", required = true) @PathVariable("id") Long id) {
        return Result.ok(adminScheduleService.open(id));
    }
}
