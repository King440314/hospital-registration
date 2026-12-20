package com.hospital.domain.reservation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReservationStatusTest {

    @Test
    void legalTransitions() {
        assertThat(ReservationStatus.PENDING_PAY.canGoTo(ReservationStatus.PAID)).isTrue();
        assertThat(ReservationStatus.PENDING_PAY.canGoTo(ReservationStatus.CANCELLED)).isTrue();
        assertThat(ReservationStatus.PENDING_PAY.canGoTo(ReservationStatus.EXPIRED)).isTrue();
        assertThat(ReservationStatus.PAID.canGoTo(ReservationStatus.REFUNDED)).isTrue();
        assertThat(ReservationStatus.PAID.canGoTo(ReservationStatus.COMPLETED)).isTrue();
        assertThat(ReservationStatus.PAID.canGoTo(ReservationStatus.SUSPENDED)).isTrue();
        assertThat(ReservationStatus.PAID.canGoTo(ReservationStatus.NO_SHOW)).isTrue();
        assertThat(ReservationStatus.SUSPENDED.canGoTo(ReservationStatus.REFUNDED)).isTrue();
    }

    @Test
    void terminalStatesHaveNoNext() {
        for (ReservationStatus s : new ReservationStatus[]{ReservationStatus.CANCELLED,
                ReservationStatus.EXPIRED, ReservationStatus.REFUNDED,
                ReservationStatus.COMPLETED, ReservationStatus.NO_SHOW}) {
            for (ReservationStatus next : ReservationStatus.values()) {
                assertThat(s.canGoTo(next)).as(s + " -> " + next).isFalse();
            }
        }
    }

    @Test
    void illegalTransitions() {
        assertThat(ReservationStatus.PENDING_PAY.canGoTo(ReservationStatus.COMPLETED)).isFalse();
        assertThat(ReservationStatus.PENDING_PAY.canGoTo(ReservationStatus.REFUNDED)).isFalse();
        assertThat(ReservationStatus.PAID.canGoTo(ReservationStatus.PENDING_PAY)).isFalse();
        assertThat(ReservationStatus.PAID.canGoTo(ReservationStatus.EXPIRED)).isFalse();
        assertThat(ReservationStatus.SUSPENDED.canGoTo(ReservationStatus.COMPLETED)).isFalse();
    }
}
