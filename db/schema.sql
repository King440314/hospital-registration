-- ============================================================
-- 医院挂号平台 · 建表脚本 v1.0
-- MySQL 8.0 / InnoDB / utf8mb4
-- 用法：
--   mysql -u root -p hospital < db/schema.sql
-- 说明：
--   1) 共 10 张表：sys_user、patient_profile、department、doctor、doctor_schedule、
--      registration、blacklist、waitlist、no_show_record、reconcile_record
--   2) 不建外键，一致性由应用层 + 唯一索引 + 对账保证
-- ============================================================

CREATE DATABASE IF NOT EXISTS hospital
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE hospital;

-- ------------------------------------------------------------
-- 1. 用户
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user (
  id                 BIGINT       NOT NULL AUTO_INCREMENT,
  phone              VARCHAR(20)  NOT NULL COMMENT '手机号，登录名',
  password           VARCHAR(64)  NOT NULL COMMENT 'MD5(demo)，生产用 BCrypt',
  role               VARCHAR(16)  NOT NULL DEFAULT 'PATIENT' COMMENT 'PATIENT / ADMIN',
  real_name_verified TINYINT      NOT NULL DEFAULT 0 COMMENT '0 未实名 / 1 已实名',
  credit_score       INT          NOT NULL DEFAULT 100 COMMENT '信用分，爽约扣分',
  no_show_count      INT          NOT NULL DEFAULT 0 COMMENT '累计爽约次数',
  status             TINYINT      NOT NULL DEFAULT 1 COMMENT '1 正常 / 0 禁用',
  create_time        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_phone (phone)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户';

-- ------------------------------------------------------------
-- 2. 患者实名档案
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS patient_profile (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  user_id     BIGINT      NOT NULL,
  real_name   VARCHAR(32) NOT NULL,
  id_card     VARCHAR(32) NOT NULL COMMENT '18 位身份证',
  create_time DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user (user_id),
  UNIQUE KEY uk_id_card (id_card),
  KEY idx_id_card (id_card)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '患者实名档案';

-- ------------------------------------------------------------
-- 3. 科室
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS department (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  name        VARCHAR(32) NOT NULL,
  parent_id   BIGINT      NOT NULL DEFAULT 0 COMMENT '0 为一级科室',
  sort        INT         NOT NULL DEFAULT 0,
  status      TINYINT     NOT NULL DEFAULT 1,
  create_time DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_parent (parent_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '科室';

-- ------------------------------------------------------------
-- 4. 医生
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS doctor (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  department_id BIGINT       NOT NULL,
  name          VARCHAR(32)  NOT NULL,
  title         VARCHAR(32)  NOT NULL COMMENT '主任医师 / 副主任医师 / 主治医师',
  avatar        VARCHAR(255) DEFAULT NULL,
  good_at       VARCHAR(255) DEFAULT NULL COMMENT '擅长',
  status        TINYINT      NOT NULL DEFAULT 1,
  create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_dept (department_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '医生';

-- ------------------------------------------------------------
-- 5. 排班 / 号源池
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS doctor_schedule (
  id              BIGINT      NOT NULL AUTO_INCREMENT,
  doctor_id       BIGINT      NOT NULL,
  department_id   BIGINT      NOT NULL,
  work_date       DATE        NOT NULL COMMENT '就诊日期',
  period          VARCHAR(8)  NOT NULL COMMENT 'AM / PM',
  reg_type        VARCHAR(16) NOT NULL COMMENT 'NORMAL / EXPERT / SPECIAL',
  total_slots     INT         NOT NULL COMMENT '总号数 [1,100]',
  available_slots INT         NOT NULL COMMENT 'DB 侧余量，作为对账基准',
  price           INT         NOT NULL COMMENT '挂号费，单位：分',
  status          VARCHAR(16) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/OPEN/FULL/CLOSED/SUSPENDED',
  open_time       DATETIME    NOT NULL COMMENT '开抢时间',
  version         INT         NOT NULL DEFAULT 0 COMMENT '乐观锁',
  create_time     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_doctor_date_period (doctor_id, work_date, period, reg_type),
  KEY idx_dept_date (department_id, work_date),
  KEY idx_date_status (work_date, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班号源池';

-- ------------------------------------------------------------
-- 6. 挂号单
--    active_flag: 1 = 有效单；取消 / 过期 / 停诊置 NULL
--    唯一索引对 NULL 不生效，因此「有效单最多一条，历史单可有任意条」
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS registration (
  id              BIGINT      NOT NULL AUTO_INCREMENT,
  order_no        VARCHAR(32) NOT NULL COMMENT '业务单号，如 REG20261208000123',
  user_id         BIGINT      NOT NULL,
  schedule_id     BIGINT      NOT NULL,
  doctor_id       BIGINT      NOT NULL COMMENT '冗余，免 join',
  department_id   BIGINT      NOT NULL COMMENT '冗余，免 join',
  patient_name    VARCHAR(32) NOT NULL,
  patient_id_card VARCHAR(32) NOT NULL,
  work_date       DATE        NOT NULL COMMENT '冗余，免 join',
  period          VARCHAR(8)  NOT NULL COMMENT '冗余，免 join',
  reg_type        VARCHAR(16) NOT NULL COMMENT '冗余，免 join',
  queue_no        INT         DEFAULT NULL COMMENT '就诊序号，支付成功后分配',
  amount          INT         NOT NULL COMMENT '单位：分',
  status          VARCHAR(16) NOT NULL COMMENT 'PENDING_PAY/PAID/CANCELLED/EXPIRED/REFUNDED/COMPLETED/SUSPENDED',
  active_flag     TINYINT     NULL DEFAULT 1 COMMENT '1 有效；取消/过期置 NULL',
  idempotent_key  VARCHAR(64) DEFAULT NULL COMMENT '客户端 UUID，24h 去重',
  pay_time        DATETIME    DEFAULT NULL,
  cancel_time     DATETIME    DEFAULT NULL,
  cancel_reason   VARCHAR(32) DEFAULT NULL COMMENT '取消/退号原因：SCHEDULE_CONFLICT/CONDITION_CHANGED/OTHER',
  expire_time     DATETIME    NOT NULL COMMENT '支付截止时间',
  create_time     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_order_no (order_no),
  UNIQUE KEY uk_idempotent_key (idempotent_key),
  UNIQUE KEY uk_user_schedule (user_id, schedule_id, active_flag),
  KEY idx_user_status (user_id, status, create_time),
  KEY idx_schedule_status (schedule_id, status),
  KEY idx_work_date (work_date),
  KEY idx_user_active_work_date (user_id, active_flag, work_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '挂号单';

-- ------------------------------------------------------------
-- 7. 黑名单（12/08 新增）
--    同名用户可以有多条历史记录（拉黑 → 解除 → 再拉黑），
--    所以不加唯一索引，判定条件统一为 status=1 AND expire_time > NOW()
-- ------------------------------------------------------------

CREATE TABLE IF NOT EXISTS blacklist (
    id BIGINT NOT NULL AUTO_INCREMENT, user_id BIGINT NOT NULL,
    reason VARCHAR(64) NOT NULL, expire_time DATETIME NOT NULL,
    operator_id BIGINT DEFAULT NULL, status TINYINT NOT NULL DEFAULT 1,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id), KEY idx_user_expire (user_id, expire_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户黑名单';

-- ------------------------------------------------------------
-- 8. 候补队列（12/15 新增）
--    Redis waitlist:{scheduleId} ZSet 负责排队顺序（member=userId, score=入队时间）；
--    本表负责 waitlistId、状态与通知时间留痕。
--    active_flag: 1 有效（WAITING/NOTIFIED）；FULFILLED/CANCELLED 置 NULL
--    唯一索引对 NULL 不生效，所以同一用户同一号源最多一条有效候补，结束后可重新排队
-- ------------------------------------------------------------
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

-- ------------------------------------------------------------
-- 9. 爽约记录（12/16 新增）
--    由管理端爽约标记接口写入；uk_order_no 保证同一挂号单只记一次
--    operator_id 为 NULL 表示系统自动判定；管理端手动标记记录管理员 ID
-- ------------------------------------------------------------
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

-- ------------------------------------------------------------
-- 10. 库存对账审计记录（12/19 新增）
--    仅异常/修复时写入；正常一致不写
--    db_available 为 total_slots - count(active_flag=1) 重算的基准
-- ------------------------------------------------------------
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


