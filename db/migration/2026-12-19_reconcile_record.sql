-- 2026-12-19：库存对账审计记录表
-- 执行方式（PowerShell 5.1 不要用 Get-Content | mysql，会按 GBK 读 UTF-8）：
--   cmd /c "\"D:\software\MySQL\MySQL Server 8.0\bin\mysql.exe\" -uroot -p --default-character-set=utf8mb4 hospital < db\migration\2026-12-19_reconcile_record.sql"
CREATE TABLE IF NOT EXISTS reconcile_record (
  id                BIGINT      NOT NULL AUTO_INCREMENT,
  schedule_id       BIGINT      NOT NULL,
  work_date         DATE        NOT NULL,
  db_available      INT         NOT NULL COMMENT '按 total - count(active_flag=1) 重算的基准',
  stored_db_before  INT         DEFAULT NULL COMMENT '修复前 available_slots 列值',
  redis_before      INT         DEFAULT NULL COMMENT '修复前 Redis 值（缺失为 NULL）',
  redis_after       INT         DEFAULT NULL COMMENT '修复后 Redis 值',
  diff              INT         DEFAULT NULL COMMENT 'db_available - redis_before',
  action            VARCHAR(32) NOT NULL
                    COMMENT 'FIXED_BY_RECONCILE / FIXED_DB_BY_RECONCILE / FIXED_DB_AND_REDIS / ALERT_ONLY',
  alert_level       VARCHAR(16) DEFAULT NULL COMMENT 'WARN / ERROR',
  operator          VARCHAR(64) NOT NULL COMMENT 'job / admin:<userId>',
  create_time       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_schedule_time (schedule_id, create_time),
  KEY idx_create_time (create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '库存对账审计记录';
