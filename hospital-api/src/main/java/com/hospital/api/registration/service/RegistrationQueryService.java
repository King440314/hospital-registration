package com.hospital.api.registration.service;

import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.service.ScheduleService;
import com.hospital.api.registration.dto.RegistrationDetailResponse;
import com.hospital.api.registration.entity.Registration;
import com.hospital.api.registration.mapper.RegistrationMapper;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.web.UserContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 挂号单查询。单独成类而不是塞进 PaymentService：
 * 支付是写操作、详情是读操作，12/14 的"我的挂号单列表"也会挂在这里。
 */
@Service
public class RegistrationQueryService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationQueryService.class);

    private final RegistrationMapper registrationMapper;
    private final ScheduleService scheduleService;

    public RegistrationQueryService(RegistrationMapper registrationMapper, ScheduleService scheduleService) {
        this.registrationMapper = registrationMapper;
        this.scheduleService = scheduleService;
    }

    /** 按单号查详情；只能查自己的单，查不到一律 40400（避免单号被探测）。 */
    public RegistrationDetailResponse detail(String orderNo) {
        Long userId = UserContext.userId();
        if (userId == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "请先登录");
        }
        Registration reg = registrationMapper.selectByOrderNo(orderNo);
        if (reg == null || !userId.equals(reg.getUserId())) {
            throw BizException.of(ErrorCode.NOT_FOUND, "挂号单不存在");
        }

        String doctorName = null;
        String departmentName = null;
        try {
            ScheduleVO slot = scheduleService.detail(reg.getScheduleId());
            doctorName = slot.getDoctorName();
            departmentName = slot.getDepartmentName();
        } catch (RuntimeException ex) {
            // 号源被停诊删掉时降级：详情仍要能看，只是少了名字
            log.warn("详情补全号源信息失败 scheduleId={}", reg.getScheduleId());
        }

        return new RegistrationDetailResponse(
                reg.getOrderNo(), reg.getStatus(), reg.getScheduleId(),
                doctorName, departmentName, reg.getWorkDate(), reg.getPeriod(), reg.getRegType(),
                reg.getQueueNo(), reg.getAmount(), reg.getPayTime(), reg.getExpireTime(),
                reg.getCreateTime());
    }
}
