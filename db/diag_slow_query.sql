-- ============================================================
-- 压测瓶颈定位：慢 SQL 明细 + SQL 聚合（12/22）
--
-- 前置（测试期间临时打开，结束后恢复）：
--   SET GLOBAL slow_query_log = ON;
--   SET GLOBAL long_query_time = 0.1;
--   SET GLOBAL log_output = 'TABLE';
-- 用法：
--   mysql -uroot -p --default-character-set=utf8mb4 < db/diag_slow_query.sql
-- ============================================================

-- 1. 本次采集窗口内最慢的 20 条（含锁等待时间 lock_time 与扫描/返回行数）
SELECT start_time,
       query_time,
       lock_time,
       rows_sent,
       rows_examined,
       LEFT(sql_text, 300) AS sql_text
FROM mysql.slow_log
ORDER BY query_time DESC
LIMIT 20;

-- 2. 按 SQL 模板聚合的 Top 15（反映高频 SQL 的总耗时）
SELECT LEFT(DIGEST_TEXT, 150) AS sql_text,
       COUNT_STAR AS execs,
       ROUND(SUM_TIMER_WAIT / 1e9, 1) AS total_ms,
       ROUND(AVG_TIMER_WAIT / 1e9, 1) AS avg_ms,
       ROUND(MAX_TIMER_WAIT / 1e9, 1) AS max_ms,
       SUM_ROWS_EXAMINED AS rows_examined
FROM performance_schema.events_statements_summary_by_digest
WHERE SCHEMA_NAME = 'hospital'
ORDER BY SUM_TIMER_WAIT DESC
LIMIT 15;
