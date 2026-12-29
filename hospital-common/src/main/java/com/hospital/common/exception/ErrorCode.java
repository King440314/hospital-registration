package com.hospital.common.exception;

import org.springframework.http.HttpStatus;

/**
 * 全局错误码，与《接口文档》1.5 节一一对应。
 * 每一条都带 HTTP 状态，GlobalExceptionHandler 直接取用，避免 Service 关心 HTTP。
 */
public enum ErrorCode {

    /** 成功 */
    SUCCESS(0, "success", HttpStatus.OK),

    /** 参数校验失败 */
    PARAM_INVALID(40001, "参数校验失败", HttpStatus.BAD_REQUEST),
    /** 未登录或 token 失效 */
    UNAUTHORIZED(40100, "未登录或 token 失效", HttpStatus.UNAUTHORIZED),
    /** 无权限 */
    FORBIDDEN(40300, "无权限", HttpStatus.FORBIDDEN),
    /** 资源不存在 */
    NOT_FOUND(40400, "资源不存在", HttpStatus.NOT_FOUND),

    /** 号源不足 */
    NO_STOCK(40901, "号源不足", HttpStatus.CONFLICT),
    /** 重复挂号 */
    DUPLICATE_REGISTRATION(40902, "重复挂号", HttpStatus.CONFLICT),
    /** 超出限购 */
    LIMIT_EXCEEDED(40903, "超出限购", HttpStatus.CONFLICT),
    /** 已进入黑名单 */
    BLACKLISTED(40904, "已进入黑名单", HttpStatus.FORBIDDEN),
    /** 挂号单状态不允许该操作 */
    ILLEGAL_STATE(40905, "挂号单状态不允许该操作", HttpStatus.CONFLICT),
    /** 抢号凭证无效或已过期 */
    TICKET_INVALID(40906, "抢号凭证无效或已过期", HttpStatus.CONFLICT),
    /** 该身份证已绑定其他账号 */
    ID_CARD_CONFLICT(40907, "该身份证已绑定其他账号", HttpStatus.CONFLICT),

    /** 触发限流 */
    RATE_LIMITED(42900, "请求过于频繁，请稍后重试", HttpStatus.TOO_MANY_REQUESTS),
    /** 系统异常 */
    SYSTEM_ERROR(50000, "系统异常", HttpStatus.INTERNAL_SERVER_ERROR);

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
