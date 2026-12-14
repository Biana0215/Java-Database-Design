-- 现有 1.0 库一次性升级。请在应用退出后执行，保留业务数据。
BEGIN;
UPDATE public.registration SET status = '已挂号' WHERE status IS NULL;
ALTER TABLE public.registration ALTER COLUMN status SET NOT NULL;
CREATE UNIQUE INDEX uq_registration_active_slot ON public.registration (slot_id)
    WHERE status IN ('已挂号', '已就诊');
CREATE INDEX idx_reg_slot ON public.registration (slot_id);
ALTER TABLE public.registration DROP CONSTRAINT registration_slot_id_key;

-- 修复旧版本在停诊后退号时留下的可挂号源。
UPDATE public.slot
SET status = '停用'
WHERE status = '可挂' AND schedule_id IN (
    SELECT schedule_id FROM public.schedule WHERE status = '停诊'
);
COMMIT;
