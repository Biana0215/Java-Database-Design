-- 医院挂号系统 MySQL 8.4 建表脚本（与云端 MySQL 8.4.13 结构完全一致）
-- 警告：仅用于全新独立演示库或隔离测试库（如 hospital_acceptance），严禁在团队共享库执行！

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

DROP TABLE IF EXISTS charge;
DROP TABLE IF EXISTS registration;
DROP TABLE IF EXISTS slot;
DROP TABLE IF EXISTS schedule;
DROP TABLE IF EXISTS sys_user;
DROP TABLE IF EXISTS patient;
DROP TABLE IF EXISTS doctor;
DROP TABLE IF EXISTS dept;

SET FOREIGN_KEY_CHECKS = 1;

CREATE TABLE dept (
    dept_id INT NOT NULL AUTO_INCREMENT,
    dept_name VARCHAR(60) COLLATE utf8mb4_bin NOT NULL,
    dept_phone VARCHAR(20) COLLATE utf8mb4_bin DEFAULT NULL,
    location VARCHAR(100) COLLATE utf8mb4_bin DEFAULT NULL,
    status VARCHAR(20) COLLATE utf8mb4_bin NOT NULL DEFAULT '启用',
    PRIMARY KEY (dept_id),
    UNIQUE KEY dept_name (dept_name),
    CONSTRAINT dept_chk_1 CHECK (status IN ('启用', '停用'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE doctor (
    doctor_id INT NOT NULL AUTO_INCREMENT,
    doctor_name VARCHAR(60) COLLATE utf8mb4_bin NOT NULL,
    dept_id INT NOT NULL,
    title VARCHAR(60) COLLATE utf8mb4_bin NOT NULL,
    reg_fee DECIMAL(8,2) NOT NULL,
    phone VARCHAR(20) COLLATE utf8mb4_bin DEFAULT NULL,
    status VARCHAR(20) COLLATE utf8mb4_bin NOT NULL DEFAULT '在职',
    PRIMARY KEY (doctor_id),
    KEY dept_id (dept_id),
    CONSTRAINT doctor_ibfk_1 FOREIGN KEY (dept_id) REFERENCES dept (dept_id) ON DELETE RESTRICT,
    CONSTRAINT doctor_chk_1 CHECK (title IN ('主任医师', '副主任医师', '主治医师', '住院医师')),
    CONSTRAINT doctor_chk_2 CHECK (reg_fee > 0),
    CONSTRAINT doctor_chk_3 CHECK (status IN ('在职', '离职'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE patient (
    patient_id INT NOT NULL AUTO_INCREMENT,
    patient_name VARCHAR(60) COLLATE utf8mb4_bin NOT NULL,
    gender VARCHAR(10) COLLATE utf8mb4_bin DEFAULT NULL,
    birth_date DATE DEFAULT NULL,
    id_card VARCHAR(30) COLLATE utf8mb4_bin DEFAULT NULL,
    phone VARCHAR(20) COLLATE utf8mb4_bin DEFAULT NULL,
    address VARCHAR(200) COLLATE utf8mb4_bin DEFAULT NULL,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (patient_id),
    UNIQUE KEY id_card (id_card),
    CONSTRAINT patient_chk_1 CHECK (gender IN ('男', '女'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE schedule (
    schedule_id INT NOT NULL AUTO_INCREMENT,
    doctor_id INT NOT NULL,
    dept_id INT NOT NULL,
    work_date DATE NOT NULL,
    period VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    slot_total INT NOT NULL,
    status VARCHAR(20) COLLATE utf8mb4_bin DEFAULT '正常',
    PRIMARY KEY (schedule_id),
    UNIQUE KEY uq_schedule_doctor_date_period (doctor_id, work_date, period),
    KEY idx_schedule_dept_date (dept_id, work_date),
    CONSTRAINT schedule_ibfk_1 FOREIGN KEY (doctor_id) REFERENCES doctor (doctor_id) ON DELETE RESTRICT,
    CONSTRAINT schedule_ibfk_2 FOREIGN KEY (dept_id) REFERENCES dept (dept_id) ON DELETE RESTRICT,
    CONSTRAINT schedule_chk_1 CHECK (period IN ('上午', '下午')),
    CONSTRAINT schedule_chk_2 CHECK (slot_total > 0),
    CONSTRAINT schedule_chk_3 CHECK (status IN ('正常', '停诊'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE slot (
    slot_id INT NOT NULL AUTO_INCREMENT,
    schedule_id INT NOT NULL,
    seq_no INT NOT NULL,
    status VARCHAR(20) COLLATE utf8mb4_bin DEFAULT '可挂',
    PRIMARY KEY (slot_id),
    UNIQUE KEY uq_slot_schedule_seq (schedule_id, seq_no),
    KEY idx_slot_schedule_status (schedule_id, status),
    CONSTRAINT slot_ibfk_1 FOREIGN KEY (schedule_id) REFERENCES schedule (schedule_id) ON DELETE RESTRICT,
    CONSTRAINT slot_chk_1 CHECK (seq_no > 0),
    CONSTRAINT slot_chk_2 CHECK (status IN ('可挂', '已挂', '停用'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE sys_user (
    user_id INT NOT NULL AUTO_INCREMENT,
    username VARCHAR(30) COLLATE utf8mb4_bin NOT NULL,
    pwd_hash VARCHAR(100) COLLATE utf8mb4_bin NOT NULL,
    role VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    doctor_id INT DEFAULT NULL,
    patient_id INT DEFAULT NULL,
    status VARCHAR(20) COLLATE utf8mb4_bin DEFAULT '启用',
    PRIMARY KEY (user_id),
    UNIQUE KEY username (username),
    KEY doctor_id (doctor_id),
    UNIQUE KEY uq_user_patient (patient_id),
    CONSTRAINT fk_user_patient FOREIGN KEY (patient_id) REFERENCES patient (patient_id),
    CONSTRAINT ck_user_patient CHECK ((role = '患者' AND patient_id IS NOT NULL AND doctor_id IS NULL) OR (role <> '患者' AND patient_id IS NULL)),
    CONSTRAINT sys_user_ibfk_1 FOREIGN KEY (doctor_id) REFERENCES doctor (doctor_id),
    CONSTRAINT sys_user_chk_1 CHECK (role IN ('挂号员', '医生', '管理员', '患者')),
    CONSTRAINT sys_user_chk_2 CHECK (status IN ('启用', '停用'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE registration (
    reg_id INT NOT NULL AUTO_INCREMENT,
    patient_id INT NOT NULL,
    slot_id INT NOT NULL,
    reg_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    reg_type VARCHAR(20) COLLATE utf8mb4_bin NOT NULL,
    reg_fee DECIMAL(8,2) NOT NULL,
    status VARCHAR(20) COLLATE utf8mb4_bin NOT NULL DEFAULT '已挂号',
    operator_id INT DEFAULT NULL,
    refund_time DATETIME DEFAULT NULL,
    refund_reason VARCHAR(200) COLLATE utf8mb4_bin DEFAULT NULL,
    refund_operator_id INT DEFAULT NULL,
    base_reg_fee DECIMAL(8,2) DEFAULT NULL,
    fee_adjust_reason VARCHAR(200) COLLATE utf8mb4_bin DEFAULT NULL,
    active_slot INT GENERATED ALWAYS AS (CASE WHEN status IN ('已挂号', '已就诊') THEN slot_id ELSE NULL END) STORED,
    PRIMARY KEY (reg_id),
    UNIQUE KEY uq_registration_active_slot (active_slot),
    KEY idx_reg_slot (slot_id),
    KEY idx_reg_patient (patient_id),
    KEY idx_reg_time (reg_time),
    KEY idx_reg_status (status),
    KEY fk_registration_operator (operator_id),
    KEY fk_registration_refund_operator (refund_operator_id),
    CONSTRAINT fk_registration_operator FOREIGN KEY (operator_id) REFERENCES sys_user (user_id),
    CONSTRAINT fk_registration_refund_operator FOREIGN KEY (refund_operator_id) REFERENCES sys_user (user_id),
    CONSTRAINT registration_ibfk_1 FOREIGN KEY (patient_id) REFERENCES patient (patient_id) ON DELETE RESTRICT,
    CONSTRAINT registration_ibfk_2 FOREIGN KEY (slot_id) REFERENCES slot (slot_id) ON DELETE RESTRICT,
    CONSTRAINT ck_registration_fee_audit CHECK (
        (fee_adjust_reason IS NULL AND (base_reg_fee IS NULL OR base_reg_fee = reg_fee))
        OR (fee_adjust_reason IS NOT NULL AND base_reg_fee IS NOT NULL AND base_reg_fee <> reg_fee)
    ),
    CONSTRAINT registration_chk_1 CHECK (reg_type IN ('普通', '专家')),
    CONSTRAINT registration_chk_2 CHECK (status IN ('已挂号', '已就诊', '已退号'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE charge (
    charge_id INT NOT NULL AUTO_INCREMENT,
    reg_id INT NOT NULL,
    amount DECIMAL(8,2) NOT NULL,
    pay_method VARCHAR(20) COLLATE utf8mb4_bin DEFAULT NULL,
    pay_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    refund_time DATETIME DEFAULT NULL,
    status VARCHAR(20) COLLATE utf8mb4_bin DEFAULT '已收费',
    operator_id INT DEFAULT NULL,
    PRIMARY KEY (charge_id),
    UNIQUE KEY reg_id (reg_id),
    KEY fk_charge_operator (operator_id),
    CONSTRAINT charge_ibfk_1 FOREIGN KEY (reg_id) REFERENCES registration (reg_id) ON DELETE RESTRICT,
    CONSTRAINT fk_charge_operator FOREIGN KEY (operator_id) REFERENCES sys_user (user_id),
    CONSTRAINT charge_chk_1 CHECK (amount >= 0),
    CONSTRAINT charge_chk_2 CHECK (pay_method IN ('现金', '微信', '支付宝', '银行卡')),
    CONSTRAINT charge_chk_3 CHECK (status IN ('已收费', '已退费'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
