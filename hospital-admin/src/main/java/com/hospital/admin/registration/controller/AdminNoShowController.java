package com.hospital.admin.registration.controller;

import com.hospital.admin.registration.dto.NoShowRequest;
import com.hospital.admin.registration.dto.NoShowResponse;
import com.hospital.admin.registration.service.NoShowService;
import com.hospital.common.api.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端爽约标记。路径在 /api/v1/** 下，AuthInterceptor 已覆盖；管理员身份在 Service 校验。
 */
@Tag(name = "管理端-爽约", description = "标记爽约、累计爽约自动拉黑")
@RestController
@RequestMapping("/api/v1/admin/registrations")
public class AdminNoShowController {

    private final NoShowService noShowService;

    public AdminNoShowController(NoShowService noShowService) {
        this.noShowService = noShowService;
    }

    @Operation(summary = "标记爽约",
            description = "仅 PAID 且就诊日期已结束的挂号单可标记；写爽约记录、扣信用分；"
                    + "累计爽约达到阈值自动拉黑 90 天；重复标记幂等")
    @PostMapping("/{orderNo}/no-show")
    public Result<NoShowResponse> markNoShow(
            @Parameter(description = "业务单号") @PathVariable("orderNo") String orderNo,
            @RequestBody(required = false) NoShowRequest request) {
        String reason = request == null ? null : request.reason();
        return Result.ok(noShowService.markNoShow(orderNo, reason));
    }
}
