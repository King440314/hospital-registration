package com.hospital.common.enums;

/**
 * 挂号单状态，对应 DDL 中 registration.status，与 domain 模块的 ReservationStatus 同值。
 * 注意：允许的流转关系以 domain 的 ReservationStatus 状态机为准，本枚举只用于接口出入参与落库映射。
 */
public enum RegistrationStatus {
    /** 待支付 */
    PENDING_PAY,
    /** 已支付（已预约） */
    PAID,
    /** 已取消（未支付主动取消） */
    CANCELLED,
    /** 已过期（超时未支付） */
    EXPIRED,
    /** 已退号（已支付后取消） */
    REFUNDED,
    /** 已完成就诊 */
    COMPLETED,
    /** 停诊作废 */
    SUSPENDED,
    /** 爽约 */
    NO_SHOW
}
