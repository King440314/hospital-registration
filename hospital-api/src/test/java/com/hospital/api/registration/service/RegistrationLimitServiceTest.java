package com.hospital.api.registration.service;

import com.hospital.api.catalog.dto.ScheduleVO;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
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

    private static void assertLimit(Throwable e) {
        assertThat(e).isInstanceOf(BizException.class);
        assertThat(((BizException) e).getCode()).isEqualTo(ErrorCode.LIMIT_EXCEEDED.code());
    }

    @Test
    void passesWhenAllCountsBelowLimits() {
        when(registrationMapper.countActiveByDoctor(1L, 10L, slot.getWorkDate())).thenReturn(0);
        when(registrationMapper.countActiveByDepartment(1L, 20L, slot.getWorkDate())).thenReturn(0);
        when(registrationMapper.countActiveByDate(1L, slot.getWorkDate())).thenReturn(2);

        service.checkLimits(1L, slot);

        verify(registrationMapper).countActiveByDoctor(1L, 10L, slot.getWorkDate());
        verify(registrationMapper).countActiveByDepartment(1L, 20L, slot.getWorkDate());
        verify(registrationMapper).countActiveByDate(1L, slot.getWorkDate());
    }

    @Test
    void rejectsWhenDoctorLimitReached() {
        when(registrationMapper.countActiveByDoctor(1L, 10L, slot.getWorkDate())).thenReturn(1);
        assertThatThrownBy(() -> service.checkLimits(1L, slot)).satisfies(RegistrationLimitServiceTest::assertLimit);
    }

    @Test
    void rejectsWhenDepartmentLimitReached() {
        when(registrationMapper.countActiveByDoctor(1L, 10L, slot.getWorkDate())).thenReturn(0);
        when(registrationMapper.countActiveByDepartment(1L, 20L, slot.getWorkDate())).thenReturn(1);
        assertThatThrownBy(() -> service.checkLimits(1L, slot)).satisfies(RegistrationLimitServiceTest::assertLimit);
    }

    @Test
    void rejectsWhenDailyLimitReached() {
        when(registrationMapper.countActiveByDoctor(1L, 10L, slot.getWorkDate())).thenReturn(0);
        when(registrationMapper.countActiveByDepartment(1L, 20L, slot.getWorkDate())).thenReturn(0);
        when(registrationMapper.countActiveByDate(1L, slot.getWorkDate())).thenReturn(3);
        assertThatThrownBy(() -> service.checkLimits(1L, slot)).satisfies(RegistrationLimitServiceTest::assertLimit);
    }

    @Test
    void lockAndCheckLocksUserFirst() {
        when(registrationMapper.countActiveByDoctor(anyLong(), anyLong(), any(LocalDate.class))).thenReturn(0);
        when(registrationMapper.countActiveByDepartment(anyLong(), anyLong(), any(LocalDate.class))).thenReturn(0);
        when(registrationMapper.countActiveByDate(anyLong(), any(LocalDate.class))).thenReturn(0);

        service.lockAndCheckLimits(1L, slot);

        InOrder order = inOrder(userMapper, registrationMapper);
        order.verify(userMapper).lockById(1L);
        order.verify(registrationMapper).countActiveByDoctor(1L, 10L, slot.getWorkDate());
    }
}
