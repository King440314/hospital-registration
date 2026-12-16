package com.hospital.admin.registration.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 管理端标记爽约请求，reason 可选（最长 64 字符）。
 */
@Schema(description = "标记爽约请求")
public record NoShowRequest(

        @Schema(description = "爽约原因，可选，最长 64 字符", example = "未按时就诊")
        String reason) {
}
