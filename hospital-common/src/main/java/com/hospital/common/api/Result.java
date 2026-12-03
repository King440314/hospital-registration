package com.hospital.common.api;

import com.hospital.common.exception.ErrorCode;
import org.slf4j.MDC;

/**
 * 统一响应体，字段与《接口文档》1.2 节一致：
 * code / message / data / traceId / timestamp。
 *
 * @param code      0 成功，非 0 失败
 * @param message   提示信息
 * @param data      业务数据，失败时为 null
 * @param traceId   链路 ID，由 TraceIdFilter 写入 MDC
 * @param timestamp 服务端毫秒时间戳
 */
public record Result<T>(int code, String message, T data, String traceId, long timestamp) {

    private static final String TRACE_ID = "traceId";
    private static final String SUCCESS_MESSAGE = "success";

    public static <T> Result<T> ok() {
        return ok(null);
    }

    public static <T> Result<T> ok(T data) {
        return new Result<>(ErrorCode.SUCCESS.code(), SUCCESS_MESSAGE, data, currentTraceId(), System.currentTimeMillis());
    }

    public static <T> Result<T> fail(ErrorCode errorCode) {
        return fail(errorCode, errorCode.message());
    }

    public static <T> Result<T> fail(ErrorCode errorCode, String message) {
        return new Result<>(errorCode.code(), message, null, currentTraceId(), System.currentTimeMillis());
    }

    public static <T> Result<T> fail(int code, String message) {
        return new Result<>(code, message, null, currentTraceId(), System.currentTimeMillis());
    }

    private static String currentTraceId() {
        return MDC.get(TRACE_ID);
    }
}
