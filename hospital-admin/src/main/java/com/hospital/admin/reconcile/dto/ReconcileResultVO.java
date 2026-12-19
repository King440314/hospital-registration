package com.hospital.admin.reconcile.dto;

import java.util.List;

/**
 * 对账接口响应，字段对齐《接口文档》GET /admin/stock/reconcile。
 */
public record ReconcileResultVO(
        String workDate,
        int checkedCount,
        int diffCount,
        List<ReconcileDiffVO> diffs) {
}
