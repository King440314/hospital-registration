package com.hospital.api.registration.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 取消 / 退号请求，字段与《接口文档》4.4 `POST /registrations/{orderNo}/cancel` 一致。
 * <p>
 * reason 选填：SCHEDULE_CONFLICT / CONDITION_CHANGED / OTHER；不传或为空按 OTHER 处理，
 * 传了非法值返回 40001。
 */
@Schema(description = "取消/退号请求")
public record CancelRequest(

        @Schema(description = "取消原因：SCHEDULE_CONFLICT / CONDITION_CHANGED / OTHER",
                example = "SCHEDULE_CONFLICT")
        String reason) {
}
