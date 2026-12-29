package com.hospital.common.enums;

/**
 * 排班状态，对应 DDL 中 doctor_schedule.status。
 */
public enum ScheduleStatus {
    /** 待放号 */
    DRAFT,
    /** 已放号，可预约 */
    OPEN,
    /** 号源已满 */
    FULL,
    /** 已截止（超过就诊日期） */
    CLOSED,
    /** 停诊 */
    SUSPENDED
}
