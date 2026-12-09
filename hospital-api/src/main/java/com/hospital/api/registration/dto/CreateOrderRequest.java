package com.hospital.api.registration.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 创建挂号单请求，字段与《接口文档》4.4 `POST /registrations` 一致。
 * <p>
 * patientName / patientIdCard 是接口文档要求的字段，但**服务端以实名档案为准**：
 * 传了就必须与档案一致，否则 40001；不传则直接用档案里的值。
 */
@Schema(description = "创建挂号单请求")
public record CreateOrderRequest(

        @Schema(description = "号源 ID", example = "381", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "scheduleId 不能为空")
        @Positive(message = "scheduleId 必须大于 0")
        Long scheduleId,

        @Schema(description = "prepare 返回的抢号凭证，一次性", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "token 不能为空")
        String token,

        @Schema(description = "客户端生成的幂等键（UUID），24h 内去重",
                example = "b7e2f1a9-3c4d-4e5f-8a9b-0c1d2e3f4a5b", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "idempotentKey 不能为空")
        @Size(max = 64, message = "idempotentKey 长度不能超过 64")
        String idempotentKey,

        @Schema(description = "就诊人姓名，选填；传了必须与实名档案一致", example = "张三")
        String patientName,

        @Schema(description = "就诊人身份证，选填；传了必须与实名档案一致", example = "110101199001011234")
        String patientIdCard) {
}
