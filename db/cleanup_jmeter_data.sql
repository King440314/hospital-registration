-- ============================================================
-- 清理 JMeter 压测数据（测试后 / 复跑前）
-- 范围：
--   - 压测账号 13200000001 ~ 13200001000 的挂号单、候补、爽约记录
--   - 压测专用号源 9001 ~ 9010 相关的挂号单、候补、爽约、对账审计与排班
-- 保留 1320000xxxx 账号与实名档案本身（seed_jmeter_users.sql 幂等复用）
--
-- 注意：SQL 只能清 DB；Redis 的 stock:schedule / stock:init / user:hold /
--       queue / waitlist 需另行删除，否则复跑时 user:hold 会拦住老用户。
--       命令见 docs/06-压测手册.md（本地 Docker：docker exec hospital-redis redis-cli DEL ...）
-- 用法：
--   mysql -uroot -p --default-character-set=utf8mb4 < db/cleanup_jmeter_data.sql
-- ============================================================
SET NAMES utf8mb4;
USE hospital;

-- 1. 候补记录
DELETE FROM waitlist
WHERE schedule_id BETWEEN 9001 AND 9010
   OR user_id IN (
       SELECT id FROM sys_user
       WHERE phone BETWEEN '13200000001' AND '13200001000'
   );

-- 2. 爽约记录
DELETE FROM no_show_record
WHERE schedule_id BETWEEN 9001 AND 9010
   OR user_id IN (
       SELECT id FROM sys_user
       WHERE phone BETWEEN '13200000001' AND '13200001000'
   );

-- 3. 挂号单
DELETE FROM registration
WHERE schedule_id BETWEEN 9001 AND 9010
   OR user_id IN (
       SELECT id FROM sys_user
       WHERE phone BETWEEN '13200000001' AND '13200001000'
   );

-- 4. 对账审计（对账 Job 只扫今明两天，正常不会命中 +31 天号源；手动修复可能写入）
DELETE FROM reconcile_record
WHERE schedule_id BETWEEN 9001 AND 9010;

-- 5. 压测专用排班
DELETE FROM doctor_schedule
WHERE id BETWEEN 9001 AND 9010;
