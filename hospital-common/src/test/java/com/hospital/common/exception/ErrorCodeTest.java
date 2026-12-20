package com.hospital.common.exception;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;
import static org.springframework.http.HttpStatus.TOO_MANY_REQUESTS;

class ErrorCodeTest {

    @Test
    void codesAreUnique() {
        Set<Integer> codes = new HashSet<>();
        for (ErrorCode code : ErrorCode.values()) {
            assertThat(codes.add(code.code())).as("duplicate code " + code.code()).isTrue();
        }
    }

    @Test
    void httpStatusMapping() {
        assertThat(ErrorCode.NO_STOCK.httpStatus()).isEqualTo(CONFLICT);
        assertThat(ErrorCode.BLACKLISTED.httpStatus().value()).isEqualTo(403);
        assertThat(ErrorCode.RATE_LIMITED.httpStatus()).isEqualTo(TOO_MANY_REQUESTS);
        assertThat(ErrorCode.RATE_LIMITED.code()).isEqualTo(42900);
        assertThat(ErrorCode.SUCCESS.code()).isZero();
    }
}
