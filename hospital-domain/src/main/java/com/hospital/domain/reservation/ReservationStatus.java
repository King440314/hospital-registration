package com.hospital.domain.reservation;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 挂号单状态机。
 * 合法流转写死在枚举里，Service 无权直接改状态。
 */
public enum ReservationStatus {

    PENDING_PAY,
    PAID,
    CANCELLED,
    EXPIRED,
    REFUNDED,
    COMPLETED,
    SUSPENDED,
    NO_SHOW;

    private static final Map<ReservationStatus, Set<ReservationStatus>> NEXT = Map.of(
            PENDING_PAY, EnumSet.of(PAID, CANCELLED, EXPIRED),
            PAID, EnumSet.of(REFUNDED, COMPLETED, SUSPENDED, NO_SHOW),
            SUSPENDED, EnumSet.of(REFUNDED),
            CANCELLED, EnumSet.noneOf(ReservationStatus.class),
            EXPIRED, EnumSet.noneOf(ReservationStatus.class),
            REFUNDED, EnumSet.noneOf(ReservationStatus.class),
            COMPLETED, EnumSet.noneOf(ReservationStatus.class),
            NO_SHOW, EnumSet.noneOf(ReservationStatus.class)
    );

    public boolean canGoTo(ReservationStatus next) {
        return NEXT.getOrDefault(this, Set.of()).contains(next);
    }
}
