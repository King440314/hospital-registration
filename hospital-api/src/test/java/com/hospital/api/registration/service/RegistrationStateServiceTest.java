package com.hospital.api.registration.service;

import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RegistrationStateServiceTest {

    private RegistrationMapper mapper;
    private RegistrationStateService service;

    @BeforeEach
    void setUp() {
        mapper = mock(RegistrationMapper.class);
        service = new RegistrationStateService(mapper);
    }

    private static void assertCode(Throwable e, int code) {
        assertThat(e).isInstanceOf(BizException.class);
        assertThat(((BizException) e).getCode()).isEqualTo(code);
    }

    @Test
    void transitSuccessAndConcurrentMiss() {
        when(mapper.transitStatus(1L, "PENDING_PAY", "PAID")).thenReturn(1);
        assertThat(service.transit(1L, "PENDING_PAY", "PAID")).isTrue();

        when(mapper.transitStatus(2L, "PENDING_PAY", "PAID")).thenReturn(0);
        assertThat(service.transit(2L, "PENDING_PAY", "PAID")).isFalse();
    }

    @Test
    void transitRejectsIllegalAndUnknownStates() {
        assertThatThrownBy(() -> service.transit(1L, "PENDING_PAY", "COMPLETED"))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));
        verify(mapper, never()).transitStatus(anyLong(), anyString(), anyString());

        assertThatThrownBy(() -> service.transit(1L, null, "PAID"))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));
        assertThatThrownBy(() -> service.transit(1L, "UNKNOWN", "PAID"))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));
        assertThatThrownBy(() -> service.transit(1L, "PENDING_PAY", " "))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));
    }

    @Test
    void cancelSuccessMissAndIllegal() {
        when(mapper.cancelTransit(1L, "PAID", "REFUNDED", "OTHER")).thenReturn(1);
        assertThat(service.cancel(1L, "PAID", "REFUNDED", "OTHER")).isTrue();

        when(mapper.cancelTransit(2L, "PENDING_PAY", "CANCELLED", "OTHER")).thenReturn(0);
        assertThat(service.cancel(2L, "PENDING_PAY", "CANCELLED", "OTHER")).isFalse();
    }

    @Test
    void cancelRejectsNonTerminalTargetAndIllegalPair() {
        assertThatThrownBy(() -> service.cancel(1L, "PENDING_PAY", "PAID", "OTHER"))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));
        assertThatThrownBy(() -> service.cancel(1L, "PAID", "CANCELLED", "OTHER"))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));
        assertThatThrownBy(() -> service.cancel(1L, "CANCELLED", "REFUNDED", "OTHER"))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));
    }
}
