-- 演示库只读查询。01 建表、02 造数后执行。
-- 医生 doctor1 今日已收款待就诊单，可直接演示医生确认。
SELECT r.reg_id, p.patient_name, s.work_date, s.period, c.amount
FROM public.registration AS r
JOIN public.patient AS p ON p.patient_id = r.patient_id
JOIN public.slot AS sl ON sl.slot_id = r.slot_id
JOIN public.schedule AS s ON s.schedule_id = sl.schedule_id
JOIN public.sys_user AS u ON u.doctor_id = s.doctor_id AND u.username = 'doctor1'
JOIN public.charge AS c ON c.reg_id = r.reg_id
WHERE s.work_date = CURRENT_DATE AND s.status = '正常'
  AND r.status = '已挂号' AND c.status = '已收费'
ORDER BY r.reg_id
LIMIT 3;

-- doctor1 明天可挂的号，用于挂号、收费、退号、重挂。
SELECT s.schedule_id, d.dept_name, s.work_date, s.period, sl.seq_no
FROM public.schedule AS s
JOIN public.dept AS d ON d.dept_id = s.dept_id
JOIN public.slot AS sl ON sl.schedule_id = s.schedule_id
JOIN public.sys_user AS u ON u.doctor_id = s.doctor_id AND u.username = 'doctor1'
WHERE s.work_date = CURRENT_DATE + 1 AND s.status = '正常' AND sl.status = '可挂'
ORDER BY sl.seq_no
LIMIT 3;

-- 停诊待退单，选已收费的单据可演示同步退费。
SELECT r.reg_id, p.patient_name, d.doctor_name, s.work_date, c.amount
FROM public.registration AS r
JOIN public.patient AS p ON p.patient_id = r.patient_id
JOIN public.slot AS sl ON sl.slot_id = r.slot_id
JOIN public.schedule AS s ON s.schedule_id = sl.schedule_id
JOIN public.doctor AS d ON d.doctor_id = s.doctor_id
JOIN public.charge AS c ON c.reg_id = r.reg_id
WHERE s.work_date >= CURRENT_DATE AND s.status = '停诊'
  AND r.status = '已挂号' AND c.status = '已收费'
ORDER BY s.work_date, r.reg_id
LIMIT 3;
