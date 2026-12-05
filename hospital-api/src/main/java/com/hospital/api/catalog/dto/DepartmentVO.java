package com.hospital.api.catalog.dto;

public record DepartmentVO(Long departmentId, String name, Long parentId, Integer sort) {
}
