package com.hospital.api.registration.service;

import com.hospital.api.registration.dto.PayResponse;
import com.hospital.api.registration.entity.Registration;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.web.UserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentServiceTest {

    private RegistrationMapper registrationMapper;
    private OrderExpireHandler expireHandler;
    private StringRedisTemplate redis;
    private ValueOperations<String, String> valueOps;
    private TransactionTemplate transactionTemplate;
    private PaymentService service;
    private Registration reg;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        registrationMapper = mock(RegistrationMapper.class);
        expireHandler = mock(OrderExpireHandler.class);
        redis = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        transactionTemplate = mock(TransactionTemplate.class);
        service = new PaymentService(registrationMapper, expireHandler, redis, transactionTemplate);

        reg = new Registration();
        reg.setId(1L);
        reg.setOrderNo("REG001");
        reg.setUserId(1L);
        reg.setScheduleId(100L);
        reg.setWorkDate(LocalDate.now().plusDays(1));
        reg.setStatus("PENDING_PAY");
        reg.setExpireTime(LocalDateTime.now().plusMinutes(10));

        UserContext.set(1L, "PATIENT");
        when(registrationMapper.selectByOrderNo("REG001")).thenReturn(reg);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(transactionTemplate.execute(any(TransactionCallback.class))).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(mock(TransactionStatus.class));
        });
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private static void assertCode(Throwable e, int code) {
        assertThat(e).isInstanceOf(BizException.class);
        assertThat(((BizException) e).getCode()).isEqualTo(code);
    }

    @Test
    void pay_authNotFoundAndOtherOwner() {
        UserContext.clear();
        assertThatThrownBy(() -> service.pay("REG001", "MOCK"))
                .satisfies(e -> assertCode(e, ErrorCode.UNAUTHORIZED.code()));

        UserContext.set(1L, "PATIENT");
        when(registrationMapper.selectByOrderNo("REG001")).thenReturn(null);
        assertThatThrownBy(() -> service.pay("REG001", "MOCK"))
                .satisfies(e -> assertCode(e, ErrorCode.NOT_FOUND.code()));

        when(registrationMapper.selectByOrderNo("REG001")).thenReturn(reg);
        reg.setUserId(2L);
        assertThatThrownBy(() -> service.pay("REG001", "MOCK"))
                .satisfies(e -> assertCode(e, ErrorCode.NOT_FOUND.code()));
    }

    @Test
    void pay_alreadyPaidIdempotent() {
        reg.setStatus("PAID");
        reg.setQueueNo(5);
        LocalDateTime payTime = LocalDateTime.now().minusMinutes(1);
        reg.setPayTime(payTime);

        PayResponse r = service.pay("REG001", "MOCK");
        assertThat(r.status()).isEqualTo("PAID");
        assertThat(r.queueNo()).isEqualTo(5);
        assertThat(r.payTime()).isEqualTo(payTime);
        verify(transactionTemplate, never()).execute(any(TransactionCallback.class));
    }

    @Test
    void pay_illegalStatus() {
        reg.setStatus("CANCELLED");
        assertThatThrownBy(() -> service.pay("REG001", "MOCK"))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));
        verify(transactionTemplate, never()).execute(any(TransactionCallback.class));
    }

    @Test
    void pay_expiredTriggersExpireHandlerThenRejects() {
        reg.setExpireTime(LocalDateTime.now().minusMinutes(1));
        assertThatThrownBy(() -> service.pay("REG001", "MOCK"))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));
        verify(expireHandler).handle("REG001");
        verify(transactionTemplate, never()).execute(any(TransactionCallback.class));
    }

    @Test
    void pay_transactionLostRace_latestPaidIsIdempotent() {
        when(registrationMapper.markPaid(any(Long.class), any(LocalDateTime.class))).thenReturn(0);
        Registration latest = new Registration();
        latest.setOrderNo("REG001");
        latest.setStatus("PAID");
        latest.setQueueNo(7);
        latest.setPayTime(LocalDateTime.now());
        when(registrationMapper.selectByOrderNo("REG001")).thenReturn(reg, latest);

        PayResponse r = service.pay("REG001", "MOCK");
        assertThat(r.status()).isEqualTo("PAID");
        assertThat(r.queueNo()).isEqualTo(7);
    }

    @Test
    void pay_transactionLostRace_statusChangedThrows40905() {
        when(registrationMapper.markPaid(any(Long.class), any(LocalDateTime.class))).thenReturn(0);
        Registration latest = new Registration();
        latest.setStatus("CANCELLED");
        when(registrationMapper.selectByOrderNo("REG001")).thenReturn(reg, latest);
        assertThatThrownBy(() -> service.pay("REG001", "MOCK"))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));
    }

    @Test
    void pay_successAllocatesQueueNoAndUpdates() {
        when(registrationMapper.markPaid(any(Long.class), any(LocalDateTime.class))).thenReturn(1);
        when(valueOps.increment("queue:100")).thenReturn(2L);

        PayResponse r = service.pay("REG001", null);

        assertThat(r.status()).isEqualTo("PAID");
        assertThat(r.queueNo()).isEqualTo(2);
        assertThat(r.orderNo()).isEqualTo("REG001");
        verify(registrationMapper).updateQueueNo(1L, 2);
    }

    @Test
    void pay_redisUnavailableDegradesToRateLimitedAndRollsBack() {
        when(registrationMapper.markPaid(any(Long.class), any(LocalDateTime.class))).thenReturn(1);
        when(valueOps.increment("queue:100")).thenThrow(new RedisConnectionFailureException("redis down"));

        assertThatThrownBy(() -> service.pay("REG001", "MOCK"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> {
                    assertCode(e, ErrorCode.RATE_LIMITED.code());
                    assertThat(((BizException) e).getMessage()).isEqualTo("系统繁忙，请稍后重试");
                });
        verify(registrationMapper, never()).updateQueueNo(any(Long.class), any(Integer.class));
    }

    @Test
    void pay_firstQueueNoSetsTtlAndNullIncrementFallsBackToOne() {
        when(registrationMapper.markPaid(any(Long.class), any(LocalDateTime.class))).thenReturn(1);
        when(valueOps.increment("queue:100")).thenReturn(1L);
        PayResponse r = service.pay("REG001", "MOCK");
        assertThat(r.queueNo()).isEqualTo(1);
        verify(redis).expire(anyString(), any(Duration.class));

        when(valueOps.increment("queue:100")).thenReturn(null);
        PayResponse r2 = service.pay("REG001", "MOCK");
        assertThat(r2.queueNo()).isEqualTo(1);
    }
}
