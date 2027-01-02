-- ============================================================
-- 演示数据日期续期（2027-01-02 下午）
-- 背景：距上次续期已过 2 天，student1 的 2026-12-31 09:00 确认预约已过期（后端启动/列表查询会
--       自动流转为 completed），学生端可预约也只剩 5 个（黄教练仅 2 个），固定日期演示/回归断言失效。
-- 做法（幂等；不改 completed / 班课 / 趋势统计）：
--   1) 将 student1 的已确认预约（booking id=81，黄教练·演示馆·09:00-11:00）改期到 2027-01-07，
--      仍保持 confirmed（不进入 completed，因此 completed 仍为 64、student1 仍为 5 条预约）；
--   2) 新增 2027-01-07 / 01-08 / 01-09 / 01-10 09:00-11:00 演示馆·黄教练 的启用排课（无预约），
--      其中 01-07 供 booking 81 使用；补足学生端可预约时段（9 个，黄教练 5 个）。
-- 结果：
--   - student1：可预约 9 个（当前 2027-01-02 14:00 林教练仍可约；黄教练：01-05/07/08/09/10 共 5 个）；
--     我的预约 5 条 = 2027-01-05 pending + 2027-01-07 confirmed + 3 completed（12-27/12-21/12-15）；
--   - completed 64 / 班课 24 / 7889 分钟不变；pending 7、confirmed 1；总预约 72；
--     coach_schedule 128 → 132；coach1 排课 3、预约 11 不变；
--   - 之后若后端过期任务已把 booking 81 改为 completed，本脚本也会把它恢复为 2027-01-07 的 confirmed，
--     从而仍保持 completed=64、student1 5 条预约；但建议后端启动前执行。
-- 备份：%TEMP%\lwt-booking-before-comment-seed.sql（本次执行前完整备份）
-- ============================================================
USE lwt_booking;

-- 1) 已确认预约续期：2026-12-31 → 2027-01-07（保持 confirmed）
UPDATE booking
SET schedule_date = DATE '2027-01-07',
    status = 'confirmed',
    confirm_time = COALESCE(confirm_time, TIMESTAMP(DATE '2026-12-29', TIME '10:30:00'))
WHERE id = 81
  AND student_id = 4
  AND coach_id = 7
  AND venue_id = 6
  AND start_time = TIME '09:00:00'
  AND end_time = TIME '11:00:00'
  AND schedule_date IN (DATE '2026-12-31', DATE '2027-01-07');

-- 2) 2027-01-07 ~ 2027-01-10 09:00-11:00 演示馆 · 黄教练（coach_id=7）启用排课
INSERT INTO coach_schedule (coach_id, venue_id, schedule_date, start_time, end_time, status, create_time)
SELECT 7, 6, d.schedule_date, TIME '09:00:00', TIME '11:00:00', 1, NOW()
FROM (
    SELECT DATE '2027-01-07' AS schedule_date
    UNION ALL SELECT DATE '2027-01-08'
    UNION ALL SELECT DATE '2027-01-09'
    UNION ALL SELECT DATE '2027-01-10'
) d
WHERE NOT EXISTS (
    SELECT 1 FROM coach_schedule cs
    WHERE cs.coach_id = 7
      AND cs.venue_id = 6
      AND cs.schedule_date = d.schedule_date
      AND cs.start_time = TIME '09:00:00'
      AND cs.end_time = TIME '11:00:00'
);

-- 3) 兜底：若 booking 81 的改期目标日没有可用排课（理论上由步骤 2 保证），保持幂等无副作用。

-- ============================================================
-- 4) 时段班课演示续期（2027-01-02 14:00 后原 3 个时段均已结算/作废，role-web-smoke 的
--    “3 个开放时段 / 1 条已报名待结算”断言失效）：
--    把 3 个时段移到下一个同星期几的未来日期，重置为 OPEN 并顺延报名截止；
--    student1 的报名恢复为 REGISTERED（待结算、不扣课时）。
--    当前 slot_class 为空（原时段未成班/已作废），无需清理班级。
--    - 跨年进阶班：2027-01-07（周四）19:00-21:00，报名截止 2027-01-06 19:00
--    - 周末进阶班：2027-01-09（周六）09:00-11:00，报名截止 2027-01-08 09:00
--    - 周日体验班：2027-01-10（周日）14:00-16:00，报名截止 2027-01-09 14:00
-- ============================================================
UPDATE time_slot SET schedule_date = DATE '2027-01-07', start_time = TIME '19:00:00', end_time = TIME '21:00:00',
                     signup_deadline = TIMESTAMP(DATE '2027-01-06', TIME '19:00:00'), status = 'OPEN', update_time = NOW()
WHERE id = 1 AND title = '跨年进阶班';
UPDATE time_slot SET schedule_date = DATE '2027-01-09', start_time = TIME '09:00:00', end_time = TIME '11:00:00',
                     signup_deadline = TIMESTAMP(DATE '2027-01-08', TIME '09:00:00'), status = 'OPEN', update_time = NOW()
WHERE id = 2 AND title = '周末进阶班';
UPDATE time_slot SET schedule_date = DATE '2027-01-10', start_time = TIME '14:00:00', end_time = TIME '16:00:00',
                     signup_deadline = TIMESTAMP(DATE '2027-01-09', TIME '14:00:00'), status = 'OPEN', update_time = NOW()
WHERE id = 3 AND title = '周日体验班';

UPDATE time_slot_template_day SET occurrence_date = DATE '2027-01-07' WHERE id = 1 AND occurrence_date <> DATE '2027-01-07';
UPDATE time_slot_template_day SET occurrence_date = DATE '2027-01-09' WHERE id = 2 AND occurrence_date <> DATE '2027-01-09';
UPDATE time_slot_template_day SET occurrence_date = DATE '2027-01-10' WHERE id = 3 AND occurrence_date <> DATE '2027-01-10';

UPDATE slot_signup SET status = 'REGISTERED', class_id = NULL, excluded_reason = NULL, cancelled_at = NULL, update_time = NOW()
WHERE id = 1 AND time_slot_id = 1 AND student_id = 4;
