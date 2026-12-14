package com.hospital.api.registration.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 取消 / 退号结果，字段与《接口文档》4.4 `POST /registrations/{orderNo}/cancel` 一致。
 * <p>
 * 幂等语义：重复取消返回当前状态，{@code stockRestored=false}，本次不再回补库存；
 * {@code refundAmount} 对 CANCELLED 为 0，对 REFUNDED 为下单时快照的号费。
 */
@Schema(description = "取消/退号结果")
public record CancelResponse(

        @Schema(description = "业务单号", example = "REG20261208000123")
        String orderNo,

        @Schema(description = "状态：CANCELLED（未支付取消）/ REFUNDED（已支付退号）", example = "REFUNDED")
        String status,

        @Schema(description = "退款金额，单位分；未支付取消为 0", example = "5000")
        Integer refundAmount,

        @Schema(description = "本次是否真正回补了库存；幂等重放为 false", example = "true")
        boolean stockRestored) {
}
