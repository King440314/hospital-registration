package com.hospital.domain.reservation;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReservationTest {

    private final LocalDateTime expire = LocalDateTime.of(2026, 12, 20, 12, 0);
    private final LocalDateTime now = LocalDateTime.of(2026, 12, 20, 11, 0);

    private Reservation newReservation() {
        return new Reservation("REG20261220000001", 1L, 100L, expire);
    }

    @Test
    void payAssignsQueueNoAndIsIdempotent() {
        Reservation r = newReservation();
        assertThat(r.status()).isEqualTo(ReservationStatus.PENDING_PAY);
        r.pay(5);
        assertThat(r.status()).isEqualTo(ReservationStatus.PAID);
        assertThat(r.queueNo()).isEqualTo(5);
        r.pay(99);
        assertThat(r.queueNo()).isEqualTo(5);
        assertThat(r.orderNo()).isEqualTo("REG20261220000001");
        assertThat(r.userId()).isEqualTo(1L);
        assertThat(r.scheduleId()).isEqualTo(100L);
        assertThat(r.expireTime()).isEqualTo(expire);
    }

    @Test
    void cancelPaidOrUnpaid() {
        Reservation unpaid = newReservation();
        unpaid.cancel(false);
        assertThat(unpaid.status()).isEqualTo(ReservationStatus.CANCELLED);

        Reservation paid = newReservation();
        paid.pay(1);
        paid.cancel(true);
        assertThat(paid.status()).isEqualTo(ReservationStatus.REFUNDED);
    }

    @Test
    void expireOnlyWhenPastDeadlineAndPending() {
        Reservation r = newReservation();
        r.expireIfTimeout(now);
        assertThat(r.status()).isEqualTo(ReservationStatus.PENDING_PAY);
        r.expireIfTimeout(expire.plusSeconds(1));
        assertThat(r.status()).isEqualTo(ReservationStatus.EXPIRED);

        Reservation paid = newReservation();
        paid.pay(2);
        paid.expireIfTimeout(expire.plusDays(1));
        assertThat(paid.status()).isEqualTo(ReservationStatus.PAID);
    }

    @Test
    void completeAndSuspendAndIllegalTransition() {
        Reservation r = newReservation();
        r.pay(1);
        r.complete();
        assertThat(r.status()).isEqualTo(ReservationStatus.COMPLETED);

        Reservation r2 = newReservation();
        r2.pay(2);
        r2.suspend();
        assertThat(r2.status()).isEqualTo(ReservationStatus.SUSPENDED);
        assertThatThrownBy(() -> r2.complete()).isInstanceOf(IllegalStateException.class);

        Reservation r3 = newReservation();
        assertThatThrownBy(r3::complete).isInstanceOf(IllegalStateException.class);
    }
}
