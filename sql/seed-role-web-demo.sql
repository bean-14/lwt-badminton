-- 教练端 / 学生端 Web 页面演示数据（2026-12-29，仿小程序内容联调）
-- 1) 为 student1（Student Zhang）追加 3 个已完成历史班课（含 student2 的 2 条）→ 学生端“上课历史”有 3 条记录、可看统计/卡片；
-- 2) 追加 7 个未来可预约排课（启用）→ 学生端“可预约时段”有近期时段可选、可按教练筛选；
-- 3) 为 student1 追加 2 条预约（1 条待确认 12-30 09:00、1 条已确认 12-31 09:00）→ 学生端“我的预约”可演示取消/请假；教练黄教练“预约列表”可演示接收/拒绝；
-- 4) 追加 1 个时段班课模板 + 3 个开放报名时段 → 学生端“时段班课”可演示报名/取消（student1 属于“初级组”）。
-- 可重复执行：全部按业务键 NOT EXISTS 判重；不修改/不删除已有数据；不写 remaining_hours / 充值流水。
-- 用法：mysql -u root -p --default-character-set=utf8mb4 lwt_booking < sql/seed-role-web-demo.sql
-- 说明：时段班课报名截止时间为 2026-12-30 19:00 / 2027-01-01 09:00 / 2027-01-02 14:00；过期后 open 列表自然为空，属正常。

-- ============================================================
-- 1) 历史已完成班课（3 个班课 / 5 条 completed；student1 3 条、student2 2 条）
-- ============================================================
INSERT INTO coach_schedule (coach_id, venue_id, schedule_date, start_time, end_time, status, create_time)
SELECT s.coach_id, s.venue_id, s.schedule_date, s.start_time, s.end_time, 0,
       DATE_SUB(s.schedule_date, INTERVAL 7 DAY)
FROM (
    SELECT 8 AS coach_id, 7 AS venue_id, DATE '2026-12-27' AS schedule_date, TIME '10:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 7, 6, DATE '2026-12-21', TIME '18:00:00', TIME '19:30:00'
    UNION ALL SELECT 6, 8, DATE '2026-12-15', TIME '19:00:00', TIME '20:00:00'
) s
WHERE NOT EXISTS (
    SELECT 1 FROM coach_schedule cs
    WHERE cs.coach_id = s.coach_id AND cs.venue_id = s.venue_id
      AND cs.schedule_date = s.schedule_date AND cs.start_time = s.start_time AND cs.end_time = s.end_time
);

INSERT INTO booking (student_id, coach_id, venue_id, schedule_date, start_time, end_time, status, create_time, confirm_time)
SELECT b.student_id, b.coach_id, b.venue_id, b.schedule_date, b.start_time, b.end_time, 'completed',
       DATE_SUB(b.schedule_date, INTERVAL 3 DAY), DATE_SUB(b.schedule_date, INTERVAL 2 DAY)
FROM (
    SELECT 4 AS student_id, 8 AS coach_id, 7 AS venue_id, DATE '2026-12-27' AS schedule_date, TIME '10:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 5, 8, 7, DATE '2026-12-27', TIME '10:00:00', TIME '11:00:00'
    UNION ALL SELECT 4, 7, 6, DATE '2026-12-21', TIME '18:00:00', TIME '19:30:00'
    UNION ALL SELECT 4, 6, 8, DATE '2026-12-15', TIME '19:00:00', TIME '20:00:00'
    UNION ALL SELECT 5, 6, 8, DATE '2026-12-15', TIME '19:00:00', TIME '20:00:00'
) b
WHERE NOT EXISTS (
    SELECT 1 FROM booking x
    WHERE x.student_id = b.student_id AND x.coach_id = b.coach_id AND x.venue_id = b.venue_id
      AND x.schedule_date = b.schedule_date AND x.start_time = b.start_time AND x.end_time = b.end_time
      AND x.status = 'completed'
);

-- ============================================================
-- 2) 未来可预约排课（7 个，status=1 启用）
-- ============================================================
INSERT INTO coach_schedule (coach_id, venue_id, schedule_date, start_time, end_time, status, create_time)
SELECT s.coach_id, s.venue_id, s.schedule_date, s.start_time, s.end_time, 1, NOW()
FROM (
    SELECT 7 AS coach_id, 6 AS venue_id, DATE '2026-12-30' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 8, 7, DATE '2026-12-30', TIME '14:00:00', TIME '15:30:00'
    UNION ALL SELECT 7, 6, DATE '2026-12-31', TIME '09:00:00', TIME '11:00:00'
    UNION ALL SELECT 6, 6, DATE '2026-12-31', TIME '19:00:00', TIME '21:00:00'
    UNION ALL SELECT 7, 6, DATE '2027-01-02', TIME '09:00:00', TIME '11:00:00'
    UNION ALL SELECT 8, 7, DATE '2027-01-02', TIME '14:00:00', TIME '16:00:00'
    UNION ALL SELECT 6, 8, DATE '2027-01-03', TIME '09:00:00', TIME '11:00:00'
) s
WHERE NOT EXISTS (
    SELECT 1 FROM coach_schedule cs
    WHERE cs.coach_id = s.coach_id AND cs.venue_id = s.venue_id
      AND cs.schedule_date = s.schedule_date AND cs.start_time = s.start_time AND cs.end_time = s.end_time
);

-- ============================================================
-- 2.1) 教练 Coach Wang（coach1，默认教练账号）的待确认预约演示：
--      student2 预约 Coach Wang（coach_id=2）2027-01-04 09:00-11:00 场地 6 的排课 + pending 预约
-- ============================================================
INSERT INTO coach_schedule (coach_id, venue_id, schedule_date, start_time, end_time, status, create_time)
SELECT 2, 6, DATE '2027-01-04', TIME '09:00:00', TIME '11:00:00', 1, NOW()
WHERE NOT EXISTS (
    SELECT 1 FROM coach_schedule cs
    WHERE cs.coach_id = 2 AND cs.venue_id = 6 AND cs.schedule_date = DATE '2027-01-04'
      AND cs.start_time = TIME '09:00:00' AND cs.end_time = TIME '11:00:00'
);

INSERT INTO booking (student_id, coach_id, venue_id, schedule_date, start_time, end_time, status, create_time, confirm_time)
SELECT 5, 2, 6, DATE '2027-01-04', TIME '09:00:00', TIME '11:00:00', 'pending', TIMESTAMP(DATE '2026-12-29', TIME '10:40:00'), NULL
WHERE NOT EXISTS (
    SELECT 1 FROM booking x
    WHERE x.student_id = 5 AND x.coach_id = 2 AND x.venue_id = 6
      AND x.schedule_date = DATE '2027-01-04' AND x.start_time = TIME '09:00:00' AND x.end_time = TIME '11:00:00'
);

-- ============================================================
-- 3) student1 的预约：pending（12-30 09:00 黄教练）/ confirmed（12-31 09:00 黄教练）
-- ============================================================
INSERT INTO booking (student_id, coach_id, venue_id, schedule_date, start_time, end_time, status, create_time, confirm_time)
SELECT b.student_id, b.coach_id, b.venue_id, b.schedule_date, b.start_time, b.end_time, b.status, b.create_time, b.confirm_time
FROM (
    SELECT 4 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-12-30' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time, 'pending' AS status, TIMESTAMP(DATE '2026-12-29', TIME '10:00:00') AS create_time, NULL AS confirm_time
    UNION ALL
    SELECT 4, 7, 6, DATE '2026-12-31', TIME '09:00:00', TIME '11:00:00', 'confirmed', TIMESTAMP(DATE '2026-12-29', TIME '10:05:00'), TIMESTAMP(DATE '2026-12-29', TIME '10:30:00')
) b
WHERE NOT EXISTS (
    SELECT 1 FROM booking x
    WHERE x.student_id = b.student_id AND x.coach_id = b.coach_id AND x.venue_id = b.venue_id
      AND x.schedule_date = b.schedule_date AND x.start_time = b.start_time AND x.end_time = b.end_time
);

-- ============================================================
-- 4) 时段班课演示：1 个 ONCE 模板 + 3 个开放时段（不需要提前有报名）
--    报名截止：2026-12-30 19:00 / 2027-01-01 09:00 / 2027-01-02 14:00
-- ============================================================
INSERT INTO time_slot_template (title, venue_id, recurrence, signup_cutoff_hours, min_group_size, status, version)
SELECT '时段班课 · 体验班', 6, 'ONCE', 24, 3, 'ACTIVE', 0
WHERE NOT EXISTS (SELECT 1 FROM time_slot_template WHERE title = '时段班课 · 体验班');

SET @slot_tpl := (SELECT id FROM time_slot_template WHERE title = '时段班课 · 体验班' ORDER BY id LIMIT 1);

INSERT INTO time_slot_template_day (template_id, occurrence_date, start_time, end_time)
SELECT @slot_tpl, d.occurrence_date, d.start_time, d.end_time
FROM (
    SELECT DATE '2026-12-31' AS occurrence_date, TIME '19:00:00' AS start_time, TIME '21:00:00' AS end_time
    UNION ALL SELECT DATE '2027-01-02', TIME '09:00:00', TIME '11:00:00'
    UNION ALL SELECT DATE '2027-01-03', TIME '14:00:00', TIME '16:00:00'
) d
WHERE NOT EXISTS (
    SELECT 1 FROM time_slot_template_day x
    WHERE x.template_id = @slot_tpl AND x.occurrence_date = d.occurrence_date
      AND x.start_time = d.start_time AND x.end_time = d.end_time
);

INSERT INTO time_slot (template_id, title, venue_id, schedule_date, start_time, end_time, signup_deadline, min_group_size, status, version)
SELECT @slot_tpl, s.title, 6, s.schedule_date, s.start_time, s.end_time, s.signup_deadline, s.min_group_size, 'OPEN', 0
FROM (
    SELECT '跨年进阶班' AS title, DATE '2026-12-31' AS schedule_date, TIME '19:00:00' AS start_time, TIME '21:00:00' AS end_time, TIMESTAMP(DATE '2026-12-30', TIME '19:00:00') AS signup_deadline, 3 AS min_group_size
    UNION ALL SELECT '周末进阶班', DATE '2027-01-02', TIME '09:00:00', TIME '11:00:00', TIMESTAMP(DATE '2027-01-01', TIME '09:00:00'), 2
    UNION ALL SELECT '周日体验班', DATE '2027-01-03', TIME '14:00:00', TIME '16:00:00', TIMESTAMP(DATE '2027-01-02', TIME '14:00:00'), 2
) s
WHERE NOT EXISTS (
    SELECT 1 FROM time_slot x
    WHERE x.template_id = @slot_tpl AND x.schedule_date = s.schedule_date AND x.start_time = s.start_time
);

-- ============================================================
-- 核对（可选）
-- ============================================================
-- SELECT status, COUNT(*) bookings, COUNT(DISTINCT CONCAT_WS('|', schedule_date, start_time, end_time, venue_id, coach_id)) classes FROM booking GROUP BY status;
-- SELECT id, title, schedule_date, start_time, end_time, signup_deadline, status FROM time_slot ORDER BY id;
