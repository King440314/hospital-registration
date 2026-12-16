package com.hospital.admin.registration.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 标记爽约结果。重复标记同一单幂等返回当前计数与黑名单状态。
 */
@Schema(description = "标记爽约结果")
public record NoShowResponse(

        @Schema(description = "业务单号", example = "REG20261216000001")
        String orderNo,

        @Schema(description = "挂号单状态", example = "NO_SHOW")
        String status,

        @Schema(description = "累计爽约次数", example = "1")
        Integer noShowCount,

        @Schema(description = "当前信用分", example = "90")
        Integer creditScore,

        @Schema(description = "当前是否处于生效黑名单", example = "false")
        boolean blacklisted,

        @Schema(description = "当前生效黑名单过期时间；未拉黑为 null")
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        LocalDateTime blacklistExpireTime) {
}
