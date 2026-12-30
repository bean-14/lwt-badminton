-- ============================================================
-- 演示数据日期续期（2026-12-30 14:25 左右）
-- 背景：role 演示的 2026-12-30 09:00 预约已过期（自动变成 no_confirm），
--       学生端“可预约时段”也从 9 个减少到 7 个，导致固定日期演示与
--       role-web-smoke 的旧断言不再匹配。
-- 做法（幂等；不改 completed / 趋势 / 班课统计）：
--   1) 清理 student1 已过期的失效预约（no_confirm / cancelled / rejected）；
--   2) 新增 2027-01-05 09:00-11:00 演示馆 · 黄教练 的启用排课；
--   3) 为 student1 添加该时段的 pending 预约，恢复“待确认 + 已确认 + 3 已完成”的演示状态。
-- 结果：student1 可预约时段 8 个（黄教练 3 个：12-31、01-02、01-05）；
--       我的预约 5 条（pending 1 + confirmed 1 + completed 3）；
--       completed 64 / 班课 24 / 7889 分钟不变；coach1 预约仍 11 条（黄教练新增 1 条 pending）。
-- 注意：演示日期为固定日期；跨天运行后如陈旧，可按同样思路续期（见 review/test-data-2026-12-29.md §8）。
-- ============================================================

-- 1) 清理 student1 已过期的失效预约（仅清理不再有效的演示记录）
DELETE b
FROM booking b
WHERE b.student_id = 4
  AND b.status IN ('no_confirm', 'cancelled', 'rejected')
  AND (
      b.schedule_date < CURDATE()
      OR (b.schedule_date = CURDATE() AND b.end_time <= CURTIME())
  );

-- 2) 2027-01-05 09:00-11:00 演示馆 · 黄教练（coach_id=7）启用排课
INSERT INTO coach_schedule (coach_id, venue_id, schedule_date, start_time, end_time, status, create_time)
SELECT 7, 6, DATE '2027-01-05', TIME '09:00:00', TIME '11:00:00', 1, NOW()
WHERE NOT EXISTS (
    SELECT 1 FROM coach_schedule cs
    WHERE cs.coach_id = 7 AND cs.venue_id = 6 AND cs.schedule_date = DATE '2027-01-05'
      AND cs.start_time = TIME '09:00:00' AND cs.end_time = TIME '11:00:00'
);

-- 3) student1（id=4）预约该时段 pending（报名时间当前时间）
INSERT INTO booking (student_id, coach_id, venue_id, schedule_date, start_time, end_time, status, create_time, confirm_time)
SELECT 4, 7, 6, DATE '2027-01-05', TIME '09:00:00', TIME '11:00:00', 'pending', NOW(), NULL
WHERE NOT EXISTS (
    SELECT 1 FROM booking b
    WHERE b.student_id = 4 AND b.coach_id = 7 AND b.schedule_date = DATE '2027-01-05'
      AND b.start_time = TIME '09:00:00' AND b.end_time = TIME '11:00:00'
      AND b.status IN ('pending', 'confirmed', 'leave_pending', 'completed')
);

-- 4) 2027-01-06 14:00-16:00 练习场B · 林教练（coach_id=8）启用排课（无预约，供“可预约时段”长期演示）
--    这样即使今天 14:00-15:30 的时段过期，学生端仍有 ≥8 个可预约时段。
INSERT INTO coach_schedule (coach_id, venue_id, schedule_date, start_time, end_time, status, create_time)
SELECT 8, 7, DATE '2027-01-06', TIME '14:00:00', TIME '16:00:00', 1, NOW()
WHERE NOT EXISTS (
    SELECT 1 FROM coach_schedule cs
    WHERE cs.coach_id = 8 AND cs.venue_id = 7 AND cs.schedule_date = DATE '2027-01-06'
      AND cs.start_time = TIME '14:00:00' AND cs.end_time = TIME '16:00:00'
);
