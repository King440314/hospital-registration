package com.hospital.common.enums;

/**
 * 挂号单状态，对应 DDL 中 registration.status，与 domain 模块的 ReservationStatus 同值。
 * 注意：允许的流转关系以 domain 的 ReservationStatus 状态机为准，本枚举只用于接口出入参与落库映射。
 */
public enum RegistrationStatus {
    PENDING_PAY,
    PAID,
    CANCELLED,
    EXPIRED,
    REFUNDED,
    COMPLETED,
    SUSPENDED,
    NO_SHOW
}
