package com.hospital.api.catalog.controller;

import com.hospital.api.catalog.dto.DepartmentVO;
import com.hospital.api.catalog.dto.DoctorVO;
import com.hospital.api.catalog.service.CatalogService;
import com.hospital.common.api.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/departments")
public class DepartmentController {

    private final CatalogService catalogService;

    public DepartmentController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping
    public Result<List<DepartmentVO>> list() {
        return Result.ok(catalogService.listDepartments());
    }

    @GetMapping("/{id}/doctors")
    public Result<List<DoctorVO>> doctors(@PathVariable("id") Long departmentId) {
        return Result.ok(catalogService.listDoctors(departmentId));
    }
}
