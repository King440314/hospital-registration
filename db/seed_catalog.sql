-- ============================================================
-- 科室 / 医生 / 排班 造数脚本（开发环境）
-- 用法：mysql -u root -p --default-character-set=utf8mb4 < db/seed_catalog.sql
-- 可重复执行：科室/医生按主键 upsert，排班先删当天及以后的数据
-- ============================================================
SET NAMES utf8mb4;
USE hospital;

-- ------------------------------------------------------------
-- 1. 科室（5 个）
-- ------------------------------------------------------------
INSERT INTO department (id, name, parent_id, sort, status) VALUES
(1, '内科',   0, 1, 1),
(2, '外科',   0, 2, 1),
(3, '儿科',   0, 3, 1),
(4, '妇产科', 0, 4, 1),
(5, '眼科',   0, 5, 1)
ON DUPLICATE KEY UPDATE name = VALUES(name), sort = VALUES(sort), status = VALUES(status);

-- ------------------------------------------------------------
-- 2. 医生（20 个，每个科室 4 个）
-- ------------------------------------------------------------
INSERT INTO doctor (id, department_id, name, title, good_at, status) VALUES
(1,  1, '张建国', '主任医师',   '冠心病、高血压',       1),
(2,  1, '李明华', '副主任医师', '心律失常、房颤',       1),
(3,  1, '王丽',   '主治医师',   '糖尿病、甲状腺疾病',   1),
(4,  1, '赵强',   '主治医师',   '胃炎、消化性溃疡',     1),
(5,  2, '陈志远', '主任医师',   '胆囊结石、疝气',       1),
(6,  2, '刘洋',   '副主任医师', '骨折、关节镜',         1),
(7,  2, '孙浩',   '主治医师',   '阑尾炎、痔疮',         1),
(8,  2, '周敏',   '主治医师',   '乳腺疾病',             1),
(9,  3, '吴桂英', '主任医师',   '小儿肺炎、哮喘',       1),
(10, 3, '郑晓东', '副主任医师', '小儿腹泻、过敏',       1),
(11, 3, '冯雪',   '主治医师',   '新生儿黄疸',           1),
(12, 3, '何军',   '主治医师',   '小儿发热、手足口病',   1),
(13, 4, '许静',   '主任医师',   '高危妊娠、产前诊断',   1),
(14, 4, '邓丽',   '副主任医师', '妇科炎症、月经不调',   1),
(15, 4, '曹颖',   '主治医师',   '子宫肌瘤、卵巢囊肿',   1),
(16, 4, '彭勇',   '主治医师',   '不孕不育',             1),
(17, 5, '韩梅',   '主任医师',   '白内障、青光眼',       1),
(18, 5, '唐磊',   '副主任医师', '近视矫正、干眼症',     1),
(19, 5, '袁媛',   '主治医师',   '眼底病',               1),
(20, 5, '蒋涛',   '主治医师',   '斜视、弱视',           1)
ON DUPLICATE KEY UPDATE
    department_id = VALUES(department_id),
    name = VALUES(name),
    title = VALUES(title),
    good_at = VALUES(good_at),
    status = VALUES(status);

-- ------------------------------------------------------------
-- 3. 排班（明天起 30 天 × 20 医生 × 2 时段 = 1200 条）
--    每 4 个医生里有一个在第 5 天放满（FULL），用于测 onlyAvailable
-- ------------------------------------------------------------
DELETE FROM doctor_schedule WHERE work_date >= CURDATE();

INSERT INTO doctor_schedule
(doctor_id, department_id, work_date, period, reg_type,
 total_slots, available_slots, price, status, open_time, version)
SELECT d.id,
       d.department_id,
       DATE_ADD(CURDATE(), INTERVAL n.n DAY),
       p.period,
       rt.reg_type,
       rt.total_slots,
       CASE WHEN n.n = 5 AND d.id % 4 = 0 THEN 0 ELSE rt.total_slots END,
       rt.price,
       CASE WHEN n.n = 5 AND d.id % 4 = 0 THEN 'FULL' ELSE 'OPEN' END,
       TIMESTAMP(DATE_SUB(DATE_ADD(CURDATE(), INTERVAL n.n DAY), INTERVAL 7 DAY), '08:00:00'),
       0
FROM doctor d
CROSS JOIN (
    SELECT 1 AS n
    UNION ALL SELECT 2  UNION ALL SELECT 3  UNION ALL SELECT 4  UNION ALL SELECT 5
    UNION ALL SELECT 6  UNION ALL SELECT 7  UNION ALL SELECT 8  UNION ALL SELECT 9
    UNION ALL SELECT 10 UNION ALL SELECT 11 UNION ALL SELECT 12 UNION ALL SELECT 13
    UNION ALL SELECT 14 UNION ALL SELECT 15 UNION ALL SELECT 16 UNION ALL SELECT 17
    UNION ALL SELECT 18 UNION ALL SELECT 19 UNION ALL SELECT 20 UNION ALL SELECT 21
    UNION ALL SELECT 22 UNION ALL SELECT 23 UNION ALL SELECT 24 UNION ALL SELECT 25
    UNION ALL SELECT 26 UNION ALL SELECT 27 UNION ALL SELECT 28 UNION ALL SELECT 29
    UNION ALL SELECT 30
) n
CROSS JOIN (SELECT 'AM' AS period UNION ALL SELECT 'PM') p
JOIN (
    SELECT 'NORMAL' AS reg_type, 20 AS total_slots, 1000 AS price
    UNION ALL SELECT 'EXPERT', 15, 5000
    UNION ALL SELECT 'SPECIAL', 5, 10000
) rt ON rt.reg_type = CASE d.id % 3
                        WHEN 0 THEN 'EXPERT'
                        WHEN 1 THEN 'NORMAL'
                        ELSE 'SPECIAL'
                      END;

-- 核对：
-- SELECT COUNT(*) FROM department;        -- 5
-- SELECT COUNT(*) FROM doctor;            -- 20
-- SELECT COUNT(*) FROM doctor_schedule;   -- 1200（其中 10 条 FULL）
