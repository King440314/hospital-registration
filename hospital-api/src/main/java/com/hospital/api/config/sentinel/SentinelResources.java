package com.hospital.api.config.sentinel;

/**
 * Sentinel 资源名常量：控制器埋点与规则初始化共用，避免两处字符串写错。
 */
public final class SentinelResources {

    private SentinelResources() {
    }

    /** 抢号前置校验 POST /registrations/prepare */
    public static final String PREPARE = "api.registrations.prepare";

    /** 创建挂号单 POST /registrations */
    public static final String CREATE = "api.registrations.create";

    /** 取消/退号 POST /registrations/{orderNo}/cancel */
    public static final String CANCEL = "api.registrations.cancel";

    /** 加入候补 POST /waitlist */
    public static final String WAITLIST_JOIN = "api.waitlist.join";

    /** 号源余量查询 GET /schedules/{id}/stock（公开接口，只做接口级限流） */
    public static final String STOCK = "api.schedules.stock";
}
