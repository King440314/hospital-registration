package com.hospital.api.user.controller;

import com.hospital.api.user.dto.RealNameRequest;
import com.hospital.api.user.dto.RealNameResponse;
import com.hospital.api.user.dto.UserProfileResponse;
import com.hospital.api.user.service.UserService;
import com.hospital.common.api.Result;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.web.UserContext;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    public Result<UserProfileResponse> me() {
        return Result.ok(userService.me(currentUserId()));
    }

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
