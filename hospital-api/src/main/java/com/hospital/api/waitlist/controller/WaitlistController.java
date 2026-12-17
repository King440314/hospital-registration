package com.hospital.api.waitlist.controller;

import com.hospital.api.waitlist.dto.JoinWaitlistRequest;
import com.hospital.api.waitlist.dto.WaitlistItemResponse;
import com.hospital.api.waitlist.dto.WaitlistJoinResponse;
import com.hospital.api.waitlist.dto.WaitlistNotificationResponse;
import com.hospital.api.waitlist.service.WaitlistService;
import com.hospital.api.config.sentinel.SentinelGuard;
import com.hospital.api.config.sentinel.SentinelResources;
import com.hospital.common.api.Result;
import com.hospital.common.web.UserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 候补队列与捡漏通知。路径在 /api/v1/** 下，AuthInterceptor 已覆盖，未登录直接 40100。
 * <p>
 * 自定方案：捡漏通知采用**轮询**而不是 WebSocket —— 用户端每 5 秒轮询
 * {@code GET /waitlist/notifications}，拿到有效通知后走正常抢号流程。
 */
@Tag(name = "候补", description = "候补队列：加入/取消/我的候补/捡漏通知轮询")
@RestController
@RequestMapping("/api/v1/waitlist")
public class WaitlistController {

    private final WaitlistService waitlistService;
    private final SentinelGuard sentinelGuard;

    public WaitlistController(WaitlistService waitlistService, SentinelGuard sentinelGuard) {
        this.waitlistService = waitlistService;
        this.sentinelGuard = sentinelGuard;
    }

    @Operation(summary = "加入候补",
            description = "已实名患者对售罄的号源加入候补；重复加入幂等返回原记录与当前排名")
    @PostMapping
    public Result<WaitlistJoinResponse> join(@Valid @RequestBody JoinWaitlistRequest request) {
        return Result.ok(sentinelGuard.execute(SentinelResources.WAITLIST_JOIN, UserContext.userId(),
                () -> waitlistService.join(request.scheduleId())));
    }

    @Operation(summary = "取消候补", description = "只能取消自己的候补；重复取消幂等返回成功")
    @DeleteMapping("/{id}")
    public Result<Void> cancel(
            @Parameter(description = "候补记录 ID") @PathVariable("id") Long id) {
        waitlistService.cancel(id);
        return Result.ok();
    }

    @Operation(summary = "我的候补", description = "返回当前用户有效的候补记录、排队位置与捡漏通知状态")
    @GetMapping
    public Result<List<WaitlistItemResponse>> mine() {
        return Result.ok(waitlistService.listMine());
    }

    @Operation(summary = "捡漏通知轮询",
            description = "返回当前用户尚在 5 分钟捡漏窗口内的通知；前端每 5 秒轮询一次")
    @GetMapping("/notifications")
    public Result<List<WaitlistNotificationResponse>> notifications() {
        return Result.ok(waitlistService.notifications());
    }
}
