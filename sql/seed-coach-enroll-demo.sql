-- ============================================================
-- 教练端“查看课程报名学生”演示数据（2026-12-29 晚）
-- 目的：让 coach1（Coach Wang）的 2027-01-04 09:00-11:00 演示馆排课
--       有 6 位报名学生（>5）：hover 前五 + 省略号，详情页展示全部 6 位。
-- 说明：
--   - 已存在 Student Chen（student2, id=5）的 pending 预约（seed-role-web-demo.sql）；
--   - 再追加 5 位学生（王小明/李小红/张小强/刘小芳/赵大宝，student3..student7），
--     报名时间设为 2026-12-28 09:00~09:04（早于 Student Chen 的 2026-12-29 10:40），
--     因此按报名先后排序：王小明、李小红、张小强、刘小芳、赵大宝 为前五，Student Chen 第 6（hover 省略）。
--   - 只写 booking（pending），不改课时、不影响已完成/趋势统计；
--   - 可重复执行（幂等）；不改旧数据。
-- ============================================================

-- 保底：确保 2027-01-04 09:00-11:00 演示馆的 Coach Wang 排课存在（与 seed-role-web-demo.sql 一致）
INSERT INTO coach_schedule (coach_id, venue_id, schedule_date, start_time, end_time, status, create_time)
SELECT 2, 6, DATE '2027-01-04', TIME '09:00:00', TIME '11:00:00', 1, NOW()
WHERE NOT EXISTS (
    SELECT 1 FROM coach_schedule cs
    WHERE cs.coach_id = 2 AND cs.venue_id = 6 AND cs.schedule_date = DATE '2027-01-04'
      AND cs.start_time = TIME '09:00:00' AND cs.end_time = TIME '11:00:00'
);

-- 5 位新报名学生（pending；报名时间依次 09:00 ~ 09:04）
INSERT INTO booking (student_id, coach_id, venue_id, schedule_date, start_time, end_time, status, create_time, confirm_time)
SELECT s.student_id, 2, 6, DATE '2027-01-04', TIME '09:00:00', TIME '11:00:00', 'pending', s.created_at, NULL
FROM (
    SELECT 9  AS student_id, TIMESTAMP(DATE '2026-12-28', TIME '09:00:00') AS created_at
    UNION ALL SELECT 10, TIMESTAMP(DATE '2026-12-28', TIME '09:01:00')
    UNION ALL SELECT 11, TIMESTAMP(DATE '2026-12-28', TIME '09:02:00')
    UNION ALL SELECT 12, TIMESTAMP(DATE '2026-12-28', TIME '09:03:00')
    UNION ALL SELECT 13, TIMESTAMP(DATE '2026-12-28', TIME '09:04:00')
) s
WHERE NOT EXISTS (
    SELECT 1 FROM booking b
    WHERE b.student_id = s.student_id
      AND b.coach_id = 2
      AND b.schedule_date = DATE '2027-01-04'
      AND b.start_time = TIME '09:00:00'
      AND b.end_time = TIME '11:00:00'
      AND b.status IN ('pending', 'confirmed', 'leave_pending', 'completed')
);
