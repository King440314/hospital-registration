package com.hospital.api.user.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.api.user.dto.LoginRequest;
import com.hospital.api.user.dto.LoginResponse;
import com.hospital.api.user.entity.SysUser;
import com.hospital.api.user.mapper.SysUserMapper;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.util.JwtUtil;
import com.hospital.common.web.TokenBlacklist;
import io.jsonwebtoken.Claims;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final SysUserMapper userMapper;
    private final JwtUtil jwtUtil;
    private final TokenBlacklist tokenBlacklist;

    public AuthService(SysUserMapper userMapper, JwtUtil jwtUtil, TokenBlacklist tokenBlacklist) {
        this.userMapper = userMapper;
        this.jwtUtil = jwtUtil;
        this.tokenBlacklist = tokenBlacklist;
    }

    public LoginResponse login(LoginRequest request) {
        SysUser user = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getPhone, request.getPhone()));
        if (user == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "手机号或密码错误");
        }

        // 客户端按接口文档约定传的是 MD5(明文)，这里直接比哈希，不能再算一次
        String inputDigest = request.getPassword().trim();
        if (!inputDigest.equalsIgnoreCase(user.getPassword())) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "手机号或密码错误");
        }

        if (user.getStatus() != null && user.getStatus() == 0) {
            throw BizException.of(ErrorCode.FORBIDDEN, "账号已被禁用");
        }

        boolean realNameVerified = Integer.valueOf(1).equals(user.getRealNameVerified());
        String token = jwtUtil.createToken(user.getId(), user.getRole(), realNameVerified);
        return new LoginResponse(token, jwtUtil.getExpireSeconds(), user.getId(), realNameVerified);
    }

    /** 登出：把 token 的 jti 写入 Redis 黑名单，TTL 为剩余有效期。 */
    public void logout(String token) {
        try {
            Claims claims = jwtUtil.parseToken(token);
            long ttlSeconds = (claims.getExpiration().getTime() - System.currentTimeMillis()) / 1000L;
            tokenBlacklist.blacklist(claims.getId(), ttlSeconds);
        } catch (Exception ex) {
            // token 已过期或非法，无需拉黑
        }
    }
}
