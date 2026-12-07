package com.hospital.admin.schedule.dto;

/**
 * 放号结果。字段与《接口文档》`POST /admin/schedules/{id}/open` 响应一致。
 *
 * @param scheduleId   号源 ID
 * @param status       放号后的状态，正常为 OPEN
 * @param stockInRedis 写入 Redis 的余量快照（取自 DB available_slots）
 * @param written      true = 本次真正写入；false = 已预热且本次跳过（force=false 时才会出现）
 */
public record OpenResultVO(Long scheduleId, String status, Integer stockInRedis, boolean written) {
}
