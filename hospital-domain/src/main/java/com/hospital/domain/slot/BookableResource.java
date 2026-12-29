package com.hospital.domain.slot;

/**
 * 可预约资源统一抽象。
 * 目前只有医生号源，将来加检查号 / 床位时不用改预约域。
 */
public interface BookableResource {

    Long resourceId();

    ResourceType type();

    enum ResourceType {
        /** 医生号源 */
        DOCTOR_SLOT,
        /** 检查号源 */
        EXAM_SLOT
    }
}
