-- 现有 1.1 库一次性升级。停止旧客户端并备份后执行。
BEGIN;

ALTER TABLE public.schedule ADD COLUMN dept_id INT;
-- 旧库未记录历史科室。以升级时医生所属科室作为旧排班起始值。
UPDATE public.schedule AS s SET dept_id = d.dept_id
FROM public.doctor AS d WHERE d.doctor_id = s.doctor_id;
ALTER TABLE public.schedule ALTER COLUMN dept_id SET NOT NULL;
ALTER TABLE public.schedule ADD CONSTRAINT fk_schedule_snapshot_dept
    FOREIGN KEY (dept_id) REFERENCES public.dept (dept_id) ON DELETE RESTRICT;
CREATE INDEX idx_schedule_dept_date ON public.schedule (dept_id, work_date);

-- 旧单的原价、改价原因和退号办理人保持未知。
ALTER TABLE public.registration ADD COLUMN refund_operator_id INT;
ALTER TABLE public.registration ADD COLUMN base_reg_fee NUMERIC(8,2);
ALTER TABLE public.registration ADD COLUMN fee_adjust_reason VARCHAR(200);
ALTER TABLE public.registration ADD CONSTRAINT fk_registration_refund_operator
    FOREIGN KEY (refund_operator_id) REFERENCES public.sys_user (user_id);
ALTER TABLE public.registration ADD CONSTRAINT ck_registration_fee_audit CHECK (
    (fee_adjust_reason IS NULL AND (base_reg_fee IS NULL OR base_reg_fee = reg_fee))
    OR (fee_adjust_reason IS NOT NULL AND base_reg_fee IS NOT NULL AND base_reg_fee <> reg_fee)
);

COMMIT;
