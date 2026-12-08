package com.hospital.api.registration.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

/**
 * 抢号凭证响应，字段与《接口文档》4.4 `POST /registrations/prepare` 一致。
 * <p>
 * token 的用途是"一次性凭证"：它不承载库存判断，只保证
 * ① 客户端必须走完校验链才能下单；② 每个 token 只能成功消费一次（12/09 GETDEL）。
 *
 * @param token         32 位十六进制凭证，客户端原样回传
 * @param expireSeconds 有效期，固定 300 秒
 */
@Schema(description = "抢号凭证")
public record PrepareResponse(

        @Schema(description = "抢号凭证，一次性，300 秒有效", example = "8f3a1c9e2b7d4a60f1c2e3d4a5b6c7d8")
        String token,

        @Schema(description = "号源 ID", example = "621")
        Long scheduleId,

        @Schema(description = "有效期（秒）", example = "300")
        int expireSeconds,

        @Schema(description = "挂号费，单位分", example = "5000")
        Integer price,

        @Schema(description = "号别：NORMAL / EXPERT / SPECIAL", example = "EXPERT")
        String regType,

        @Schema(description = "医生姓名", example = "李建国")
        String doctorName,

        @Schema(description = "科室名称", example = "心内科")
        String departmentName,

        @Schema(description = "就诊日期", example = "2026-12-20")
        @JsonFormat(pattern = "yyyy-MM-dd")
        LocalDate workDate,

        @Schema(description = "时段：AM / PM", example = "AM")
        String period) {
}
