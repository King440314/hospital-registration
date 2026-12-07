package com.hospital.admin.schedule.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * doctor_schedule 的"放号视角"投影：只取放号/预热需要的列。
 * <p>
 * 刻意不复用 hospital-api 的 DoctorSchedule 实体：admin 与 api 是平级模块，
 * 谁依赖谁都会把模块边界弄脏。这里字段少、只有一个用途，重复成本可接受。
 */
public class ScheduleRow {

    private Long id;
    private Integer totalSlots;
    private Integer availableSlots;
    private LocalDate workDate;
    private String status;
    private LocalDateTime openTime;
    private Integer version;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Integer getTotalSlots() {
        return totalSlots;
    }

    public void setTotalSlots(Integer totalSlots) {
        this.totalSlots = totalSlots;
    }

    public Integer getAvailableSlots() {
        return availableSlots;
    }

    public void setAvailableSlots(Integer availableSlots) {
        this.availableSlots = availableSlots;
    }

    public LocalDate getWorkDate() {
        return workDate;
    }

    public void setWorkDate(LocalDate workDate) {
        this.workDate = workDate;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public LocalDateTime getOpenTime() {
        return openTime;
    }

    public void setOpenTime(LocalDateTime openTime) {
        this.openTime = openTime;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }
}
