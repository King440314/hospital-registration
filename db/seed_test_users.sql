-- ============================================================
-- 并发测试用患者账号（100 个）
-- 用途：12/10 100 并发自测、12/13 Gate 1（100 并发抢 30 个号）的兵源
--
-- 账号规则：1310000 + 0001~0100，密码同为 123456（MD5 见下），已实名、不在黑名单
-- 身份证：11010119900101 + 0001~0100（18 位，唯一）
--
-- 可重复执行：sys_user 按 uk_phone 去重，patient_profile 按 uk_user 去重。
-- 用法：cmd /c "...mysql.exe" -uroot --default-character-set=utf8mb4 hospital < db/seed_test_users.sql
-- ============================================================
USE hospital;

INSERT INTO sys_user (phone, password, role, real_name_verified)
WITH RECURSIVE seq(n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 100
)
SELECT CONCAT('1310000', LPAD(n, 4, '0')),
       'e10adc3949ba59abbe56e057f20f883e',
       'PATIENT',
       1
FROM seq
ON DUPLICATE KEY UPDATE password = VALUES(password), real_name_verified = 1;

INSERT INTO patient_profile (user_id, real_name, id_card)
SELECT u.id,
       CONCAT('测试', LPAD(ROW_NUMBER() OVER (ORDER BY u.id), 2, '0')),
       CONCAT('11010119900101', LPAD(ROW_NUMBER() OVER (ORDER BY u.id), 4, '0'))
FROM sys_user u
WHERE u.phone LIKE '1310000%'
ON DUPLICATE KEY UPDATE real_name = VALUES(real_name);

SELECT COUNT(*) AS test_users FROM sys_user WHERE phone LIKE '1310000%';
