package com.hospital.common.enums;

/**
 * 排班状态，对应 DDL 中 doctor_schedule.status。
 */
public enum ScheduleStatus {
    DRAFT,
    OPEN,
    FULL,
    CLOSED,
    SUSPENDED
}
