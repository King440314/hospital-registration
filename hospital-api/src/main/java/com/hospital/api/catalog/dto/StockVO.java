package com.hospital.api.catalog.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDate;

/**
 * 号源余量视图：把 DB 余量和 Redis 快照摆在一起看。
 * <p>
 * {@code diff = dbAvailable - redisAvailable}，正常应为 0；
 * 非 0 就是不一致信号，12/19 的对账 Job 直接复用这套口径。
 */
public class StockVO {

    private Long scheduleId;
    private LocalDate workDate;
    private String status;
    private Integer totalSlots;

    /** DB 余量，对账基准 */
    private Integer dbAvailable;

    /** Redis 余量，抢号唯一判据；未预热时为 null */
    private Integer redisAvailable;

    /** 是否已预热。false 时 redisAvailable 必为 null，抢号会返回"未预热"而不是"售罄" */
    private Boolean preheated;

    /** dbAvailable - redisAvailable，未预热时为 null */
    private Integer diff;

    @JsonFormat(pattern = "yyyy-MM-dd")
    public LocalDate getWorkDate() {
        return workDate;
    }

    public void setWorkDate(LocalDate workDate) {
        this.workDate = workDate;
    }

    public Long getScheduleId() {
        return scheduleId;
    }

    public void setScheduleId(Long scheduleId) {
        this.scheduleId = scheduleId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getTotalSlots() {
        return totalSlots;
    }

    public void setTotalSlots(Integer totalSlots) {
        this.totalSlots = totalSlots;
    }

    public Integer getDbAvailable() {
        return dbAvailable;
    }

    public void setDbAvailable(Integer dbAvailable) {
        this.dbAvailable = dbAvailable;
    }

    public Integer getRedisAvailable() {
        return redisAvailable;
    }

    public void setRedisAvailable(Integer redisAvailable) {
        this.redisAvailable = redisAvailable;
    }

    public Boolean getPreheated() {
        return preheated;
    }

    public void setPreheated(Boolean preheated) {
        this.preheated = preheated;
    }

    public Integer getDiff() {
        return diff;
    }

    public void setDiff(Integer diff) {
        this.diff = diff;
    }
}
