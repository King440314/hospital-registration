package com.hospital.common.api;

import java.util.List;

/**
 * 分页响应体，与《接口文档》1.3 节一致。
 * 不依赖 MyBatis-Plus，Service 层自己算好 total 后调用 of(...)。
 */
public record PageResult<T>(long pageNum, long pageSize, long total, long pages, List<T> list) {

    private static final long DEFAULT_PAGE_SIZE = 10;

    public static <T> PageResult<T> of(long pageNum, long pageSize, long total, List<T> list) {
        long size = pageSize <= 0 ? DEFAULT_PAGE_SIZE : pageSize;
        long pageCount = total == 0 ? 0 : (total + size - 1) / size;
        return new PageResult<>(pageNum, size, total, pageCount, list == null ? List.of() : list);
    }

    public static <T> PageResult<T> empty(long pageNum, long pageSize) {
        return of(pageNum, pageSize, 0, List.of());
    }
}
