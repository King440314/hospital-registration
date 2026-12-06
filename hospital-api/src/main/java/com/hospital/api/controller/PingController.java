package com.hospital.api.controller;

import com.hospital.common.api.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 连通性探针：用来验证「Spring MVC -> Result -> TraceIdFilter」这条链路。
 */
@Tag(name = "探针", description = "连通性检查")
@RestController
@RequestMapping("/api/v1")
public class PingController {

    @Operation(summary = "ping", description = "返回 pong，用于确认服务存活")
    @GetMapping("/ping")
    public Result<String> ping() {
        return Result.ok("pong");
    }
}
