package com.hospital.common.web;

/**
 * 当前请求的登录用户上下文。由 AuthInterceptor 写入，请求结束时清理。
 */
public final class UserContext {

    public record Principal(Long userId, String role) {
    }

    private static final ThreadLocal<Principal> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(Long userId, String role) {
        HOLDER.set(new Principal(userId, role));
    }

    public static Principal get() {
        return HOLDER.get();
    }

    public static Long userId() {
        Principal principal = HOLDER.get();
        return principal == null ? null : principal.userId();
    }

    public static String role() {
        Principal principal = HOLDER.get();
        return principal == null ? null : principal.role();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
