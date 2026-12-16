-- 2026-12-16：爽约记录 no_show_record 表
-- 执行方式（PowerShell 5.1 不要用 Get-Content | mysql，会按 GBK 读 UTF-8）：
--   cmd /c "\"D:\software\MySQL\MySQL Server 8.0\bin\mysql.exe\" -uroot -p --default-character-set=utf8mb4 hospital < db\migration\2026-12-16_no_show.sql"
CREATE TABLE IF NOT EXISTS no_show_record (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  order_no      VARCHAR(32) NOT NULL,
  user_id       BIGINT      NOT NULL,
  schedule_id   BIGINT      NOT NULL,
  doctor_id     BIGINT      NOT NULL,
  department_id BIGINT      NOT NULL,
  work_date     DATE        NOT NULL,
  period        VARCHAR(8)  NOT NULL,
  reason        VARCHAR(64) DEFAULT NULL,
  operator_id   BIGINT      DEFAULT NULL COMMENT 'NULL=系统自动判定',
  create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_order_no (order_no),
  KEY idx_user_time (user_id, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '爽约记录';
