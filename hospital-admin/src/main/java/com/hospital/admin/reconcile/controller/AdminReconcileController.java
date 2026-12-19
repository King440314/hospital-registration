package com.hospital.admin.reconcile.controller;

import com.hospital.admin.reconcile.dto.ReconcileResultVO;
import com.hospital.admin.reconcile.service.ReconcileService;
import com.hospital.common.api.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 管理端库存对账接口。路径在 /api/v1/** 下，AuthInterceptor 已覆盖；
 * 管理员身份在 Service 校验（患者 token 返回 40300）。
 */
@Tag(name = "管理端-对账", description = "Redis vs DB 库存对账：检测 + 自动修复 + 审计")
@RestController
@RequestMapping("/api/v1/admin/stock")
public class AdminReconcileController {

    private final ReconcileService reconcileService;

    public AdminReconcileController(ReconcileService reconcileService) {
        this.reconcileService = reconcileService;
    }

    @Operation(summary = "库存对账",
            description = "按就诊日扫描 OPEN 号源：dbExpected = total - 有效单数，对比 Redis 快照；"
                    + "repair=true 立即修复（默认），repair=false 只检测")
    @GetMapping("/reconcile")
    public Result<ReconcileResultVO> reconcile(
            @Parameter(description = "就诊日期 yyyy-MM-dd", required = true)
            @RequestParam("workDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate workDate,
            @Parameter(description = "是否立即修复，默认 true；false 只检测")
            @RequestParam(value = "repair", defaultValue = "true") boolean repair) {
        return Result.ok(reconcileService.reconcileByWorkDate(workDate, repair));
    }
}
