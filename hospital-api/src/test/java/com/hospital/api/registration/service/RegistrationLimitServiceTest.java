package com.hospital.api.registration.service;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.registration.dto.RegistrationLimitCounts;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.api.user.mapper.SysUserMapper;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RegistrationLimitServiceTest {

    private RegistrationMapper registrationMapper;
    private SysUserMapper userMapper;
    private RegistrationLimitService service;
    private ScheduleVO slot;

    @BeforeEach
    void setUp() {
        registrationMapper = mock(RegistrationMapper.class);
        userMapper = mock(SysUserMapper.class);
        service = new RegistrationLimitService(registrationMapper, userMapper, 3, 1, 1);
        slot = new ScheduleVO();
        slot.setDoctorId(10L);
        slot.setDepartmentId(20L);
        slot.setWorkDate(LocalDate.of(2026, 12, 25));
    }

    private static RegistrationLimitCounts counts(int doctor, int department, int day) {
        RegistrationLimitCounts c = new RegistrationLimitCounts();
        c.setDoctorCount(doctor);
        c.setDepartmentCount(department);
        c.setDayCount(day);
        return c;
    }

    private void stubCounts(int doctor, int department, int day) {
        when(registrationMapper.countActiveByDateAndScope(1L, 10L, 20L, slot.getWorkDate()))
                .thenReturn(counts(doctor, department, day));
    }

    private static void assertLimit(Throwable e) {
        assertThat(e).isInstanceOf(BizException.class);
        assertThat(((BizException) e).getCode()).isEqualTo(ErrorCode.LIMIT_EXCEEDED.code());
    }

    @Test
    void passesWhenAllCountsBelowLimits() {
        stubCounts(0, 0, 2);

        service.checkLimits(1L, slot);

        verify(registrationMapper).countActiveByDateAndScope(1L, 10L, 20L, slot.getWorkDate());
    }

    @Test
    void rejectsWhenDoctorLimitReached() {
        stubCounts(1, 0, 0);
        assertThatThrownBy(() -> service.checkLimits(1L, slot)).satisfies(RegistrationLimitServiceTest::assertLimit);
    }

    @Test
    void rejectsWhenDepartmentLimitReached() {
        stubCounts(0, 1, 0);
        assertThatThrownBy(() -> service.checkLimits(1L, slot)).satisfies(RegistrationLimitServiceTest::assertLimit);
    }

    @Test
    void rejectsWhenDailyLimitReached() {
        stubCounts(0, 0, 3);
        assertThatThrownBy(() -> service.checkLimits(1L, slot)).satisfies(RegistrationLimitServiceTest::assertLimit);
    }

    @Test
    void lockAndCheckLocksUserFirst() {
        stubCounts(0, 0, 0);

        service.lockAndCheckLimits(1L, slot);

        InOrder order = inOrder(userMapper, registrationMapper);
        order.verify(userMapper).lockById(1L);
        order.verify(registrationMapper).countActiveByDateAndScope(1L, 10L, 20L, slot.getWorkDate());
    }
}
