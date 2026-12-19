package com.hospital.admin.reconcile.dto;

/**
 * 单个号源的对账差异项，字段对齐《接口文档》GET /admin/stock/reconcile。
 */
public record ReconcileDiffVO(
        Long scheduleId,
        Integer dbAvailable,
        Integer redisAvailable,
        Integer diff,
        String action) {
}
