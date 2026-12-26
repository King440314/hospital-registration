package com.hospital.api.registration.controller;

import com.hospital.api.registration.dto.CancelRequest;
import com.hospital.api.registration.dto.CancelResponse;
import com.hospital.api.registration.dto.CreateOrderRequest;
import com.hospital.api.registration.dto.CreateOrderResponse;
import com.hospital.api.registration.dto.PayRequest;
import com.hospital.api.registration.dto.PayResponse;
import com.hospital.api.registration.dto.PrepareRequest;
import com.hospital.api.registration.dto.PrepareResponse;
import com.hospital.api.registration.dto.RegistrationDetailResponse;
import com.hospital.api.registration.service.CancelService;
import com.hospital.api.registration.service.OrderService;
import com.hospital.api.registration.service.PaymentService;
import com.hospital.api.registration.service.PrepareService;
import com.hospital.api.registration.service.RegistrationQueryService;
import com.hospital.api.config.sentinel.SentinelGuard;
import com.hospital.api.config.sentinel.SentinelResources;
import com.hospital.common.api.PageResult;
import com.hospital.common.api.Result;
import com.hospital.common.web.UserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 抢号链路：prepare（准入 + 发凭证）→ 下单（预扣 + 落库）→ 支付（状态流转 + 就诊序号）。
 * <p>
 * 路径在 /api/v1/** 下，AuthInterceptor 已覆盖，未登录直接 40100。
 */
@Tag(name = "抢号", description = "抢号前置校验、下单与支付")
@RestController
@RequestMapping("/api/v1/registrations")
public class RegistrationController {

    private final PrepareService prepareService;
    private final OrderService orderService;
    private final PaymentService paymentService;
    private final RegistrationQueryService registrationQueryService;
    private final CancelService cancelService;
    private final SentinelGuard sentinelGuard;

    public RegistrationController(PrepareService prepareService,
                                  OrderService orderService,
                                  PaymentService paymentService,
                                  RegistrationQueryService registrationQueryService,
                                  CancelService cancelService,
                                  SentinelGuard sentinelGuard) {
        this.prepareService = prepareService;
        this.orderService = orderService;
        this.paymentService = paymentService;
        this.registrationQueryService = registrationQueryService;
        this.cancelService = cancelService;
        this.sentinelGuard = sentinelGuard;
    }

    @Operation(summary = "抢号前置校验",
            description = "校验实名/黑名单/限购/重复挂号/号源状态，通过后返回一次性凭证 token（300 秒）")
    @PostMapping("/prepare")
    public Result<PrepareResponse> prepare(@Valid @RequestBody PrepareRequest request) {
        return Result.ok(sentinelGuard.execute(SentinelResources.PREPARE, UserContext.userId(),
                () -> prepareService.prepare(request.scheduleId())));
    }

    @Operation(summary = "创建挂号单",
            description = "消费一次性凭证 → Redis Lua 原子预扣 → 本地事务落库（唯一索引兜底）→ 失败回补；"
                    + "返回 PENDING_PAY 的挂号单，超时未支付会被自动取消")
    @PostMapping
    public Result<CreateOrderResponse> create(@Valid @RequestBody CreateOrderRequest request) {
        return Result.ok(sentinelGuard.execute(SentinelResources.CREATE, UserContext.userId(),
                () -> orderService.create(request)));
    }

    @Operation(summary = "模拟支付",
            description = "PENDING_PAY → PAID 并分配就诊序号；重复调用幂等返回同一 queueNo，不重复分配")
    @PostMapping("/{orderNo}/pay")
    public Result<PayResponse> pay(
            @Parameter(description = "业务单号") @PathVariable("orderNo") String orderNo,
            @RequestBody(required = false) PayRequest request) {
        String channel = request == null ? null : request.payChannel();
        return Result.ok(paymentService.pay(orderNo, channel));
    }

    @Operation(summary = "取消/退号",
            description = "PENDING_PAY→CANCELLED（未支付取消）；PAID→REFUNDED（已支付退号，模拟退款）；"
                    + "DB 与 Redis 库存回补，重复取消幂等返回当前状态且不重复回补")
    @PostMapping("/{orderNo}/cancel")
    public Result<CancelResponse> cancel(
            @Parameter(description = "业务单号") @PathVariable("orderNo") String orderNo,
            @RequestBody(required = false) CancelRequest request) {
        String reason = request == null ? null : request.reason();
        return Result.ok(sentinelGuard.execute(SentinelResources.CANCEL, UserContext.userId(),
                () -> cancelService.cancel(orderNo, reason)));
    }

    @Operation(summary = "我的挂号单列表",
            description = "只返回当前用户的挂号单，可按状态（逗号分隔）筛选，按创建时间倒序分页")
    @GetMapping
    public Result<PageResult<RegistrationDetailResponse>> page(
            @Parameter(description = "状态筛选，逗号分隔，如 PENDING_PAY,PAID") @RequestParam(required = false) String status,
            @Parameter(description = "页码，从 1 开始") @RequestParam(defaultValue = "1") long pageNum,
            @Parameter(description = "每页条数，1~100") @RequestParam(defaultValue = "10") long pageSize) {
        return Result.ok(registrationQueryService.page(status, pageNum, pageSize));
    }

    @Operation(summary = "挂号单详情", description = "按单号查询，只能查自己的单")
    @GetMapping("/{orderNo}")
    public Result<RegistrationDetailResponse> detail(
            @Parameter(description = "业务单号") @PathVariable("orderNo") String orderNo) {
        return Result.ok(registrationQueryService.detail(orderNo));
    }
}
