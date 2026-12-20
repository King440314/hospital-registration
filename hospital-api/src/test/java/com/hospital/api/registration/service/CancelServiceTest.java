package com.hospital.api.registration.service;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.mapper.DoctorScheduleMapper;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.api.registration.dto.CancelResponse;
import com.hospital.api.registration.entity.Registration;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.api.waitlist.service.WaitlistNotifyService;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.stock.SlotStockRepository;
import com.hospital.common.web.UserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CancelServiceTest {

    private RegistrationMapper registrationMapper;
    private DoctorScheduleMapper scheduleMapper;
    private RegistrationStateService stateService;
    private ScheduleService scheduleService;
    private SlotStockRepository stockRepository;
    private TransactionTemplate transactionTemplate;
    private WaitlistNotifyService waitlistNotifyService;
    private CancelService service;
    private Registration reg;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        registrationMapper = mock(RegistrationMapper.class);
        scheduleMapper = mock(DoctorScheduleMapper.class);
        stateService = mock(RegistrationStateService.class);
        scheduleService = mock(ScheduleService.class);
        stockRepository = mock(SlotStockRepository.class);
        transactionTemplate = mock(TransactionTemplate.class);
        waitlistNotifyService = mock(WaitlistNotifyService.class);
        service = new CancelService(registrationMapper, scheduleMapper, stateService,
                scheduleService, stockRepository, transactionTemplate, waitlistNotifyService);

        reg = new Registration();
        reg.setId(1L);
        reg.setOrderNo("REG001");
        reg.setUserId(1L);
        reg.setScheduleId(100L);
        reg.setAmount(1000);
        reg.setStatus("PENDING_PAY");

        UserContext.set(1L, "PATIENT");
        when(registrationMapper.selectByOrderNo("REG001")).thenReturn(reg);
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
    void cancel_notLoggedInAndBlankOrderAndNotFound() {
        UserContext.clear();
        assertThatThrownBy(() -> service.cancel("REG001", null))
                .satisfies(e -> assertCode(e, ErrorCode.UNAUTHORIZED.code()));

        UserContext.set(1L, "PATIENT");
        assertThatThrownBy(() -> service.cancel(" ", null))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));

        when(registrationMapper.selectByOrderNo("REG001")).thenReturn(null);
        assertThatThrownBy(() -> service.cancel("REG001", null))
                .satisfies(e -> assertCode(e, ErrorCode.NOT_FOUND.code()));

        when(registrationMapper.selectByOrderNo("REG001")).thenReturn(reg);
        reg.setUserId(2L);
        assertThatThrownBy(() -> service.cancel("REG001", null))
                .satisfies(e -> assertCode(e, ErrorCode.NOT_FOUND.code()));
    }

    @Test
    void cancel_invalidReasonAndIllegalStatus() {
        assertThatThrownBy(() -> service.cancel("REG001", "BAD"))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));

        reg.setStatus("EXPIRED");
        assertThatThrownBy(() -> service.cancel("REG001", null))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));

        reg.setStatus("COMPLETED");
        assertThatThrownBy(() -> service.cancel("REG001", null))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));

        reg.setStatus("SUSPENDED");
        assertThatThrownBy(() -> service.cancel("REG001", null))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));
        verifyNoInteractions(transactionTemplate);
    }

    @Test
    void cancel_alreadyCancelledOrRefundedIsIdempotent() {
        reg.setStatus("CANCELLED");
        CancelResponse cancelled = service.cancel("REG001", null);
        assertThat(cancelled.status()).isEqualTo("CANCELLED");
        assertThat(cancelled.refundAmount()).isZero();
        assertThat(cancelled.stockRestored()).isFalse();

        reg.setStatus("REFUNDED");
        CancelResponse refunded = service.cancel("REG001", null);
        assertThat(refunded.status()).isEqualTo("REFUNDED");
        assertThat(refunded.refundAmount()).isEqualTo(1000);
        assertThat(refunded.stockRestored()).isFalse();
        verifyNoInteractions(transactionTemplate, stockRepository);
    }

    @Test
    void cancel_pendingPaySuccess_restoresStockAndNotifiesWaitlist() {
        when(stateService.cancel(1L, "PENDING_PAY", "CANCELLED", "OTHER")).thenReturn(true);
        when(scheduleMapper.increaseAvailable(100L)).thenReturn(1);
        ScheduleVO slot = new ScheduleVO();
        slot.setTotalSlots(10);
        when(scheduleService.detail(100L)).thenReturn(slot);
        when(stockRepository.release(100L, 1L, 10)).thenReturn(SlotStockRepository.ReleaseOutcome.RELEASED);

        CancelResponse r = service.cancel("REG001", null);

        assertThat(r.status()).isEqualTo("CANCELLED");
        assertThat(r.refundAmount()).isZero();
        assertThat(r.stockRestored()).isTrue();
        verify(stateService).cancel(1L, "PENDING_PAY", "CANCELLED", "OTHER");
        verify(scheduleMapper).increaseAvailable(100L);
        verify(stockRepository).release(100L, 1L, 10);
        verify(waitlistNotifyService).notifyStockRestored(100L);
    }

    @Test
    void cancel_paidRefund_successAndDbCapWarn() {
        reg.setStatus("PAID");
        when(stateService.cancel(1L, "PAID", "REFUNDED", "CONDITION_CHANGED")).thenReturn(true);
        when(scheduleMapper.increaseAvailable(100L)).thenReturn(0);
        ScheduleVO slot = new ScheduleVO();
        slot.setTotalSlots(10);
        when(scheduleService.detail(100L)).thenReturn(slot);
        when(stockRepository.release(100L, 1L, 10)).thenReturn(SlotStockRepository.ReleaseOutcome.RELEASED);

        CancelResponse r = service.cancel("REG001", "condition_changed");

        assertThat(r.status()).isEqualTo("REFUNDED");
        assertThat(r.refundAmount()).isEqualTo(1000);
        assertThat(r.stockRestored()).isTrue();
        verify(stateService).cancel(1L, "PAID", "REFUNDED", "CONDITION_CHANGED");
    }

    @Test
    void cancel_concurrentAlreadyTerminal_returnsIdempotent() {
        when(stateService.cancel(1L, "PENDING_PAY", "CANCELLED", "OTHER")).thenReturn(false);
        Registration latest = new Registration();
        latest.setOrderNo("REG001");
        latest.setStatus("CANCELLED");
        latest.setAmount(1000);
        when(registrationMapper.selectByOrderNo("REG001")).thenReturn(reg, latest);

        CancelResponse r = service.cancel("REG001", null);
        assertThat(r.status()).isEqualTo("CANCELLED");
        assertThat(r.stockRestored()).isFalse();
        verify(scheduleMapper, never()).increaseAvailable(anyLong());
        verifyNoInteractions(stockRepository);
    }

    @Test
    void cancel_concurrentStatusChangedToPaid_throws40905() {
        when(stateService.cancel(1L, "PENDING_PAY", "CANCELLED", "OTHER")).thenReturn(false);
        Registration latest = new Registration();
        latest.setOrderNo("REG001");
        latest.setStatus("PAID");
        when(registrationMapper.selectByOrderNo("REG001")).thenReturn(reg, latest);

        assertThatThrownBy(() -> service.cancel("REG001", null))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));
    }

    @Test
    void cancel_redisOutcomesAndExceptionsDoNotFailRequest() {
        when(stateService.cancel(anyLong(), anyString(), anyString(), anyString())).thenReturn(true);
        when(scheduleMapper.increaseAvailable(100L)).thenReturn(1);
        ScheduleVO slot = new ScheduleVO();
        slot.setTotalSlots(10);
        when(scheduleService.detail(100L)).thenReturn(slot);

        when(stockRepository.release(100L, 1L, 10)).thenReturn(SlotStockRepository.ReleaseOutcome.CAPPED);
        CancelResponse capped = service.cancel("REG001", null);
        assertThat(capped.stockRestored()).isFalse();
        verify(waitlistNotifyService, never()).notifyStockRestored(anyLong());

        when(stockRepository.release(100L, 1L, 10)).thenReturn(SlotStockRepository.ReleaseOutcome.NOT_HELD);
        CancelResponse notHeld = service.cancel("REG001", null);
        assertThat(notHeld.stockRestored()).isFalse();

        when(stockRepository.release(100L, 1L, 10)).thenThrow(new RuntimeException("redis down"));
        CancelResponse failed = service.cancel("REG001", null);
        assertThat(failed.stockRestored()).isFalse();
    }

    @Test
    void cancel_notifyFailureSwallowed() {
        when(stateService.cancel(anyLong(), anyString(), anyString(), anyString())).thenReturn(true);
        when(scheduleMapper.increaseAvailable(100L)).thenReturn(1);
        ScheduleVO slot = new ScheduleVO();
        slot.setTotalSlots(10);
        when(scheduleService.detail(100L)).thenReturn(slot);
        when(stockRepository.release(anyLong(), anyLong(), anyInt())).thenReturn(SlotStockRepository.ReleaseOutcome.RELEASED);
        org.mockito.Mockito.doThrow(new RuntimeException("notify down"))
                .when(waitlistNotifyService).notifyStockRestored(100L);

        CancelResponse r = service.cancel("REG001", null);
        assertThat(r.stockRestored()).isTrue();
    }
}
