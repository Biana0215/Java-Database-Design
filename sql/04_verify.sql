-- 在目标库执行只读核对。各项异常数均应为 0。
SELECT '同一号源有多张有效单' AS check_name, COUNT(*) AS failures
FROM (
    SELECT slot_id FROM public.registration
    WHERE status IN ('已挂号', '已就诊')
    GROUP BY slot_id HAVING COUNT(*) > 1
) AS duplicates
UNION ALL
SELECT '号源与有效挂号状态不一致', COUNT(*)
FROM public.slot AS sl
WHERE (sl.status = '已挂' AND NOT EXISTS (
           SELECT 1 FROM public.registration AS r
           WHERE r.slot_id = sl.slot_id AND r.status IN ('已挂号', '已就诊')
       ))
   OR (sl.status <> '已挂' AND EXISTS (
           SELECT 1 FROM public.registration AS r
           WHERE r.slot_id = sl.slot_id AND r.status IN ('已挂号', '已就诊')
       ))
UNION ALL
SELECT '停诊排班含可挂号源', COUNT(*)
FROM public.slot AS sl
JOIN public.schedule AS s ON s.schedule_id = sl.schedule_id
WHERE s.status = '停诊' AND sl.status = '可挂'
UNION ALL
SELECT '已退号且仍已收费或退款缺少时间', COUNT(*)
FROM public.charge AS c
JOIN public.registration AS r ON r.reg_id = c.reg_id
WHERE (r.status = '已退号' AND c.status = '已收费')
   OR (c.status = '已退费' AND c.refund_time IS NULL);
