-- MySQL 8.4，已有 v1.2 数据库只执行一次。保留全部业务数据。
-- MySQL DDL 自动提交。使用单条 ALTER 进行结构变更。
ALTER TABLE sys_user
    ADD COLUMN patient_id INT DEFAULT NULL,
    ADD CONSTRAINT uq_user_patient UNIQUE (patient_id),
    ADD CONSTRAINT fk_user_patient FOREIGN KEY (patient_id) REFERENCES patient(patient_id),
    DROP CHECK sys_user_chk_1,
    ADD CONSTRAINT sys_user_chk_1 CHECK (role IN ('挂号员', '医生', '管理员', '患者')),
    ADD CONSTRAINT ck_user_patient CHECK (
        (role = '患者' AND patient_id IS NOT NULL AND doctor_id IS NULL)
        OR (role <> '患者' AND patient_id IS NULL));
