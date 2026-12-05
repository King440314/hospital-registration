package com.hospital.api.catalog.dto;

public record DoctorVO(Long doctorId, String name, String title, Long departmentId,
                       String avatar, String goodAt) {
}
