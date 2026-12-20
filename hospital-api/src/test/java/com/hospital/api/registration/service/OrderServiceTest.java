package com.hospital.api.registration.service;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.api.registration.dto.CreateOrderRequest;
import com.hospital.api.registration.dto.CreateOrderResponse;
import com.hospital.api.registration.entity.Registration;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.api.registration.mq.OrderDelaySender;
import com.hospital.api.user.entity.PatientProfile;
import com.hospital.api.user.mapper.PatientProfileMapper;
import com.hospital.api.waitlist.service.WaitlistService;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.stock.SlotStockRepository;
import com.hospital.common.web.UserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderServiceTest {

    private RegistrationMapper registrationMapper;
    private PatientProfileMapper profileMapper;
    private ScheduleService scheduleService;
    private SlotStockRepository stockRepository;
    private StringRedisTemplate redis;
    private ValueOperations<String, String> valueOps;
    private TransactionTemplate transactionTemplate;
    private OrderDelaySender delaySender;
    private WaitlistService waitlistService;
    private RegistrationLimitService limitService;
    private OrderService service;

    private PatientProfile profile;
    private ScheduleVO slot;
    private CreateOrderRequest request;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        registrationMapper = mock(RegistrationMapper.class);
        profileMapper = mock(PatientProfileMapper.class);
        scheduleService = mock(ScheduleService.class);
        stockRepository = mock(SlotStockRepository.class);
        redis = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        transactionTemplate = mock(TransactionTemplate.class);
        delaySender = mock(OrderDelaySender.class);
        waitlistService = mock(WaitlistService.class);
        limitService = mock(RegistrationLimitService.class);
        service = new OrderService(registrationMapper, profileMapper, scheduleService, stockRepository,
                redis, transactionTemplate, delaySender, waitlistService, limitService, 30);

        profile = new PatientProfile();
        profile.setUserId(1L);
        profile.setRealName("张三");
        profile.setIdCard("110101199001011234");

        slot = new ScheduleVO();
        slot.setScheduleId(100L);
        slot.setDoctorId(10L);
        slot.setDepartmentId(20L);
        slot.setDoctorName("张医生");
        slot.setDepartmentName("内科");
        slot.setWorkDate(LocalDate.now().plusDays(1));
        slot.setPeriod("AM");
        slot.setRegType("NORMAL");
        slot.setPrice(1000);
        slot.setTotalSlots(10);
        slot.setStatus("OPEN");

        request = new CreateOrderRequest(100L, "ticket-token", "idem-key", null, null);

        UserContext.set(1L, "PATIENT");
        when(redis.opsForValue()).thenReturn(valueOps);
        when(profileMapper.selectByUserId(1L)).thenReturn(profile);
        when(valueOps.getAndDelete("ticket:ticket-token")).thenReturn("1:100");
        when(scheduleService.detail(100L)).thenReturn(slot);
        when(stockRepository.hold(eq(100L), eq(1L), any(Instant.class)))
                .thenReturn(SlotStockRepository.HoldOutcome.OK);
        when(valueOps.increment(anyString())).thenReturn(1L);
        when(redis.expire(anyString(), any(Duration.class))).thenReturn(true);
        when(transactionTemplate.execute(any(TransactionCallback.class))).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(mock(TransactionStatus.class));
        });
        when(registrationMapper.decreaseAvailable(100L)).thenReturn(1);
        when(registrationMapper.insert(any(Registration.class))).thenAnswer(inv -> {
            Registration r = inv.getArgument(0);
            r.setId(1L);
            return 1;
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

    private Registration existing(long userId, long scheduleId, String status) {
        Registration r = new Registration();
        r.setId(9L);
        r.setOrderNo("REGOLD");
        r.setUserId(userId);
        r.setScheduleId(scheduleId);
        r.setStatus(status);
        r.setQueueNo(3);
        r.setAmount(1000);
        r.setWorkDate(LocalDate.now().plusDays(1));
        r.setPeriod("AM");
        r.setRegType("NORMAL");
        r.setExpireTime(LocalDateTime.now().plusMinutes(10));
        return r;
    }

    @Test
    void create_notLoggedIn_40100() {
        UserContext.clear();
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.UNAUTHORIZED.code()));
        verifyNoInteractions(stockRepository);
    }

    @Test
    void create_idempotentCacheHit_returnsOriginalWithoutBusinessSideEffects() {
        Registration old = existing(1L, 100L, "PAID");
        when(valueOps.get("idem:idem-key")).thenReturn("REGOLD");
        when(registrationMapper.selectByOrderNo("REGOLD")).thenReturn(old);

        CreateOrderResponse r = service.create(request);

        assertThat(r.orderNo()).isEqualTo("REGOLD");
        assertThat(r.status()).isEqualTo("PAID");
        assertThat(r.queueNo()).isEqualTo(3);
        verify(stockRepository, never()).hold(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyLong(), any(Instant.class));
        verifyNoInteractions(profileMapper, limitService, delaySender);
    }

    @Test
    void create_idempotentScopeMismatch_userOrSchedule_throws40001() {
        when(valueOps.get("idem:idem-key")).thenReturn("REGOLD");
        when(registrationMapper.selectByOrderNo("REGOLD")).thenReturn(existing(2L, 100L, "PAID"));
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));

        when(registrationMapper.selectByOrderNo("REGOLD")).thenReturn(existing(1L, 999L, "PAID"));
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));
    }

    @Test
    void create_dirtyIdemCacheIsDeletedThenDbFallbackUsed() {
        Registration old = existing(1L, 100L, "PENDING_PAY");
        when(valueOps.get("idem:idem-key")).thenReturn("REGOLD");
        when(registrationMapper.selectByOrderNo("REGOLD")).thenReturn(null);
        when(registrationMapper.selectByIdempotentKey("idem-key")).thenReturn(old);

        CreateOrderResponse r = service.create(request);

        assertThat(r.orderNo()).isEqualTo("REGOLD");
        verify(redis).delete("idem:idem-key");
        verify(stockRepository, never()).hold(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyLong(), any(Instant.class));
    }

    @Test
    void create_replayWithoutCacheHit_returnsByDbIdempotentKey() {
        Registration old = existing(1L, 100L, "PENDING_PAY");
        when(registrationMapper.selectByIdempotentKey("idem-key")).thenReturn(old);
        CreateOrderResponse r = service.create(request);
        assertThat(r.orderNo()).isEqualTo("REGOLD");
        verifyNoInteractions(profileMapper);
    }

    @Test
    void create_missingProfile_40300_andPatientMismatch_40001() {
        when(profileMapper.selectByUserId(1L)).thenReturn(null);
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.FORBIDDEN.code()));

        when(profileMapper.selectByUserId(1L)).thenReturn(profile);
        CreateOrderRequest badName = new CreateOrderRequest(100L, "ticket-token", "idem-key", "李四", null);
        assertThatThrownBy(() -> service.create(badName))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));

        CreateOrderRequest badCard = new CreateOrderRequest(100L, "ticket-token", "idem-key", null, "000");
        assertThatThrownBy(() -> service.create(badCard))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));
        verifyNoInteractions(stockRepository);
    }

    @Test
    void create_ticketMissingOrMismatch_40906() {
        when(valueOps.getAndDelete("ticket:ticket-token")).thenReturn(null);
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.TICKET_INVALID.code()));

        when(valueOps.getAndDelete("ticket:ticket-token")).thenReturn("2:100");
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.TICKET_INVALID.code()));
        verifyNoInteractions(stockRepository);
    }

    @Test
    void create_scheduleNotOpen_40905() {
        slot.setStatus("DRAFT");
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));
        verifyNoInteractions(stockRepository);
    }

    @Test
    void create_holdSoldOutDuplicateNotPreheated() {
        when(stockRepository.hold(eq(100L), eq(1L), any(Instant.class)))
                .thenReturn(SlotStockRepository.HoldOutcome.SOLD_OUT);
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.NO_STOCK.code()));

        when(stockRepository.hold(eq(100L), eq(1L), any(Instant.class)))
                .thenReturn(SlotStockRepository.HoldOutcome.DUPLICATE);
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.DUPLICATE_REGISTRATION.code()));

        when(stockRepository.hold(eq(100L), eq(1L), any(Instant.class)))
                .thenReturn(SlotStockRepository.HoldOutcome.NOT_PREHEATED);
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.NO_STOCK.code()));
        verifyNoInteractions(transactionTemplate);
    }

    @Test
    void create_holdFailedButIdempotentReplayFound_returnsOriginal() {
        Registration old = existing(1L, 100L, "PENDING_PAY");
        when(stockRepository.hold(eq(100L), eq(1L), any(Instant.class)))
                .thenReturn(SlotStockRepository.HoldOutcome.SOLD_OUT);
        when(registrationMapper.selectByIdempotentKey("idem-key")).thenReturn(null, old);

        CreateOrderResponse r = service.create(request);
        assertThat(r.orderNo()).isEqualTo("REGOLD");
        verifyNoInteractions(transactionTemplate);
    }

    @Test
    void create_success_insertsOrderCachesIdemNotifiesWaitlistAndSendsDelay() {
        CreateOrderResponse r = service.create(request);

        assertThat(r.orderNo()).matches("REG\\d{8}000001");
        assertThat(r.status()).isEqualTo("PENDING_PAY");
        assertThat(r.scheduleId()).isEqualTo(100L);
        assertThat(r.doctorName()).isEqualTo("张医生");
        assertThat(r.departmentName()).isEqualTo("内科");
        assertThat(r.amount()).isEqualTo(1000);

        ArgumentCaptor<Registration> captor = ArgumentCaptor.forClass(Registration.class);
        verify(registrationMapper).insert(captor.capture());
        Registration inserted = captor.getValue();
        assertThat(inserted.getUserId()).isEqualTo(1L);
        assertThat(inserted.getScheduleId()).isEqualTo(100L);
        assertThat(inserted.getStatus()).isEqualTo("PENDING_PAY");
        assertThat(inserted.getActiveFlag()).isEqualTo(1);
        assertThat(inserted.getIdempotentKey()).isEqualTo("idem-key");
        assertThat(inserted.getPatientName()).isEqualTo("张三");
        assertThat(inserted.getAmount()).isEqualTo(1000);
        assertThat(inserted.getExpireTime()).isAfter(LocalDateTime.now().plusMinutes(29))
                .isBefore(LocalDateTime.now().plusMinutes(31));

        verify(limitService).lockAndCheckLimits(1L, slot);
        verify(registrationMapper).decreaseAvailable(100L);
        verify(valueOps).set("idem:idem-key", r.orderNo(), Duration.ofHours(24));
        verify(waitlistService).onOrderFulfilled(1L, 100L);
        verify(delaySender).sendExpireCheck(eq(r.orderNo()), any(LocalDateTime.class), eq(1800L));
    }

    @Test
    void create_transactionDbStockZero_releasesRedisAndThrows40901() {
        when(registrationMapper.decreaseAvailable(100L)).thenReturn(0);
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.NO_STOCK.code()));
        verify(stockRepository).release(100L, 1L, 10);
        verify(registrationMapper, never()).insert(any(Registration.class));
        verify(waitlistService, never()).onOrderFulfilled(any(Long.class), any(Long.class));
    }

    @Test
    void create_transactionLimitRecheckFails_releasesRedisAndPreservesCode() {
        doThrow(BizException.of(ErrorCode.LIMIT_EXCEEDED, "限购"))
                .when(limitService).lockAndCheckLimits(any(Long.class), any(ScheduleVO.class));
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.LIMIT_EXCEEDED.code()));
        verify(stockRepository).release(100L, 1L, 10);
        verify(registrationMapper, never()).decreaseAvailable(100L);
    }

    @Test
    void create_duplicateKey_withExistingOrder_returnsOriginal() {
        Registration old = existing(1L, 100L, "PENDING_PAY");
        when(transactionTemplate.execute(any(TransactionCallback.class)))
                .thenThrow(new DuplicateKeyException("dup"));
        when(registrationMapper.selectByIdempotentKey("idem-key")).thenReturn(null, old);

        CreateOrderResponse r = service.create(request);
        assertThat(r.orderNo()).isEqualTo("REGOLD");
        verify(stockRepository).release(100L, 1L, 10);
        verify(valueOps).set("idem:idem-key", "REGOLD", Duration.ofHours(24));
    }

    @Test
    void create_duplicateKey_withoutExistingOrder_throws40902() {
        when(transactionTemplate.execute(any(TransactionCallback.class)))
                .thenThrow(new DuplicateKeyException("dup"));
        when(registrationMapper.selectByIdempotentKey("idem-key")).thenReturn(null);
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.DUPLICATE_REGISTRATION.code()));
        verify(stockRepository).release(100L, 1L, 10);
    }

    @Test
    void create_nullTransactionResult_throws50000AndDelayFailureSwallowed() {
        when(transactionTemplate.execute(any(TransactionCallback.class))).thenReturn(null);
        assertThatThrownBy(() -> service.create(request))
                .satisfies(e -> assertCode(e, ErrorCode.SYSTEM_ERROR.code()));

        when(transactionTemplate.execute(any(TransactionCallback.class))).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(mock(TransactionStatus.class));
        });
        doThrow(new RuntimeException("mq down")).when(delaySender)
                .sendExpireCheck(anyString(), any(LocalDateTime.class), org.mockito.ArgumentMatchers.anyLong());
        doThrow(new RuntimeException("cache down")).when(valueOps)
                .set(anyString(), anyString(), any(Duration.class));
        CreateOrderResponse r = service.create(request);
        assertThat(r.status()).isEqualTo("PENDING_PAY");
    }
}
