package com.hospital.api.registration.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 模拟支付请求。本期只认 MOCK / 空；接真实网关时扩展枚举即可。
 */
@Schema(description = "支付请求")
public record PayRequest(

        @Schema(description = "支付渠道，本期仅 MOCK", example = "MOCK")
        String payChannel) {
}
