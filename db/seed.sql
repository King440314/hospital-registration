USE hospital;

-- 密码统一 123456，MD5 = e10adc3949ba59abbe56e057f20f883e（仅 demo，生产用 BCrypt）
INSERT INTO sys_user (phone, password, role)
VALUES ('13800138000', 'e10adc3949ba59abbe56e057f20f883e', 'PATIENT')
    ON DUPLICATE KEY UPDATE password = VALUES(password);

INSERT INTO sys_user (phone, password, role)
VALUES ('13900139000', 'e10adc3949ba59abbe56e057f20f883e', 'ADMIN')
    ON DUPLICATE KEY UPDATE password = VALUES(password);

-- ------------------------------------------------------------
-- 黑名单测试数据（12/08 prepare 自测用）
-- 作用：黑名单用例
-- 可重复执行：已有生效记录则跳过。
-- ------------------------------------------------------------
-- 1) 新账号（密码同样是 123456）
INSERT INTO hospital.sys_user (phone, password, role)
VALUES ('13700137000', 'e10adc3949ba59abbe56e057f20f883e', 'PATIENT')
ON DUPLICATE KEY UPDATE password = VALUES(password);

-- 2) 实名档案 + 标记已实名（prepare 会先校验实名，没实名就轮不到黑名单）
INSERT INTO hospital.patient_profile (user_id, real_name, id_card)
SELECT id, '李四', '110101199002022345' FROM hospital.sys_user WHERE phone = '13700137000'
ON DUPLICATE KEY UPDATE real_name = VALUES(real_name);
UPDATE hospital.sys_user SET real_name_verified = 1 WHERE phone = '13700137000';

-- 3) 拉黑
INSERT INTO hospital.blacklist (user_id, reason, expire_time)
SELECT u.id, 'NO_SHOW_3_TIMES', DATE_ADD(NOW(), INTERVAL 90 DAY)
FROM hospital.sys_user u
WHERE u.phone = '13700137000'
  AND NOT EXISTS (SELECT 1 FROM hospital.blacklist b WHERE b.user_id = u.id AND b.status = 1);