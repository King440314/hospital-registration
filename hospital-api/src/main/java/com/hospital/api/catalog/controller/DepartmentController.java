package com.hospital.api.catalog.controller;

import com.hospital.api.catalog.dto.DepartmentVO;
import com.hospital.api.catalog.dto.DoctorVO;
import com.hospital.api.catalog.service.CatalogService;
import com.hospital.common.api.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "科室", description = "科室与科室下医生查询（公开）")
@RestController
@RequestMapping("/api/v1/departments")
public class DepartmentController {

    private final CatalogService catalogService;

    public DepartmentController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @Operation(summary = "科室列表", description = "按 sort 升序返回所有启用科室")
    @GetMapping
    public Result<List<DepartmentVO>> list() {
        return Result.ok(catalogService.listDepartments());
    }

    @Operation(summary = "科室下的医生", description = "返回该科室所有启用医生")
    @GetMapping("/{id}/doctors")
    public Result<List<DoctorVO>> doctors(
            @Parameter(description = "科室 ID") @PathVariable("id") Long departmentId) {
        return Result.ok(catalogService.listDoctors(departmentId));
    }
}
