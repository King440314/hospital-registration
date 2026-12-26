package com.hospital.api.registration.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.api.registration.dto.RegistrationDetailResponse;
import com.hospital.api.registration.entity.Registration;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.common.api.PageResult;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.web.UserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RegistrationQueryServiceTest {

    private RegistrationMapper registrationMapper;
    private ScheduleService scheduleService;
    private RegistrationQueryService service;

    @BeforeEach
    void setUp() {
        registrationMapper = mock(RegistrationMapper.class);
        scheduleService = mock(ScheduleService.class);
        service = new RegistrationQueryService(registrationMapper, scheduleService);
        UserContext.set(1L, "PATIENT");
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private static Registration registration(String orderNo, String status) {
        Registration r = new Registration();
        r.setId(10L);
        r.setOrderNo(orderNo);
        r.setUserId(1L);
        r.setScheduleId(100L);
        r.setDoctorId(10L);
        r.setDepartmentId(20L);
        r.setPatientName("张三");
        r.setPatientIdCard("110101199001011234");
        r.setWorkDate(LocalDate.of(2026, 12, 25));
        r.setPeriod("AM");
        r.setRegType("NORMAL");
        r.setAmount(1000);
        r.setStatus(status);
        r.setActiveFlag(1);
        r.setExpireTime(LocalDateTime.now().plusMinutes(30));
        r.setCreateTime(LocalDateTime.now());
        return r;
    }

    private static void assertCode(Throwable e, int code) {
        assertThat(e).isInstanceOf(BizException.class);
        assertThat(((BizException) e).getCode()).isEqualTo(code);
    }

    @Test
    void page_requiresLogin() {
        UserContext.clear();
        assertThatThrownBy(() -> service.page(null, 1, 10))
                .satisfies(e -> assertCode(e, ErrorCode.UNAUTHORIZED.code()));
    }

    @Test
    void page_rejectsInvalidStatusAndPageSize() {
        assertThatThrownBy(() -> service.page("UNKNOWN", 1, 10))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));
        assertThatThrownBy(() -> service.page(null, 0, 10))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));
        assertThatThrownBy(() -> service.page(null, 1, 101))
                .satisfies(e -> assertCode(e, ErrorCode.PARAM_INVALID.code()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void page_returnsCurrentUsersRecordsWithNames() {
        Registration reg = registration("REG001", "PAID");
        ScheduleVO slot = new ScheduleVO();
        slot.setDoctorName("张医生");
        slot.setDepartmentName("内科");
        when(scheduleService.detail(100L)).thenReturn(slot);
        when(registrationMapper.selectPage(any(Page.class), any())).thenAnswer(inv -> {
            Page<Registration> page = inv.getArgument(0);
            page.setRecords(List.of(reg));
            page.setTotal(1L);
            return page;
        });

        PageResult<RegistrationDetailResponse> result = service.page("PAID,PENDING_PAY", 1, 10);

        assertThat(result.total()).isEqualTo(1L);
        assertThat(result.pages()).isEqualTo(1L);
        assertThat(result.list()).hasSize(1);
        RegistrationDetailResponse item = result.list().get(0);
        assertThat(item.orderNo()).isEqualTo("REG001");
        assertThat(item.status()).isEqualTo("PAID");
        assertThat(item.doctorName()).isEqualTo("张医生");
        assertThat(item.departmentName()).isEqualTo("内科");
        assertThat(item.amount()).isEqualTo(1000);
    }
}
