package com.hospital.domain.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyTest {

    @Test
    void negativeCentsRejected() {
        assertThatThrownBy(() -> new Money(-1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void plusAddsCents() {
        assertThat(new Money(500).plus(new Money(250)).cents()).isEqualTo(750);
        assertThat(new Money(0).plus(new Money(0)).cents()).isZero();
    }
}
