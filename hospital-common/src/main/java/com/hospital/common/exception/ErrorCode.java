package com.hospital.common.exception;

import org.springframework.http.HttpStatus;

/**
 * 全局错误码，与《接口文档》1.5 节一一对应。
 * 每一条都带 HTTP 状态，GlobalExceptionHandler 直接取用，避免 Service 关心 HTTP。
 */
public enum ErrorCode {

    SUCCESS(0, "success", HttpStatus.OK),

    PARAM_INVALID(40001, "参数校验失败", HttpStatus.BAD_REQUEST),
    UNAUTHORIZED(40100, "未登录或 token 失效", HttpStatus.UNAUTHORIZED),
    FORBIDDEN(40300, "无权限", HttpStatus.FORBIDDEN),
    NOT_FOUND(40400, "资源不存在", HttpStatus.NOT_FOUND),

    NO_STOCK(40901, "号源不足", HttpStatus.CONFLICT),
    DUPLICATE_REGISTRATION(40902, "重复挂号", HttpStatus.CONFLICT),
    LIMIT_EXCEEDED(40903, "超出限购", HttpStatus.CONFLICT),
    BLACKLISTED(40904, "已进入黑名单", HttpStatus.FORBIDDEN),
    ILLEGAL_STATE(40905, "挂号单状态不允许该操作", HttpStatus.CONFLICT),
    TICKET_INVALID(40906, "抢号凭证无效或已过期", HttpStatus.CONFLICT),

    RATE_LIMITED(42900, "请求过于频繁，请稍后重试", HttpStatus.TOO_MANY_REQUESTS),
    SYSTEM_ERROR(50000, "系统异常", HttpStatus.INTERNAL_SERVER_ERROR),

    ID_CARD_CONFLICT(40907, "该身份证已绑定其他账号", HttpStatus.CONFLICT);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    ErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    public int code() {
        return code;
    }

    public String message() {
        return message;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
