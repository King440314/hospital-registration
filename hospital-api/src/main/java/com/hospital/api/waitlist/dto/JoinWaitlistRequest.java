package com.hospital.api.waitlist.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 加入候补请求，字段与《接口文档》4.5 `POST /waitlist` 一致。
 */
@Schema(description = "加入候补请求")
public record JoinWaitlistRequest(

        @Schema(description = "号源 ID", example = "1001", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "scheduleId 不能为空")
        @Positive(message = "scheduleId 必须大于 0")
        Long scheduleId) {
}
