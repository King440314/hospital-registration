package com.hospital.domain.common;

/** 金额值对象，单位：分。禁止 double。 */
public record Money(int cents) {

    public Money {
        if (cents < 0) {
            throw new IllegalArgumentException("金额不能为负");
        }
    }

    public Money plus(Money other) {
        return new Money(this.cents + other.cents);
    }
}
