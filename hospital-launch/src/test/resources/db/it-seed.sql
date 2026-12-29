USE hospital;
SET NAMES utf8mb4;

INSERT INTO sys_user (id, phone, password, role, real_name_verified) VALUES
(10001, '13800138000', 'e10adc3949ba59abbe56e057f20f883e', 'PATIENT', 1),
(10002, '13900139000', 'e10adc3949ba59abbe56e057f20f883e', 'ADMIN', 0);

INSERT INTO patient_profile (user_id, real_name, id_card)
VALUES (10001, '张三', '11010519491231002X');

INSERT INTO department (id, name, parent_id, sort, status)
VALUES (1, '内科', 0, 1, 1);

INSERT INTO doctor (id, department_id, name, title, good_at, status)
VALUES (1, 1, '测试医生', '主任医师', '集成测试', 1);

INSERT INTO doctor_schedule
(id, doctor_id, department_id, work_date, period, reg_type,
 total_slots, available_slots, price, status, open_time, version)
VALUES
(9001, 1, 1, DATE_ADD(CURDATE(), INTERVAL 1 DAY), 'AM', 'NORMAL',
 3, 3, 1000, 'OPEN', DATE_SUB(NOW(), INTERVAL 1 DAY), 0);
