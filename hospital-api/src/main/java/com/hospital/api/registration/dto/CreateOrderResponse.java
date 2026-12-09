package com.hospital.api.registration.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 创建挂号单响应，字段与《接口文档》4.4 `POST /registrations` 一致。
 */
@Schema(description = "挂号单")
public record CreateOrderResponse(

        @Schema(description = "业务单号", example = "REG20261209000001")
        String orderNo,

        @Schema(description = "状态：PENDING_PAY", example = "PENDING_PAY")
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

        @Schema(description = "就诊序号，支付成功后分配，此时为 null")
        Integer queueNo,

        @Schema(description = "挂号费，单位分", example = "1000")
        Integer amount,

        @Schema(description = "支付截止时间", example = "2026-12-09 20:05:00")
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        LocalDateTime expireTime) {
}
