package com.hospital.api.waitlist.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 候补记录 waitlist 的持久化对象。
 * <p>
 * 为什么 Redis ZSet 之外还要这张表：ZSet 只负责排队顺序与位置；
 * waitlistId、我的候补列表、通知状态与时间需要持久化留痕。
 * 唯一索引 {@code uk_user_schedule_active(user_id, schedule_id, active_flag)}
 * 保证同一用户同一号源最多一条有效候补；取消/抢到后 active_flag 置 NULL，允许重新排队。
 */
@TableName("waitlist")
public class Waitlist {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    private Long scheduleId;
    private String status;
    private Integer activeFlag;
    private LocalDateTime notifyTime;
    private LocalDateTime notifyExpireTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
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

    public Integer getActiveFlag() {
        return activeFlag;
    }

    public void setActiveFlag(Integer activeFlag) {
        this.activeFlag = activeFlag;
    }

    public LocalDateTime getNotifyTime() {
        return notifyTime;
    }

    public void setNotifyTime(LocalDateTime notifyTime) {
        this.notifyTime = notifyTime;
    }

    public LocalDateTime getNotifyExpireTime() {
        return notifyExpireTime;
    }

    public void setNotifyExpireTime(LocalDateTime notifyExpireTime) {
        this.notifyExpireTime = notifyExpireTime;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public LocalDateTime getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(LocalDateTime updateTime) {
        this.updateTime = updateTime;
    }
}
