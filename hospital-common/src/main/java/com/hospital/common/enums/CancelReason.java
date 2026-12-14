package com.hospital.common.enums;

/**
 * 取消 / 退号原因，对应接口文档 2.3 节 cancelReason。
 * 落库 registration.cancel_reason 存枚举名；入参不传或为空按 OTHER 处理。
 */
public enum CancelReason {
    SCHEDULE_CONFLICT,
    CONDITION_CHANGED,
    OTHER
}
