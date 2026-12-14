-- 仅用于已导入 02_data.sql 的 v1.2 教学演示库。按数据库当天补三天排班。
-- 仅为本次新增的排班建号、造单；已有排班（包括停诊、已退号）保持不变。
BEGIN;

CREATE TEMP TABLE demo_new_shifts AS
WITH doctors AS (
    SELECT d.doctor_id, d.dept_id,
           ROW_NUMBER() OVER (PARTITION BY d.dept_id ORDER BY d.doctor_id) AS pos
    FROM public.doctor d JOIN public.dept dept ON dept.dept_id = d.dept_id
    WHERE d.status = '在职' AND dept.status = '启用'
), shifts AS (
    SELECT doctor_id, dept_id, CURRENT_DATE + day_no AS work_date,
           CASE WHEN pos = 1 THEN '上午' ELSE '下午' END AS period,
           CASE WHEN pos = 2 AND day_no = 1 AND dept_id = (SELECT MAX(dept_id) FROM doctors)
                THEN '停诊' ELSE '正常' END AS status
    FROM doctors CROSS JOIN generate_series(0, 2) AS days(day_no)
    WHERE pos <= 2
)
SELECT x.* FROM shifts x
WHERE NOT EXISTS (
    SELECT 1 FROM public.schedule s
    WHERE s.doctor_id = x.doctor_id AND s.work_date = x.work_date AND s.period = x.period
);

INSERT INTO public.schedule (doctor_id, dept_id, work_date, period, slot_total, status)
SELECT doctor_id, dept_id, work_date, period, 30, status
FROM demo_new_shifts ORDER BY work_date, doctor_id;

INSERT INTO public.slot (schedule_id, seq_no, status)
SELECT s.schedule_id, g.n,
       CASE WHEN s.status = '停诊' THEN '停用' ELSE '可挂' END
FROM public.schedule s JOIN demo_new_shifts x USING (doctor_id, work_date, period)
CROSS JOIN generate_series(1, 30) AS g(n)
ORDER BY s.schedule_id, g.n;

-- 只使用示例患者。1、2 号已收款，3 号待收费，4 号演示退号重挂。
WITH samples AS (
    SELECT sl.slot_id, sl.seq_no, d.title, d.reg_fee, s.status AS shift_status,
           ROW_NUMBER() OVER (ORDER BY s.schedule_id, sl.seq_no) AS sample_no,
           LEAST(CURRENT_TIMESTAMP, s.work_date + INTERVAL '9 hours') AS booked_at
    FROM public.schedule s JOIN demo_new_shifts x USING (doctor_id, work_date, period)
    JOIN public.slot sl ON sl.schedule_id = s.schedule_id
    JOIN public.doctor d ON d.doctor_id = s.doctor_id
    WHERE sl.seq_no <= 4
), patients AS (
    SELECT patient_id, ROW_NUMBER() OVER (ORDER BY patient_id) AS patient_no
    FROM public.patient WHERE id_card LIKE 'DEMO%'
)
INSERT INTO public.registration
    (patient_id, slot_id, reg_time, reg_type, reg_fee, base_reg_fee, operator_id,
     status, refund_time, refund_reason, refund_operator_id)
SELECT p.patient_id, a.slot_id, a.booked_at,
       CASE WHEN a.title IN ('主任医师', '副主任医师') THEN '专家' ELSE '普通' END,
       a.reg_fee, a.reg_fee, u.user_id,
       CASE WHEN a.seq_no = 4 THEN '已退号' ELSE '已挂号' END,
       CASE WHEN a.seq_no = 4 THEN CURRENT_TIMESTAMP END,
       CASE WHEN a.seq_no = 4 THEN '行程调整' END,
       CASE WHEN a.seq_no = 4 THEN u.user_id END
FROM samples a JOIN patients p ON p.patient_no = a.sample_no
JOIN public.sys_user u ON u.username = 'guahao' AND u.status = '启用'
WHERE a.seq_no <> 4 OR a.shift_status = '正常'
ORDER BY a.sample_no;

UPDATE public.slot sl SET status = '已挂'
FROM public.registration r, public.schedule s, demo_new_shifts x
WHERE sl.slot_id = r.slot_id AND r.status = '已挂号' AND sl.schedule_id = s.schedule_id
  AND s.doctor_id = x.doctor_id AND s.work_date = x.work_date AND s.period = x.period;

INSERT INTO public.charge (reg_id, amount, pay_method, pay_time, refund_time, status, operator_id)
SELECT r.reg_id, r.reg_fee,
       CASE sl.seq_no WHEN 1 THEN '现金' WHEN 2 THEN '微信' ELSE '支付宝' END,
       r.reg_time, r.refund_time,
       CASE WHEN r.status = '已退号' THEN '已退费' ELSE '已收费' END, r.operator_id
FROM public.schedule s JOIN demo_new_shifts x USING (doctor_id, work_date, period)
JOIN public.slot sl ON sl.schedule_id = s.schedule_id
JOIN public.registration r ON r.slot_id = sl.slot_id
WHERE sl.seq_no <> 3 ORDER BY r.reg_id;

DROP TABLE pg_temp.demo_new_shifts;
COMMIT;
