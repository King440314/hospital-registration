USE hospital;

-- 密码统一 123456，MD5 = e10adc3949ba59abbe56e057f20f883e（仅 demo，生产用 BCrypt）
INSERT INTO sys_user (phone, password, role)
VALUES ('13800138000', 'e10adc3949ba59abbe56e057f20f883e', 'PATIENT')
    ON DUPLICATE KEY UPDATE password = VALUES(password);

INSERT INTO sys_user (phone, password, role)
VALUES ('13900139000', 'e10adc3949ba59abbe56e057f20f883e', 'ADMIN')
    ON DUPLICATE KEY UPDATE password = VALUES(password);