package com.hospital.domain.slot;

import com.hospital.domain.common.Money;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SlotTest {

    private final LocalDateTime now = LocalDateTime.of(2026, 12, 20, 8, 0);
    private final LocalDateTime past = now.minusHours(1);
    private final LocalDateTime future = now.plusHours(1);

    private Slot slot(int capacity, LocalDateTime openTime) {
        return new Slot(new Slot.SlotId(1L), 10L, 20L, LocalDate.of(2026, 12, 25),
                Slot.Period.AM, Slot.RegType.NORMAL, capacity, new Money(1000), openTime);
    }

    @Test
    void constructorRejectsNonPositiveCapacity() {
        assertThatThrownBy(() -> slot(0, past)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> slot(-1, past)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void openRequiresDraftAndOpenTimePassed() {
        Slot s = slot(2, future);
        s.open(now);
        assertThat(s.status()).isEqualTo(Slot.Status.DRAFT);

        Slot s2 = slot(2, past);
        s2.open(now);
        assertThat(s2.status()).isEqualTo(Slot.Status.OPEN);
        assertThat(s2.bookable(now)).isTrue();
        assertThat(s2.resourceId()).isEqualTo(1L);
        assertThat(s2.type()).isEqualTo(BookableResource.ResourceType.DOCTOR_SLOT);
        assertThat(s2.workDate()).isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(s2.period()).isEqualTo(Slot.Period.AM);
        assertThat(s2.regType()).isEqualTo(Slot.RegType.NORMAL);
        assertThat(s2.price().cents()).isEqualTo(1000);
    }

    @Test
    void holdToFullAndReleaseBackToOpen() {
        Slot s = slot(1, past);
        s.open(now);
        s.hold();
        assertThat(s.available()).isZero();
        assertThat(s.status()).isEqualTo(Slot.Status.FULL);
        assertThat(s.bookable(now)).isFalse();

        assertThatThrownBy(s::hold).isInstanceOf(IllegalStateException.class);

        s.release();
        assertThat(s.available()).isEqualTo(1);
        assertThat(s.status()).isEqualTo(Slot.Status.OPEN);
        s.release();
        assertThat(s.available()).isEqualTo(1);
    }

    @Test
    void holdRejectedWhenNotOpen() {
        Slot s = slot(2, past);
        assertThatThrownBy(s::hold).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void closeAndSuspend() {
        Slot s = slot(2, past);
        s.open(now);
        s.close();
        assertThat(s.status()).isEqualTo(Slot.Status.CLOSED);
        assertThat(s.bookable(now)).isFalse();

        Slot s2 = slot(2, past);
        s2.open(now);
        s2.suspend();
        assertThat(s2.status()).isEqualTo(Slot.Status.SUSPENDED);
    }
}
