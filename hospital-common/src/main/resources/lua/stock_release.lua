-- ============================================================
-- 号源库存回补（退号 / 取消 / 超时过期）
-- KEYS[1] = stock:schedule:{scheduleId}
-- KEYS[2] = user:hold:{scheduleId}
-- ARGV[1] = userId
-- ARGV[2] = totalSlots（封顶值）
-- 返回：1 回补成功 / 2 回补成功但触发封顶（异常信号，调用方必须打 WARN）/ 0 该用户未占位（幂等跳过）
-- 说明：
--   1) 先 SREM 判断"这个用户到底有没有占位"，没有就不加库存，天然幂等；
--      重复取消、MQ 重复消费都不会把号越退越多；
--   2) 封顶是最后一道防线：即使幂等判断被绕过（比如 key 过期重建），
--      库存也不会超过放号总量，避免"退号卖出超量"。
-- ============================================================
if redis.call('SREM', KEYS[2], ARGV[1]) == 1 then
    local stock = redis.call('INCR', KEYS[1])
    if stock > tonumber(ARGV[2]) then
        redis.call('SET', KEYS[1], ARGV[2])
        return 2
    end
    return 1
end
return 0
