-- ============================================================
-- 第四周压测数据（JMeter 全链路：登录 → 查号 → prepare → 抢号 → 支付）
-- 用途：1000 个参数化用户 + 10 个专用号源（每个 100 个号）
--
-- 账号：13200000001 ~ 13200001000（密码 123456 的 MD5）
--       real_name_verified=1，patient_profile 同步造好，不在黑名单
-- 号源：id 9001 ~ 9010（固定 id，便于 jmeter/data/users.csv 引用）
--       医生 1~10，就诊日 = 今天 + 31 天，AM，每个 100 个号，状态 OPEN
--       就诊日 +31 天避开 seed_catalog.sql 的 1~30 天，重跑 seed_catalog 不会删除
-- 幂等：账号/档案重复执行只更新；号源按固定 id 判断不存在才插入
-- 重置：如需清掉压测单/号源，先执行 db/cleanup_jmeter_data.sql，再执行本脚本
-- 用法（cmd，避免 PowerShell 5.1 破坏 UTF-8 中文）：
--   mysql -uroot -p --default-character-set=utf8mb4 < db/seed_jmeter_users.sql
-- ============================================================
SET NAMES utf8mb4;
USE hospital;
SET SESSION cte_max_recursion_depth = 2000;

-- ------------------------------------------------------------
-- 1. 1000 个压测账号
-- ------------------------------------------------------------
INSERT INTO sys_user (phone, password, role, real_name_verified)
WITH RECURSIVE seq(n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 1000
)
SELECT CONCAT('1320000', LPAD(n, 4, '0')),
       'e10adc3949ba59abbe56e057f20f883e',
       'PATIENT',
       1
FROM seq
ON DUPLICATE KEY UPDATE password = VALUES(password), real_name_verified = 1;

-- ------------------------------------------------------------
-- 2. 实名档案
--    身份证 11010119900102 + 0001~1000，避开 seed_test_users 的 ...0101 段
-- ------------------------------------------------------------
INSERT INTO patient_profile (user_id, real_name, id_card)
SELECT u.id,
       CONCAT('压测', LPAD(ROW_NUMBER() OVER (ORDER BY u.id), 4, '0')),
       CONCAT('11010119900102', LPAD(ROW_NUMBER() OVER (ORDER BY u.id), 4, '0'))
FROM sys_user u
WHERE u.phone BETWEEN '13200000001' AND '13200001000'
ON DUPLICATE KEY UPDATE real_name = VALUES(real_name);

-- ------------------------------------------------------------
-- 3. 10 个压测专用号源（固定 id 9001~9010，每个 100 个号）
--    注意：只保证 DB 状态；Redis 预热需调管理端
--    POST /api/v1/admin/schedules/{id}/open（见 docs/06-压测手册.md）
-- ------------------------------------------------------------
INSERT INTO doctor_schedule
(id, doctor_id, department_id, work_date, period, reg_type,
 total_slots, available_slots, price, status, open_time, version)
SELECT 9000 + d.id,
       d.id,
       d.department_id,
       DATE_ADD(CURDATE(), INTERVAL 31 DAY),
       'AM',
       CASE d.id % 3 WHEN 0 THEN 'EXPERT' WHEN 1 THEN 'NORMAL' ELSE 'SPECIAL' END,
       100, 100, 5000, 'OPEN', DATE_SUB(NOW(), INTERVAL 1 DAY), 0
FROM doctor d
WHERE d.id BETWEEN 1 AND 10
  AND NOT EXISTS (SELECT 1 FROM doctor_schedule s WHERE s.id = 9000 + d.id);

-- ------------------------------------------------------------
-- 核对
-- ------------------------------------------------------------
SELECT COUNT(*) AS jmeter_users
FROM sys_user
WHERE phone BETWEEN '13200000001' AND '13200001000';

SELECT id, doctor_id, work_date, period, reg_type, total_slots, available_slots, status
FROM doctor_schedule
WHERE id BETWEEN 9001 AND 9010
ORDER BY id;
