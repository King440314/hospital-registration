package com.hospital.api.registration.controller;

import com.hospital.api.registration.dto.CreateOrderRequest;
import com.hospital.api.registration.dto.CreateOrderResponse;
import com.hospital.api.registration.dto.PrepareRequest;
import com.hospital.api.registration.dto.PrepareResponse;
import com.hospital.api.registration.service.OrderService;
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
 * 抢号链路：prepare（准入 + 发凭证）→ 下单（预扣 + 落库）。
 * <p>
 * 路径在 /api/v1/** 下，AuthInterceptor 已覆盖，未登录直接 40100，Service 里不用重复判断。
 */
@Tag(name = "抢号", description = "抢号前置校验与下单")
@RestController
@RequestMapping("/api/v1/registrations")
public class RegistrationController {

    private final PrepareService prepareService;
    private final OrderService orderService;

    public RegistrationController(PrepareService prepareService, OrderService orderService) {
        this.prepareService = prepareService;
        this.orderService = orderService;
    }

    @Operation(summary = "抢号前置校验",
            description = "校验实名/黑名单/限购/重复挂号/号源状态，通过后返回一次性凭证 token（300 秒）")
    @PostMapping("/prepare")
    public Result<PrepareResponse> prepare(@Valid @RequestBody PrepareRequest request) {
        return Result.ok(prepareService.prepare(request.scheduleId()));
    }

    @Operation(summary = "创建挂号单",
            description = "消费一次性凭证 → Redis Lua 原子预扣 → 本地事务落库（唯一索引兜底）→ 失败回补；"
                    + "返回 PENDING_PAY 的挂号单，30 分钟内未支付会被取消")
    @PostMapping
    public Result<CreateOrderResponse> create(@Valid @RequestBody CreateOrderRequest request) {
        return Result.ok(orderService.create(request));
    }
}
