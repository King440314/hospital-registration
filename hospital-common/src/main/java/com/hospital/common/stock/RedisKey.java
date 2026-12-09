package com.hospital.common.stock;

/**
 * Redis key 的**唯一出口**：所有 key 只在这里拼。
 * <p>
 * 好处：改前缀只改一处；抢号 / 退号 / 对账 / 候补都用同一套命名，
 * 排查时不会出现 "stock:schedule:1" 和 "stock:schedule:1:remain" 两种写法并存。
 * <p>
 * 完整清单见 docs/04-号源模型与库存口径.md 与《接口文档》第 5 节。
 */
public final class RedisKey {

    private RedisKey() {
    }

    /** 号源剩余量，String。抢号能否成功的唯一判据。 */
    public static String stock(long scheduleId) {
        return "stock:schedule:" + scheduleId;
    }

    /** 是否已预热，String（值 "1"）。用于幂等与自检，不参与扣减。 */
    public static String stockInit(long scheduleId) {
        return "stock:init:" + scheduleId;
    }

    /** 已占位用户集合，Set。一人一坑，12/09 落库失败时靠它补偿回补。 */
    public static String userHold(long scheduleId) {
        return "user:hold:" + scheduleId;
    }

    /** 抢号凭证，String（值 userId:scheduleId），TTL 300s，一次性消费。 */
    public static String ticket(String token) {
        return "ticket:" + token;
    }

    /** 当日已挂号数配额，String。12/08 限购用。 */
    public static String userDailyLimit(long userId, String date) {
        return "limit:user:" + userId + ":" + date;
    }

    /** 就诊序号自增，String。12/12 支付成功后 INCR。 */
    public static String queue(long scheduleId) {
        return "queue:" + scheduleId;
    }

    /** 候补队列，ZSet（score = 入队时间戳）。12/15 用。 */
    public static String waitlist(long scheduleId) {
        return "waitlist:" + scheduleId;
    }

    /** 幂等键，String（值 orderNo），24h。12/10 用。 */
    public static String idem(String idempotentKey) {
        return "idem:" + idempotentKey;
    }

    /** 下单号日序列，String（INCR），用于生成 orderNo；TTL 2 天。 */
    public static String orderSeq(String yyyyMMdd) {
        return "order:seq:" + yyyyMMdd;
    }
}
