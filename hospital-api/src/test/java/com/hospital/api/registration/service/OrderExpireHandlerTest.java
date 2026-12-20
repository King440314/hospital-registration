package com.hospital.api.registration.service;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.mapper.DoctorScheduleMapper;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.api.registration.entity.Registration;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.api.waitlist.service.WaitlistNotifyService;
import com.hospital.common.stock.SlotStockRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderExpireHandlerTest {

    private RegistrationMapper registrationMapper;
    private DoctorScheduleMapper scheduleMapper;
    private RegistrationStateService stateService;
    private ScheduleService scheduleService;
    private SlotStockRepository stockRepository;
    private TransactionTemplate transactionTemplate;
    private WaitlistNotifyService waitlistNotifyService;
    private OrderExpireHandler handler;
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
        handler = new OrderExpireHandler(registrationMapper, scheduleMapper, stateService,
                scheduleService, stockRepository, transactionTemplate, waitlistNotifyService);

        reg = new Registration();
        reg.setId(1L);
        reg.setOrderNo("REG001");
        reg.setUserId(1L);
        reg.setScheduleId(100L);
        reg.setStatus("PENDING_PAY");
        reg.setExpireTime(LocalDateTime.now().minusMinutes(1));

        when(registrationMapper.selectByOrderNo("REG001")).thenReturn(reg);
        when(transactionTemplate.execute(any(TransactionCallback.class))).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(mock(TransactionStatus.class));
        });
    }

    @Test
    void ignoresBlankAndMissingAndAlreadyProcessedOrders() {
        handler.handle(null);
        handler.handle("  ");
        verifyNoInteractions(registrationMapper);
        verifyNoInteractions(transactionTemplate);

        when(registrationMapper.selectByOrderNo("REG001")).thenReturn(null);
        handler.handle("REG001");
        verifyNoInteractions(transactionTemplate);

        reg.setStatus("PAID");
        handler.handle("REG001");
        verifyNoInteractions(transactionTemplate);
    }

    @Test
    void skipsBeforeExpireTime() {
        reg.setExpireTime(LocalDateTime.now().plusMinutes(5));
        handler.handle("REG001");
        verifyNoInteractions(transactionTemplate);
        verifyNoInteractions(stockRepository);
    }

    @Test
    void concurrentAlreadyExpiredSkipsRelease() {
        when(stateService.transit(1L, "PENDING_PAY", "EXPIRED")).thenReturn(false);
        handler.handle("REG001");
        verify(scheduleMapper, never()).increaseAvailable(anyLong());
        verifyNoInteractions(stockRepository);
    }

    @Test
    void expiresIncrementsDbReleasesRedisAndNotifiesWaitlist() {
        when(stateService.transit(1L, "PENDING_PAY", "EXPIRED")).thenReturn(true);
        when(scheduleMapper.increaseAvailable(100L)).thenReturn(1);
        ScheduleVO slot = new ScheduleVO();
        slot.setTotalSlots(10);
        when(scheduleService.detail(100L)).thenReturn(slot);
        when(stockRepository.release(100L, 1L, 10)).thenReturn(SlotStockRepository.ReleaseOutcome.RELEASED);

        handler.handle("REG001");

        verify(scheduleMapper).increaseAvailable(100L);
        verify(stockRepository).release(100L, 1L, 10);
        verify(waitlistNotifyService).notifyStockRestored(100L);
    }

    @Test
    void dbCapBranchAndRedisFailureStillSafe() {
        when(stateService.transit(1L, "PENDING_PAY", "EXPIRED")).thenReturn(true);
        when(scheduleMapper.increaseAvailable(100L)).thenReturn(0);
        ScheduleVO slot = new ScheduleVO();
        slot.setTotalSlots(10);
        when(scheduleService.detail(100L)).thenReturn(slot);
        when(stockRepository.release(anyLong(), anyLong(), anyInt())).thenReturn(SlotStockRepository.ReleaseOutcome.CAPPED);
        handler.handle("REG001");
        verify(stockRepository).release(100L, 1L, 10);
        verify(waitlistNotifyService, never()).notifyStockRestored(anyLong());

        when(stockRepository.release(anyLong(), anyLong(), anyInt()))
                .thenThrow(new RuntimeException("redis down"));
        handler.handle("REG001");
        verify(waitlistNotifyService, never()).notifyStockRestored(anyLong());
    }

    @Test
    void notifierFailureIsSwallowed() {
        when(stateService.transit(1L, "PENDING_PAY", "EXPIRED")).thenReturn(true);
        when(scheduleMapper.increaseAvailable(100L)).thenReturn(1);
        ScheduleVO slot = new ScheduleVO();
        slot.setTotalSlots(10);
        when(scheduleService.detail(100L)).thenReturn(slot);
        when(stockRepository.release(anyLong(), anyLong(), anyInt())).thenReturn(SlotStockRepository.ReleaseOutcome.RELEASED);
        org.mockito.Mockito.doThrow(new RuntimeException("notify error"))
                .when(waitlistNotifyService).notifyStockRestored(100L);
        handler.handle("REG001");
        verify(waitlistNotifyService).notifyStockRestored(100L);
    }
}
