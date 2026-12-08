package com.hospital.api.registration.controller;

import com.hospital.api.registration.dto.PrepareRequest;
import com.hospital.api.registration.dto.PrepareResponse;
import com.hospital.api.registration.service.PrepareService;
import com.hospital.common.api.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 抢号链路：prepare（今天）+ 下单（12/09 同一 Controller 继续加）。
 * <p>
 * 路径在 /api/v1/** 下，AuthInterceptor 已覆盖，未登录直接 40100，Service 里不用重复判断。
 */
@Tag(name = "抢号", description = "抢号前置校验与下单")
@RestController
@RequestMapping("/api/v1/registrations")
public class RegistrationController {

    private final PrepareService prepareService;

    public RegistrationController(PrepareService prepareService) {
        this.prepareService = prepareService;
    }

    @Operation(summary = "抢号前置校验",
            description = "校验实名/黑名单/限购/重复挂号/号源状态，通过后返回一次性凭证 token（300 秒）")
    @PostMapping("/prepare")
    public Result<PrepareResponse> prepare(@Valid @RequestBody PrepareRequest request) {
        return Result.ok(prepareService.prepare(request.scheduleId()));
    }
}
