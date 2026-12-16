package com.hospital.api.registration.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 挂号单详情，字段与《接口文档》4.4 `GET /registrations/{orderNo}` 一致。
 */
@Schema(description = "挂号单详情")
public record RegistrationDetailResponse(

        @Schema(description = "业务单号", example = "REG20261212000001")
        String orderNo,

        @Schema(description = "状态：PENDING_PAY / PAID / CANCELLED / EXPIRED / REFUNDED / COMPLETED / SUSPENDED / NO_SHOW", example = "PAID")
        String status,

        @Schema(description = "号源 ID", example = "381")
        Long scheduleId,

        @Schema(description = "医生姓名", example = "韩梅")
        String doctorName,

        @Schema(description = "科室名称", example = "眼科")
        String departmentName,

        @Schema(description = "就诊日期", example = "2026-12-14")
        @JsonFormat(pattern = "yyyy-MM-dd")
        LocalDate workDate,

        @Schema(description = "时段：AM / PM", example = "AM")
        String period,

        @Schema(description = "号别", example = "NORMAL")
        String regType,

        @Schema(description = "就诊序号，支付成功后才有值", example = "1")
        Integer queueNo,

        @Schema(description = "挂号费，单位分", example = "1000")
        Integer amount,

        @Schema(description = "支付时间")
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        LocalDateTime payTime,

        @Schema(description = "支付截止时间", example = "2026-12-12 18:30:00")
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        LocalDateTime expireTime,

        @Schema(description = "下单时间")
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        LocalDateTime createTime) {
}
