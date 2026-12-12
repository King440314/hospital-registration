package com.hospital.api.registration.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 支付结果，字段与《接口文档》4.4 `POST /registrations/{orderNo}/pay` 一致。
 * <p>
 * 幂等语义：重复支付返回的是**同一个 queueNo 与 payTime**，不会重新分配就诊序号。
 */
@Schema(description = "支付结果")
public record PayResponse(

        @Schema(description = "业务单号", example = "REG20261212000001")
        String orderNo,

        @Schema(description = "状态：PAID", example = "PAID")
        String status,

        @Schema(description = "就诊序号", example = "1")
        Integer queueNo,

        @Schema(description = "支付时间", example = "2026-12-12 18:05:12")
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        LocalDateTime payTime) {
}
