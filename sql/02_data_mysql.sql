-- 医院挂号系统 MySQL 8.4 隔离测试库初始化脚本（仅用于全新独立库，勿在共享库执行）
SET NAMES utf8mb4;
START TRANSACTION;

INSERT INTO dept (dept_name, dept_phone, location) VALUES
('内科', '010-55550001', '门诊楼一层'),
('外科', '010-55550002', '门诊楼一层'),
('儿科', '010-55550003', '门诊楼一层'),
('妇科', '010-55550004', '门诊楼二层'),
('眼科', '010-55550005', '门诊楼二层'),
('耳鼻喉科', '010-55550006', '门诊楼二层'),
('口腔科', '010-55550007', '门诊楼三层'),
('皮肤科', '010-55550008', '门诊楼三层'),
('骨科', '010-55550009', '门诊楼三层'),
('康复医学科', '010-55550010', '门诊楼四层');

INSERT INTO doctor (doctor_name, dept_id, title, reg_fee)
SELECT s.doctor_name, d.dept_id,
       CASE s.lvl WHEN 1 THEN '主任医师' WHEN 2 THEN '副主任医师' WHEN 3 THEN '主治医师' ELSE '住院医师' END,
       CASE s.lvl WHEN 1 THEN 50.00 WHEN 2 THEN 35.00 WHEN 3 THEN 20.00 ELSE 10.00 END
FROM (
    SELECT '内科' AS dept_name, '张明远' AS doctor_name, 1 AS lvl UNION ALL
    SELECT '内科', '王思宁', 2 UNION ALL SELECT '内科', '李文博', 3 UNION ALL SELECT '内科', '赵雨桐', 4 UNION ALL
    SELECT '外科', '陈立新', 1 UNION ALL SELECT '外科', '周海峰', 2 UNION ALL SELECT '外科', '孙嘉怡', 3 UNION ALL SELECT '外科', '吴子墨', 4 UNION ALL
    SELECT '儿科', '郑雪梅', 1 UNION ALL SELECT '儿科', '何晓燕', 2 UNION ALL SELECT '儿科', '林若曦', 3 UNION ALL SELECT '儿科', '高宇轩', 4 UNION ALL
    SELECT '妇科', '许静芳', 1 UNION ALL SELECT '妇科', '胡慧敏', 2 UNION ALL SELECT '妇科', '罗佳琪', 3 UNION ALL SELECT '妇科', '梁婉清', 4 UNION ALL
    SELECT '眼科', '宋启航', 1 UNION ALL SELECT '眼科', '蒋美玲', 2 UNION ALL SELECT '眼科', '谢书涵', 3 UNION ALL SELECT '眼科', '唐语晨', 4 UNION ALL
    SELECT '耳鼻喉科', '冯志平', 1 UNION ALL SELECT '耳鼻喉科', '邓雅琴', 2 UNION ALL SELECT '耳鼻喉科', '韩佳宁', 3 UNION ALL SELECT '耳鼻喉科', '马亦辰', 4 UNION ALL
    SELECT '口腔科', '曹建华', 1 UNION ALL SELECT '口腔科', '曾丽娟', 2 UNION ALL SELECT '口腔科', '彭思源', 3 UNION ALL SELECT '口腔科', '萧子瑜', 4 UNION ALL
    SELECT '皮肤科', '程文娟', 1 UNION ALL SELECT '皮肤科', '袁敏华', 2 UNION ALL SELECT '皮肤科', '潘雨薇', 3 UNION ALL SELECT '皮肤科', '田宇辰', 4 UNION ALL
    SELECT '骨科', '杜志强', 1 UNION ALL SELECT '骨科', '叶振宇', 2 UNION ALL SELECT '骨科', '苏俊杰', 3 UNION ALL SELECT '骨科', '魏嘉树', 4 UNION ALL
    SELECT '康复医学科', '沈安康', 1 UNION ALL SELECT '康复医学科', '吕清和', 2 UNION ALL SELECT '康复医学科', '戴嘉乐', 3 UNION ALL SELECT '康复医学科', '顾星辰', 4
) s
JOIN dept d ON d.dept_name = s.dept_name
ORDER BY d.dept_id, s.lvl;

INSERT INTO sys_user (username, pwd_hash, role, doctor_id)
SELECT seed.username,
       '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92',
       seed.role,
       d.doctor_id
FROM (
    SELECT 'admin' AS username, '管理员' AS role, NULL AS doctor_name UNION ALL
    SELECT 'guahao', '挂号员', NULL UNION ALL
    SELECT 'guahao2', '挂号员', NULL UNION ALL
    SELECT 'doctor1', '医生', '张明远'
) seed
LEFT JOIN doctor d ON d.doctor_name = seed.doctor_name;

INSERT INTO patient (patient_name, gender, birth_date, id_card, phone, address, create_time)
WITH RECURSIVE seq(n) AS (
    SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 300
)
SELECT
    ELT(1 + MOD(n - 1, 10), '张伟','王芳','李娜','刘洋','陈强','杨静','赵磊','黄敏','周杰','吴燕'),
    CASE WHEN MOD(n, 2) = 0 THEN '女' ELSE '男' END,
    DATE_ADD('1950-01-01', INTERVAL n * 83 DAY),
    CONCAT('DEMO', LPAD(n, 6, '0')),
    CONCAT('000', LPAD(n, 8, '0')),
    CONCAT('示例社区', 1 + MOD(n - 1, 10), '号楼'),
    DATE_SUB(CURRENT_DATE(), INTERVAL 30 DAY)
FROM seq;

COMMIT;
