-- 上课历史 / 趋势看板演示数据（2026-12-29）
-- 追加 18 个班课（52 条 completed 预约，2026-08-16 ~ 2026-12-29），配合原有 3 个班课 7 条 → 共 21 个班课 / 59 条 completed。
-- 可重复执行：仅插入缺失的排课/预约（按 学员+教练+场地+日期+起止时间+completed 判重），不修改/不删除任何已有数据。
-- 不影响 remaining_hours / 课时流水；未写入 slot_class / slot_signup（时段班课成班数据）。
-- 用法：mysql -u root -p --default-character-set=utf8mb4 lwt_booking < sql/seed-history-demo.sql

-- 1) 班课排课（每个班课一条 coach_schedule；历史班次 status=0）
INSERT INTO coach_schedule (coach_id, venue_id, schedule_date, start_time, end_time, status, create_time)
SELECT s.coach_id, s.venue_id, s.schedule_date, s.start_time, s.end_time, 0,
       DATE_SUB(s.schedule_date, INTERVAL 7 DAY)
FROM (
        SELECT 7 AS coach_id, 6 AS venue_id, DATE '2026-08-16' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 8 AS coach_id, 7 AS venue_id, DATE '2026-08-30' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 7 AS coach_id, 6 AS venue_id, DATE '2026-09-13' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 6 AS coach_id, 7 AS venue_id, DATE '2026-09-20' AS schedule_date, TIME '10:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 8 AS coach_id, 8 AS venue_id, DATE '2026-09-27' AS schedule_date, TIME '15:00:00' AS start_time, TIME '17:00:00' AS end_time
    UNION ALL SELECT 7 AS coach_id, 6 AS venue_id, DATE '2026-10-11' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 2 AS coach_id, 7 AS venue_id, DATE '2026-10-18' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 8 AS coach_id, 8 AS venue_id, DATE '2026-10-25' AS schedule_date, TIME '10:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 6 AS coach_id, 6 AS venue_id, DATE '2026-10-31' AS schedule_date, TIME '16:00:00' AS start_time, TIME '18:00:00' AS end_time
    UNION ALL SELECT 7 AS coach_id, 6 AS venue_id, DATE '2026-11-08' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 8 AS coach_id, 7 AS venue_id, DATE '2026-11-15' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 6 AS coach_id, 8 AS venue_id, DATE '2026-11-22' AS schedule_date, TIME '10:00:00' AS start_time, TIME '12:00:00' AS end_time
    UNION ALL SELECT 3 AS coach_id, 6 AS venue_id, DATE '2026-11-29' AS schedule_date, TIME '09:00:00' AS start_time, TIME '10:00:00' AS end_time
    UNION ALL SELECT 7 AS coach_id, 6 AS venue_id, DATE '2026-12-06' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 8 AS coach_id, 7 AS venue_id, DATE '2026-12-13' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 6 AS coach_id, 8 AS venue_id, DATE '2026-12-20' AS schedule_date, TIME '10:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 2 AS coach_id, 6 AS venue_id, DATE '2026-12-26' AS schedule_date, TIME '15:00:00' AS start_time, TIME '17:00:00' AS end_time
    UNION ALL SELECT 7 AS coach_id, 6 AS venue_id, DATE '2026-12-29' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
) s
WHERE NOT EXISTS (
    SELECT 1 FROM coach_schedule cs
    WHERE cs.coach_id = s.coach_id AND cs.venue_id = s.venue_id
      AND cs.schedule_date = s.schedule_date AND cs.start_time = s.start_time AND cs.end_time = s.end_time
);

-- 2) 已上课预约（每名学生一条 completed；同一班课为同一日期/起止时间/场地/教练）
INSERT INTO booking (student_id, coach_id, venue_id, schedule_date, start_time, end_time, status, create_time, confirm_time)
SELECT b.student_id, b.coach_id, b.venue_id, b.schedule_date, b.start_time, b.end_time, 'completed',
       DATE_SUB(b.schedule_date, INTERVAL 3 DAY), DATE_SUB(b.schedule_date, INTERVAL 2 DAY)
FROM (
        SELECT 9 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-08-16' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 10 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-08-16' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 11 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-08-16' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 13 AS student_id, 8 AS coach_id, 7 AS venue_id, DATE '2026-08-30' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 14 AS student_id, 8 AS coach_id, 7 AS venue_id, DATE '2026-08-30' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 9 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-09-13' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 10 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-09-13' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 11 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-09-13' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 12 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-09-13' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 15 AS student_id, 6 AS coach_id, 7 AS venue_id, DATE '2026-09-20' AS schedule_date, TIME '10:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 16 AS student_id, 6 AS coach_id, 7 AS venue_id, DATE '2026-09-20' AS schedule_date, TIME '10:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 13 AS student_id, 8 AS coach_id, 8 AS venue_id, DATE '2026-09-27' AS schedule_date, TIME '15:00:00' AS start_time, TIME '17:00:00' AS end_time
    UNION ALL SELECT 14 AS student_id, 8 AS coach_id, 8 AS venue_id, DATE '2026-09-27' AS schedule_date, TIME '15:00:00' AS start_time, TIME '17:00:00' AS end_time
    UNION ALL SELECT 17 AS student_id, 8 AS coach_id, 8 AS venue_id, DATE '2026-09-27' AS schedule_date, TIME '15:00:00' AS start_time, TIME '17:00:00' AS end_time
    UNION ALL SELECT 9 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-10-11' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 10 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-10-11' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 11 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-10-11' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 12 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-10-11' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 18 AS student_id, 2 AS coach_id, 7 AS venue_id, DATE '2026-10-18' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 15 AS student_id, 2 AS coach_id, 7 AS venue_id, DATE '2026-10-18' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 13 AS student_id, 8 AS coach_id, 8 AS venue_id, DATE '2026-10-25' AS schedule_date, TIME '10:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 14 AS student_id, 8 AS coach_id, 8 AS venue_id, DATE '2026-10-25' AS schedule_date, TIME '10:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 16 AS student_id, 8 AS coach_id, 8 AS venue_id, DATE '2026-10-25' AS schedule_date, TIME '10:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 12 AS student_id, 6 AS coach_id, 6 AS venue_id, DATE '2026-10-31' AS schedule_date, TIME '16:00:00' AS start_time, TIME '18:00:00' AS end_time
    UNION ALL SELECT 17 AS student_id, 6 AS coach_id, 6 AS venue_id, DATE '2026-10-31' AS schedule_date, TIME '16:00:00' AS start_time, TIME '18:00:00' AS end_time
    UNION ALL SELECT 9 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-11-08' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 10 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-11-08' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 11 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-11-08' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 12 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-11-08' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 13 AS student_id, 8 AS coach_id, 7 AS venue_id, DATE '2026-11-15' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 14 AS student_id, 8 AS coach_id, 7 AS venue_id, DATE '2026-11-15' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 15 AS student_id, 8 AS coach_id, 7 AS venue_id, DATE '2026-11-15' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 16 AS student_id, 6 AS coach_id, 8 AS venue_id, DATE '2026-11-22' AS schedule_date, TIME '10:00:00' AS start_time, TIME '12:00:00' AS end_time
    UNION ALL SELECT 17 AS student_id, 6 AS coach_id, 8 AS venue_id, DATE '2026-11-22' AS schedule_date, TIME '10:00:00' AS start_time, TIME '12:00:00' AS end_time
    UNION ALL SELECT 18 AS student_id, 3 AS coach_id, 6 AS venue_id, DATE '2026-11-29' AS schedule_date, TIME '09:00:00' AS start_time, TIME '10:00:00' AS end_time
    UNION ALL SELECT 9 AS student_id, 3 AS coach_id, 6 AS venue_id, DATE '2026-11-29' AS schedule_date, TIME '09:00:00' AS start_time, TIME '10:00:00' AS end_time
    UNION ALL SELECT 9 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-12-06' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 10 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-12-06' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 11 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-12-06' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 12 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-12-06' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 13 AS student_id, 8 AS coach_id, 7 AS venue_id, DATE '2026-12-13' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 14 AS student_id, 8 AS coach_id, 7 AS venue_id, DATE '2026-12-13' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 17 AS student_id, 8 AS coach_id, 7 AS venue_id, DATE '2026-12-13' AS schedule_date, TIME '14:00:00' AS start_time, TIME '15:30:00' AS end_time
    UNION ALL SELECT 15 AS student_id, 6 AS coach_id, 8 AS venue_id, DATE '2026-12-20' AS schedule_date, TIME '10:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 16 AS student_id, 6 AS coach_id, 8 AS venue_id, DATE '2026-12-20' AS schedule_date, TIME '10:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 18 AS student_id, 2 AS coach_id, 6 AS venue_id, DATE '2026-12-26' AS schedule_date, TIME '15:00:00' AS start_time, TIME '17:00:00' AS end_time
    UNION ALL SELECT 12 AS student_id, 2 AS coach_id, 6 AS venue_id, DATE '2026-12-26' AS schedule_date, TIME '15:00:00' AS start_time, TIME '17:00:00' AS end_time
    UNION ALL SELECT 9 AS student_id, 2 AS coach_id, 6 AS venue_id, DATE '2026-12-26' AS schedule_date, TIME '15:00:00' AS start_time, TIME '17:00:00' AS end_time
    UNION ALL SELECT 9 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-12-29' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 10 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-12-29' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 11 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-12-29' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
    UNION ALL SELECT 12 AS student_id, 7 AS coach_id, 6 AS venue_id, DATE '2026-12-29' AS schedule_date, TIME '09:00:00' AS start_time, TIME '11:00:00' AS end_time
) b
WHERE NOT EXISTS (
    SELECT 1 FROM booking x
    WHERE x.student_id = b.student_id AND x.coach_id = b.coach_id AND x.venue_id = b.venue_id
      AND x.schedule_date = b.schedule_date AND x.start_time = b.start_time AND x.end_time = b.end_time
      AND x.status = 'completed'
);

-- 3) 核对（可选）
-- SELECT status, COUNT(*) AS bookings, COUNT(DISTINCT CONCAT_WS('|', schedule_date, start_time, end_time, venue_id, coach_id)) AS classes FROM booking GROUP BY status;
