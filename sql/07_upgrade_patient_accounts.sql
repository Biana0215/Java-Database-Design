-- openGauss，已有 v1.2 数据库只执行一次。保留全部业务数据和原有代办账号。
-- 请先确认连接的是 hospital。不得用 01/02 代替增量升级。
BEGIN;
ALTER TABLE public.sys_user ADD COLUMN patient_id INT REFERENCES public.patient(patient_id);
ALTER TABLE public.sys_user ADD CONSTRAINT uq_user_patient UNIQUE (patient_id);
ALTER TABLE public.sys_user DROP CONSTRAINT sys_user_role_check;
ALTER TABLE public.sys_user ADD CONSTRAINT sys_user_role_check CHECK (role IN ('挂号员', '医生', '管理员', '患者'));
ALTER TABLE public.sys_user ADD CONSTRAINT ck_user_patient CHECK (
    (role = '患者' AND patient_id IS NOT NULL AND doctor_id IS NULL)
    OR (role <> '患者' AND patient_id IS NULL));
COMMIT;
