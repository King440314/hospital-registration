package com.hospital.common.enums;

/**
 * 取消 / 退号原因，对应接口文档 2.3 节 cancelReason。
 * 落库 registration.cancel_reason 存枚举名；入参不传或为空按 OTHER 处理。
 */
public enum CancelReason {
    /** 行程冲突 */
    SCHEDULE_CONFLICT,
    /** 病情变化 */
    CONDITION_CHANGED,
    /** 其他 */
    OTHER
}
