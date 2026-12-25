package com.hospital.api.config.sentinel;

import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SentinelGuardTest {

    private final SentinelGuard guard = new SentinelGuard();

    @Test
    void returnsActionResult() {
        String result = guard.execute("test.ok", 1L, () -> "ok");
        assertThat(result).isEqualTo("ok");
    }

    @Test
    void dataAccessExceptionIsDegradedToRateLimited() {
        assertThatThrownBy(() -> guard.execute("test.infra", 1L, () -> {
            throw new DataAccessResourceFailureException("redis down");
        }))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> {
                    BizException biz = (BizException) ex;
                    assertThat(biz.getCode()).isEqualTo(ErrorCode.RATE_LIMITED.code());
                    assertThat(biz.getMessage()).isEqualTo("系统繁忙，请稍后重试");
                });
    }

    @Test
    void businessExceptionPassesThrough() {
        assertThatThrownBy(() -> guard.execute("test.biz", 1L, () -> {
            throw BizException.of(ErrorCode.NO_STOCK, "号源已约满");
        }))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> assertThat(((BizException) ex).getCode())
                        .isEqualTo(ErrorCode.NO_STOCK.code()));
    }
}
