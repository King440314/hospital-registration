-- ============================================================
-- 号源库存预热（放号时调用）
-- KEYS[1] = stock:schedule:{scheduleId}
-- KEYS[2] = stock:init:{scheduleId}
-- ARGV[1] = ttl（秒）
-- ARGV[2] = 初始库存（取自 DB available_slots，而不是 total_slots）
-- ARGV[3] = force，'1' 强制覆盖 / '0' 已预热则跳过
-- 返回：1 已写入 / 0 已预热过（force=0 时跳过）
-- 说明：
--   1) 幂等靠 stock:init 标记 + 覆盖写同一值，而不是"拒绝重放"：
--      放号接口要能当修复用（Redis 重启/误删后，再点一次放号就能恢复快照）；
--   2) 初始库存用 available_slots：重放时可能已有挂号单，total 会多放出号去。
-- ============================================================
if redis.call('EXISTS', KEYS[2]) == 1 and ARGV[3] ~= '1' then
    return 0
end
local ttl = tonumber(ARGV[1])
redis.call('SET', KEYS[1], ARGV[2], 'EX', ttl)
redis.call('SET', KEYS[2], '1', 'EX', ttl)
return 1
