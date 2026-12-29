package com.hospital.common.enums;

/**
 * 就诊时段，对应 DDL 中 doctor_schedule.period。
 * 接口层与 DAO 层使用本枚举；领域层 Slot.Period 与之取值一致。
 */
public enum Period {
    /** 上午 */
    AM,
    /** 下午 */
    PM
}
