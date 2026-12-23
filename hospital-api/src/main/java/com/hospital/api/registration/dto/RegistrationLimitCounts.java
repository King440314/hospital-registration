package com.hospital.api.registration.dto;

/**
 * 限购计数聚合结果（12/23 优化：三条 COUNT 合并为一条 SQL）。
 * <p>
 * 口径与 {@code RegistrationLimitService} 一致：只统计
 * {@code user_id = ? AND active_flag = 1 AND work_date = ?} 的有效单。
 */
public class RegistrationLimitCounts {

    private int doctorCount;
    private int departmentCount;
    private int dayCount;

    public int getDoctorCount() {
        return doctorCount;
    }

    public void setDoctorCount(int doctorCount) {
        this.doctorCount = doctorCount;
    }

    public int getDepartmentCount() {
        return departmentCount;
    }

    public void setDepartmentCount(int departmentCount) {
        this.departmentCount = departmentCount;
    }

    public int getDayCount() {
        return dayCount;
    }

    public void setDayCount(int dayCount) {
        this.dayCount = dayCount;
    }
}
