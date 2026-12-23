-- 2026-12-23：限购计数联合索引（配合 12/23 合并后的限购 SQL）
-- 查询：WHERE user_id = ? AND active_flag = 1 AND work_date = ?
-- 现有 uk_user_schedule(user_id, schedule_id, active_flag) 只能用到 user_id 前缀，
-- 用户历史单多时会多扫描；新增联合索引后可直接按 用户 + 有效标记 + 就诊日 过滤。
-- 执行一次即可（重复执行会报 Duplicate key name，可忽略或用下方注释中的检查语句）：
--   cmd /c "\"D:\software\MySQL\MySQL Server 8.0\bin\mysql.exe\" -uroot -p --default-character-set=utf8mb4 hospital < db\migration\2026-12-23_registration_limit_idx.sql"
USE hospital;
ALTER TABLE registration
    ADD INDEX idx_user_active_work_date (user_id, active_flag, work_date);
