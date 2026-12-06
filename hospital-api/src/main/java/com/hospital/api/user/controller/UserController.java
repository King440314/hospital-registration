package com.hospital.api.user.controller;

import com.hospital.api.user.dto.RealNameRequest;
import com.hospital.api.user.dto.RealNameResponse;
import com.hospital.api.user.dto.UserProfileResponse;
import com.hospital.api.user.service.UserService;
import com.hospital.common.api.Result;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.web.UserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "用户", description = "个人信息与实名认证")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @Operation(summary = "当前用户信息", description = "手机号、姓名、身份证均脱敏返回")
    @GetMapping("/me")
    public Result<UserProfileResponse> me() {
        return Result.ok(userService.me(currentUserId()));
    }

    @Operation(summary = "实名认证", description = "18 位身份证校验位校验；同一身份证只能绑定一个账号")
    @PutMapping("/me/realname")
    public Result<RealNameResponse> realName(@Valid @RequestBody RealNameRequest request) {
        userService.realName(currentUserId(), request);
        return Result.ok(new RealNameResponse(true));
    }

    private Long currentUserId() {
        Long userId = UserContext.userId();
        if (userId == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED);
        }
        return userId;
    }
}
