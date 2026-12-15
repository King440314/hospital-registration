package com.hospital.api.waitlist.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 加入候补结果，字段与《接口文档》4.5 `POST /waitlist` 一致。
 * <p>
 * 重复加入返回原 waitlistId 与当前排名（幂等）。
 */
@Schema(description = "加入候补结果")
public record WaitlistJoinResponse(

        @Schema(description = "候补记录 ID", example = "9001")
        Long waitlistId,

        @Schema(description = "号源 ID", example = "1001")
        Long scheduleId,

        @Schema(description = "当前排队位置（从 1 开始）", example = "3")
        Integer position,

        @Schema(description = "状态：WAITING / NOTIFIED", example = "WAITING")
        String status) {
}
