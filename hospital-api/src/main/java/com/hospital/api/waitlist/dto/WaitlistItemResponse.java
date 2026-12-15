package com.hospital.api.waitlist.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 我的候补列表项，字段与《接口文档》4.5 `GET /waitlist` 一致，
 * 并补充 notifyTime / notifyExpireTime 供轮询展示捡漏通知。
 */
@Schema(description = "我的候补列表项")
public record WaitlistItemResponse(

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

        @Schema(description = "当前排队位置（从 1 开始），Redis ZSet 里找不到时为 null", example = "2")
        Integer position,

        @Schema(description = "状态：WAITING / NOTIFIED", example = "WAITING")
        String status,

        @Schema(description = "入队时间")
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        LocalDateTime createTime,

        @Schema(description = "捡漏通知时间，仅 NOTIFIED 时有值")
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        LocalDateTime notifyTime,

        @Schema(description = "捡漏通知失效时间，仅 NOTIFIED 时有值")
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        LocalDateTime notifyExpireTime) {
}
