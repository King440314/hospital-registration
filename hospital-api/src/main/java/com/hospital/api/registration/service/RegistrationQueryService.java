package com.hospital.api.registration.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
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
import com.hospital.domain.reservation.ReservationStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 挂号单查询。单独成类而不是塞进 PaymentService：
 * 支付是写操作、详情是读操作，12/14 的"我的挂号单列表"也会挂在这里。
 */
@Service
public class RegistrationQueryService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationQueryService.class);
    private static final int MAX_PAGE_SIZE = 100;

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

        return toDetailResponse(reg);
    }

    /**
     * 我的挂号单列表（12/26 补齐，前端“我的预约”页面依赖）。
     * status 支持逗号分隔；分页口径与接口文档 4.4 GET /registrations 一致。
     */
    public PageResult<RegistrationDetailResponse> page(String status, long pageNum, long pageSize) {
        Long userId = UserContext.userId();
        if (userId == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "请先登录");
        }
        if (pageNum < 1) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "pageNum 必须大于 0");
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "pageSize 必须在 1~" + MAX_PAGE_SIZE + " 之间");
        }

        LambdaQueryWrapper<Registration> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Registration::getUserId, userId);
        if (StringUtils.hasText(status)) {
            List<String> statuses = Arrays.stream(status.split(","))
                    .map(String::trim)
                    .filter(StringUtils::hasText)
                    .toList();
            Set<String> valid = Arrays.stream(ReservationStatus.values())
                    .map(Enum::name)
                    .collect(Collectors.toSet());
            for (String s : statuses) {
                if (!valid.contains(s)) {
                    throw BizException.of(ErrorCode.PARAM_INVALID, "非法挂号单状态：" + s);
                }
            }
            if (!statuses.isEmpty()) {
                wrapper.in(Registration::getStatus, statuses);
            }
        }
        wrapper.orderByDesc(Registration::getCreateTime).orderByDesc(Registration::getId);

        IPage<Registration> result = registrationMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<RegistrationDetailResponse> list = result.getRecords().stream()
                .map(this::toDetailResponse)
                .toList();
        return PageResult.of(result.getCurrent(), result.getSize(), result.getTotal(), list);
    }

    private RegistrationDetailResponse toDetailResponse(Registration reg) {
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
