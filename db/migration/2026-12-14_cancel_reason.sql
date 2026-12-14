-- 2026-12-14：取消/退号新增 cancel_reason 列
-- 执行方式（PowerShell 5.1 不要用 Get-Content | mysql，会按 GBK 读 UTF-8）：
--   cmd /c "\"D:\software\MySQL\MySQL Server 8.0\bin\mysql.exe\" -uroot -p --default-character-set=utf8mb4 hospital < db\migration\2026-12-14_cancel_reason.sql"
ALTER TABLE registration
    ADD COLUMN cancel_reason VARCHAR(32) DEFAULT NULL
        COMMENT '取消/退号原因：SCHEDULE_CONFLICT/CONDITION_CHANGED/OTHER'
        AFTER cancel_time;
