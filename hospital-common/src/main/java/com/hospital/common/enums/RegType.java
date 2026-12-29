package com.hospital.common.enums;

/**
 * 号别，对应 DDL 中 doctor_schedule.reg_type 与 registration.reg_type。
 */
public enum RegType {
    /** 普通号 */
    NORMAL,
    /** 专家号 */
    EXPERT,
    /** 特需号 */
    SPECIAL
}
