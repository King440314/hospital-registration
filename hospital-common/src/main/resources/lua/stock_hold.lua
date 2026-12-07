-- ============================================================
-- 号源库存扣减（原子预扣）
-- KEYS[1] = stock:schedule:{scheduleId}
-- KEYS[2] = user:hold:{scheduleId}
-- ARGV[1] = userId
-- ARGV[2] = 截止时间（epoch 秒，用于 EXPIREAT；取就诊日次日 23:59:59）
-- 返回：1 成功 / 0 售罄 / -1 重复占位 / -2 未预热
-- 说明：
--   1) 读-判-写在一段脚本内完成，Redis 单线程执行，天然原子，不需要分布式锁；
--   2) -2 与 0 必须分开：未预热是"配置/运维问题"，售罄是"业务事实"，
--      混成一个返回值会把排查方向带偏；
--   3) EXPIREAT 用绝对时间，避免"每次访问重置 TTL"导致过期时间漂移。
-- ============================================================
local stock = redis.call('GET', KEYS[1])
if not stock then
    return -2
end
if tonumber(stock) <= 0 then
    return 0
end
if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 then
    return -1
end
redis.call('DECR', KEYS[1])
redis.call('SADD', KEYS[2], ARGV[1])
redis.call('EXPIREAT', KEYS[2], ARGV[2])
return 1
