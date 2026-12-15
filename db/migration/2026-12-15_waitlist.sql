-- 2026-12-15：候补队列 waitlist 表
-- 执行方式（PowerShell 5.1 不要用 Get-Content | mysql，会按 GBK 读 UTF-8）：
--   cmd /c "\"D:\software\MySQL\MySQL Server 8.0\bin\mysql.exe\" -uroot -p --default-character-set=utf8mb4 hospital < db\migration\2026-12-15_waitlist.sql"
CREATE TABLE IF NOT EXISTS waitlist (
  id                 BIGINT      NOT NULL AUTO_INCREMENT,
  user_id            BIGINT      NOT NULL,
  schedule_id        BIGINT      NOT NULL,
  status             VARCHAR(16) NOT NULL DEFAULT 'WAITING'
                     COMMENT 'WAITING/NOTIFIED/FULFILLED/CANCELLED',
  active_flag        TINYINT     NULL DEFAULT 1
                     COMMENT '1 有效（WAITING/NOTIFIED）；结束置 NULL',
  notify_time        DATETIME    DEFAULT NULL COMMENT '捡漏通知时间',
  notify_expire_time DATETIME    DEFAULT NULL COMMENT '捡漏通知失效时间（5 分钟窗口）',
  create_time        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_schedule_active (user_id, schedule_id, active_flag),
  KEY idx_schedule_status (schedule_id, status),
  KEY idx_user_status (user_id, status, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '候补队列记录';
