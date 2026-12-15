package com.hospital.api.waitlist.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 捡漏通知（轮询接口 `GET /waitlist/notifications` 的返回项）。
 * <p>
 * 轮询方案：前端每 5 秒调用一次，拿到 NOTIFIED 记录即提示用户去抢号；
 * 通知不做库存预留，用户仍走正常 prepare → create，先到先得。
 */
@Schema(description = "捡漏通知")
public record WaitlistNotificationResponse(

        @Schema(description = "候补记录 ID", example = "9001")
        Long waitlistId,

        @Schema(description = "号源 ID", example = "1001")
        Long scheduleId,

        @Schema(description = "医生姓名", example = "李建国")
        String doctorName,

        @Schema(description = "就诊日期", example = "2026-12-15")
        @JsonFormat(pattern = "yyyy-MM-dd")
        LocalDate workDate,

        @Schema(description = "时段：AM / PM", example = "AM")
        String period,

        @Schema(description = "通知时间")
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        LocalDateTime notifyTime,

        @Schema(description = "通知失效时间（5 分钟捡漏窗口）")
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        LocalDateTime notifyExpireTime,

        @Schema(description = "通知文案", example = "有号源释放，请在 5 分钟内预约")
        String message) {
}
