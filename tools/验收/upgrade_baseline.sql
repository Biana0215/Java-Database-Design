-- 1.0、1.1 和 1.2 都可执行。分别保存升级前后结果，预期相同。
SELECT 'dept' AS table_name, COUNT(*) AS rows, 0 AS amount FROM public.dept
UNION ALL SELECT 'doctor', COUNT(*), 0 FROM public.doctor
UNION ALL SELECT 'patient', COUNT(*), 0 FROM public.patient
UNION ALL SELECT 'schedule', COUNT(*), 0 FROM public.schedule
UNION ALL SELECT 'slot', COUNT(*), 0 FROM public.slot
UNION ALL SELECT 'registration', COUNT(*), COALESCE(SUM(reg_fee), 0) FROM public.registration
UNION ALL SELECT 'charge', COUNT(*), COALESCE(SUM(amount), 0) FROM public.charge
UNION ALL SELECT 'sys_user', COUNT(*), 0 FROM public.sys_user;
