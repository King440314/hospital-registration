-- ============================================================
-- 演示环境初始化补充（12/26 部署用）
-- 前提：已执行 schema.sql / seed.sql / seed_catalog.sql
-- 作用：
--   1) 给演示患者 13800138000 补实名档案并标记已实名（seed.sql 只建账号）
--   2) 把未来排班的 open_time 提前，避免演示时点到“尚未到放号时间”
-- 注：Redis 库存预热仍需应用启动后调用管理员放号接口，见 docs/10-部署与前端.md
-- ============================================================
USE hospital;

INSERT INTO patient_profile (user_id, real_name, id_card)
SELECT id, '张三', '11010519491231002X'
FROM sys_user
WHERE phone = '13800138000'
ON DUPLICATE KEY UPDATE real_name = VALUES(real_name);

UPDATE sys_user
SET real_name_verified = 1
WHERE phone = '13800138000';

UPDATE doctor_schedule
SET open_time = DATE_SUB(NOW(), INTERVAL 1 DAY)
WHERE work_date >= CURDATE()
  AND status IN ('OPEN', 'FULL');
