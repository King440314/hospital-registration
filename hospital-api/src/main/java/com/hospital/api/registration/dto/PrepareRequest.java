package com.hospital.api.registration.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 抢号前置校验请求。只在 prepare 阶段用，不携带任何就诊人信息
 * （就诊人来自实名档案，12/09 落库时带出）。
 */
@Schema(description = "抢号前置校验请求")
public record PrepareRequest(

        @Schema(description = "号源 ID", example = "621", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "scheduleId 不能为空")
        @Positive(message = "scheduleId 必须大于 0")
        Long scheduleId) {
}
