package com.hospital.api.catalog.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDate;
import java.time.LocalDateTime;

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

    /** 契约字段（接口文档 4.3）：对外展示的余量，优先 Redis 快照，未预热时回退 DB 值 */
    private Integer availableSlots;

    /** 契约字段（接口文档 4.3）：服务端时间，客户端据此校时与判断是否到放号时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime serverTime;

    /** 契约字段（接口文档 4.3）：本次余量是否来自 Redis 快照；false 表示读的是 DB 兜底值 */
    private Boolean cacheHit;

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

    public Integer getAvailableSlots() {
        return availableSlots;
    }

    public void setAvailableSlots(Integer availableSlots) {
        this.availableSlots = availableSlots;
    }

    public LocalDateTime getServerTime() {
        return serverTime;
    }

    public void setServerTime(LocalDateTime serverTime) {
        this.serverTime = serverTime;
    }

    public Boolean getCacheHit() {
        return cacheHit;
    }

    public void setCacheHit(Boolean cacheHit) {
        this.cacheHit = cacheHit;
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

    @Override
    public String toString() {
        return "StockVO{scheduleId=" + scheduleId
                + ", workDate=" + workDate
                + ", status='" + status + '\''
                + ", totalSlots=" + totalSlots
                + ", availableSlots=" + availableSlots
                + ", serverTime=" + serverTime
                + ", cacheHit=" + cacheHit
                + ", dbAvailable=" + dbAvailable
                + ", redisAvailable=" + redisAvailable
                + ", preheated=" + preheated
                + ", diff=" + diff
                + '}';
    }
}
