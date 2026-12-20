package com.hospital.api.registration.service;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.api.registration.dto.PrepareResponse;
import com.hospital.api.registration.mapper.BlacklistMapper;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.api.user.entity.SysUser;
import com.hospital.api.user.mapper.SysUserMapper;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.stock.SlotStockRepository;
import com.hospital.common.web.UserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PrepareServiceTest {

    private SysUserMapper userMapper;
    private BlacklistMapper blacklistMapper;
    private RegistrationMapper registrationMapper;
    private ScheduleService scheduleService;
    private SlotStockRepository stockRepository;
    private StringRedisTemplate redis;
    private ValueOperations<String, String> valueOps;
    private RegistrationLimitService limitService;
    private PrepareService service;
    private SysUser user;
    private ScheduleVO slot;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        userMapper = mock(SysUserMapper.class);
        blacklistMapper = mock(BlacklistMapper.class);
        registrationMapper = mock(RegistrationMapper.class);
        scheduleService = mock(ScheduleService.class);
        stockRepository = mock(SlotStockRepository.class);
        redis = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        limitService = mock(RegistrationLimitService.class);
        service = new PrepareService(userMapper, blacklistMapper, registrationMapper,
                scheduleService, stockRepository, redis, limitService);

        user = new SysUser();
        user.setId(1L);
        user.setRealNameVerified(1);
        slot = new ScheduleVO();
        slot.setScheduleId(100L);
        slot.setStatus("OPEN");
        slot.setWorkDate(LocalDate.of(2026, 12, 25));
        slot.setOpenTime(LocalDateTime.now().minusHours(1));
        slot.setPrice(1000);
        slot.setRegType("NORMAL");
        slot.setDoctorName("张医生");
        slot.setDepartmentName("内科");
        slot.setPeriod("AM");

        UserContext.set(1L, "PATIENT");
        when(userMapper.selectById(1L)).thenReturn(user);
        when(blacklistMapper.countActive(eq(1L), any(LocalDateTime.class))).thenReturn(0);
        when(scheduleService.detail(100L)).thenReturn(slot);
        when(registrationMapper.countActiveBySchedule(1L, 100L)).thenReturn(0);
        when(stockRepository.remaining(100L)).thenReturn(5);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1:100"), eq(Duration.ofSeconds(300)))).thenReturn(true);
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
    void prepare_notLoggedIn_40100() {
        UserContext.clear();
        assertThatThrownBy(() -> service.prepare(100L))
                .satisfies(e -> assertCode(e, ErrorCode.UNAUTHORIZED.code()));
    }

    @Test
    void prepare_missingUser_40100() {
        when(userMapper.selectById(1L)).thenReturn(null);
        assertThatThrownBy(() -> service.prepare(100L))
                .satisfies(e -> assertCode(e, ErrorCode.UNAUTHORIZED.code()));
    }

    @Test
    void prepare_notRealNameVerified_40300() {
        user.setRealNameVerified(0);
        assertThatThrownBy(() -> service.prepare(100L))
                .satisfies(e -> assertCode(e, ErrorCode.FORBIDDEN.code()));
    }

    @Test
    void prepare_blacklisted_40904() {
        when(blacklistMapper.countActive(eq(1L), any(LocalDateTime.class))).thenReturn(1);
        assertThatThrownBy(() -> service.prepare(100L))
                .satisfies(e -> assertCode(e, ErrorCode.BLACKLISTED.code()));
    }

    @Test
    void prepare_missingWorkDate_40905() {
        slot.setWorkDate(null);
        assertThatThrownBy(() -> service.prepare(100L))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));
    }

    @Test
    void prepare_limitExceededPropagates() {
        org.mockito.Mockito.doThrow(BizException.of(ErrorCode.LIMIT_EXCEEDED, "limit"))
                .when(limitService).checkLimits(1L, slot);
        assertThatThrownBy(() -> service.prepare(100L))
                .satisfies(e -> assertCode(e, ErrorCode.LIMIT_EXCEEDED.code()));
    }

    @Test
    void prepare_duplicateRegistration_40902() {
        when(registrationMapper.countActiveBySchedule(1L, 100L)).thenReturn(1);
        assertThatThrownBy(() -> service.prepare(100L))
                .satisfies(e -> assertCode(e, ErrorCode.DUPLICATE_REGISTRATION.code()));
    }

    @Test
    void prepare_scheduleNotOpen_40905() {
        slot.setStatus("DRAFT");
        assertThatThrownBy(() -> service.prepare(100L))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));
    }

    @Test
    void prepare_beforeOpenTime_40905() {
        slot.setOpenTime(LocalDateTime.now().plusHours(1));
        assertThatThrownBy(() -> service.prepare(100L))
                .satisfies(e -> assertCode(e, ErrorCode.ILLEGAL_STATE.code()));
    }

    @Test
    void prepare_notPreheated_40901() {
        when(stockRepository.remaining(100L)).thenReturn(null);
        assertThatThrownBy(() -> service.prepare(100L))
                .satisfies(e -> assertCode(e, ErrorCode.NO_STOCK.code()));
    }

    @Test
    void prepare_soldOut_40901() {
        when(stockRepository.remaining(100L)).thenReturn(0);
        assertThatThrownBy(() -> service.prepare(100L))
                .satisfies(e -> assertCode(e, ErrorCode.NO_STOCK.code()));
    }

    @Test
    void prepare_tokenWriteFailure_50000() {
        when(valueOps.setIfAbsent(anyString(), eq("1:100"), eq(Duration.ofSeconds(300)))).thenReturn(false);
        assertThatThrownBy(() -> service.prepare(100L))
                .satisfies(e -> assertCode(e, ErrorCode.SYSTEM_ERROR.code()));
    }

    @Test
    void prepare_success_returnsResponseAndStoresToken() {
        PrepareResponse response = service.prepare(100L);

        assertThat(response.token()).hasSize(32);
        assertThat(response.scheduleId()).isEqualTo(100L);
        assertThat(response.price()).isEqualTo(1000);
        assertThat(response.regType()).isEqualTo("NORMAL");
        assertThat(response.doctorName()).isEqualTo("张医生");
        assertThat(response.departmentName()).isEqualTo("内科");
        assertThat(response.workDate()).isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(response.period()).isEqualTo("AM");
        verify(valueOps).setIfAbsent(anyString(), eq("1:100"), eq(Duration.ofSeconds(300)));
        verify(limitService).checkLimits(1L, slot);
        verify(registrationMapper, never()).insert(any(com.hospital.api.registration.entity.Registration.class));
    }
}
