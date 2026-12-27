-- ============================================================
-- 迁移：把原 lwt 库（新版 Flyway 应用的数据）映射迁移到当前后端使用的 lwt_booking 库
-- 日期：2026-12-27
--
-- 原则：
--   1. 不修改/不删除 lwt 库中的任何表与数据（它保留为源库/备份）；
--   2. 不覆盖 lwt_booking 现有的演示账号（admin/coach1/coach2/student1/student2）与 Court 1-5 场地；
--      迁移的数据以新增记录的方式并入（ID 按下方映射分配，避免冲突）；
--   3. 可重复执行：所有 INSERT 使用 ON DUPLICATE KEY UPDATE。
--
-- ID / 账号映射（lwt → lwt_booking）：
--   users:
--     admin(id=1)                    → 复用现有 admin(id=1, admin/admin123)
--     测试教练(id=2)                 → id=6   coach3 / coach123
--     黄教练(id=15)                  → id=7   coach4 / coach123
--     林教练(id=16)                  → id=8   coach5 / coach123
--     王小明(id=17)                  → id=9   student3 / student123
--     李小红(id=18)                  → id=10  student4 / student123
--     张小强(id=19)                  → id=11  student5 / student123
--     刘小芳(id=20)                  → id=12  student6 / student123
--     赵大宝(id=21)                  → id=13  student7 / student123
--     钱二宝(id=22)                  → id=14  student8 / student123
--     孙三宝(id=23)                  → id=15  student9 / student123
--     周小杰(id=24)                  → id=16  student10 / student123
--     吴小丽(id=25)                  → id=17  student11 / student123
--     郑小天(id=26)                  → id=18  student12 / student123
--     注：lwt.users 中除 admin 外均无 username/password_hash（新版走微信身份），
--         迁移时为这些账号生成上述用户名，并统一设置初始口令（coach123 / student123）。
--     （如需学生用手机号登录，可后续把 username 改成手机号；当前手机号已原样保留在 phone 字段。）
--   venue:
--     演示馆(id=1) → id=6；练习场B(id=3) → id=7；流星雨(id=4) → id=8
--   coach_schedule: 保留 lwt.course_schedules.id (1..95)；coach_id/venue_id 按上表映射；
--                   schedule_date/start_time/end_time 由 start_at/end_at 拆分；历史已完成排课 status=0
--   booking:        保留 lwt.bookings.id (1..6)；student_id 按上表映射；coach/venue/time 取自对应排课；
--                   COMPLETED → completed；confirm_time 用 confirmed_at/completed_at
--   remaining_hours: 取 lwt.credit_accounts.balance
--   recharge_record: RECHARGE 类型 credit_ledger 记录（保留 id）
--   notification:   保留 id；user_id 按上表映射
--
-- 无法映射（旧代码没有对应模型，保留在 lwt 源库）：
--   course_announcements、course_feedback、slot_classes、slot_signups、student_groups、
--   time_slots、time_slot_templates、time_slot_template_days、audit_logs、outbox_events、
--   idempotency_records、refresh_sessions、coach_bind_tokens、wechat_identities、
--   wechat_subscription_preferences；以及 credit_ledger 中 CONSUME 流水。
-- ============================================================

SET NAMES utf8mb4;
USE lwt_booking;

START TRANSACTION;

-- 1) 用户（跳过 admin，保留现有 admin/admin123）
INSERT INTO lwt_booking.sys_user
    (id, username, password, nickname, phone, user_type, remaining_hours, status, create_time, update_time, deleted)
SELECT
    CASE u.id
        WHEN 2 THEN 6
        WHEN 15 THEN 7
        WHEN 16 THEN 8
        ELSE u.id - 8
    END AS new_id,
    CASE u.id
        WHEN 2 THEN 'coach3'
        WHEN 15 THEN 'coach4'
        WHEN 16 THEN 'coach5'
        ELSE CONCAT('student', u.id - 14)
    END AS new_username,
    CASE WHEN u.role = 'COACH' THEN MD5('coach123') ELSE MD5('student123') END AS new_password,
    u.display_name,
    u.phone,
    LOWER(u.role),
    COALESCE(ca.balance, 0),
    CASE WHEN u.status = 'ACTIVE' THEN 1 ELSE 0 END,
    u.created_at,
    u.updated_at,
    0
FROM lwt.users u
LEFT JOIN lwt.credit_accounts ca ON ca.user_id = u.id
WHERE u.role IN ('COACH', 'STUDENT')
  AND u.id IN (2, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26)
ON DUPLICATE KEY UPDATE
    nickname = VALUES(nickname),
    phone = VALUES(phone),
    remaining_hours = VALUES(remaining_hours),
    status = VALUES(status),
    update_time = VALUES(update_time);

-- 2) 场地（映射到 id 6/7/8，不动现有 Court 1-5）
INSERT INTO lwt_booking.venue (id, name, location, status, create_time)
SELECT
    CASE v.id WHEN 1 THEN 6 WHEN 3 THEN 7 WHEN 4 THEN 8 END,
    v.name,
    v.location,
    CASE WHEN v.status = 'ACTIVE' THEN 1 ELSE 0 END,
    v.created_at
FROM lwt.venues v
WHERE v.id IN (1, 3, 4)
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    location = VALUES(location),
    status = VALUES(status);

-- 3) 排课（95 条，全部历史已完成，status=0 禁用；id 沿用源库）
INSERT INTO lwt_booking.coach_schedule
    (id, coach_id, venue_id, schedule_date, start_time, end_time, status, create_time)
SELECT
    cs.id,
    CASE cs.coach_id WHEN 2 THEN 6 WHEN 15 THEN 7 WHEN 16 THEN 8 END,
    CASE cs.venue_id WHEN 1 THEN 6 WHEN 3 THEN 7 WHEN 4 THEN 8 END,
    DATE(cs.start_at),
    TIME(cs.start_at),
    TIME(cs.end_at),
    CASE WHEN cs.status = 'SCHEDULED' THEN 1 ELSE 0 END,
    cs.created_at
FROM lwt.course_schedules cs
WHERE cs.coach_id IN (2, 15, 16)
  AND cs.venue_id IN (1, 3, 4)
ON DUPLICATE KEY UPDATE
    coach_id = VALUES(coach_id),
    venue_id = VALUES(venue_id),
    schedule_date = VALUES(schedule_date),
    start_time = VALUES(start_time),
    end_time = VALUES(end_time),
    status = VALUES(status);

-- 4) 预约（6 条 COMPLETED → completed；student_id 17..22 → 9..14）
INSERT INTO lwt_booking.booking
    (id, student_id, coach_id, venue_id, schedule_date, start_time, end_time, status, create_time, confirm_time, leave_reason, leave_time)
SELECT
    b.id,
    b.student_id - 8,
    m.coach_id,
    m.venue_id,
    m.schedule_date,
    m.start_time,
    m.end_time,
    CASE b.status
        WHEN 'COMPLETED' THEN 'completed'
        WHEN 'CONFIRMED' THEN 'confirmed'
        WHEN 'PENDING' THEN 'pending'
        WHEN 'CANCELLED' THEN 'cancelled'
        WHEN 'REJECTED' THEN 'rejected'
        ELSE LOWER(b.status)
    END,
    b.created_at,
    COALESCE(b.confirmed_at, b.completed_at),
    b.leave_reason,
    b.leave_requested_at
FROM lwt.bookings b
JOIN lwt_booking.coach_schedule m ON m.id = b.schedule_id
WHERE b.student_id BETWEEN 17 AND 26
ON DUPLICATE KEY UPDATE
    student_id = VALUES(student_id),
    coach_id = VALUES(coach_id),
    venue_id = VALUES(venue_id),
    schedule_date = VALUES(schedule_date),
    start_time = VALUES(start_time),
    end_time = VALUES(end_time),
    status = VALUES(status),
    confirm_time = VALUES(confirm_time),
    leave_reason = VALUES(leave_reason),
    leave_time = VALUES(leave_time);

-- 5) 充值记录（credit_ledger 中 RECHARGE 3 条：user 17 +3, 21 +5, 22 +5）
INSERT INTO lwt_booking.recharge_record (id, user_id, hours, amount, remark, create_time)
SELECT
    l.id,
    l.account_user_id - 8,
    l.balance_delta,
    COALESCE(l.amount, 0),
    l.remark,
    l.created_at
FROM lwt.credit_ledger l
WHERE l.entry_type = 'RECHARGE'
  AND l.account_user_id BETWEEN 17 AND 26
ON DUPLICATE KEY UPDATE
    user_id = VALUES(user_id),
    hours = VALUES(hours),
    amount = VALUES(amount),
    remark = VALUES(remark),
    create_time = VALUES(create_time);

-- 6) 通知（9 条；user_id 17..26 → 9..18）
INSERT INTO lwt_booking.notification (id, user_id, type, title, content, booking_id, is_read, create_time)
SELECT
    n.id,
    n.user_id - 8,
    n.type,
    n.title,
    n.content,
    n.booking_id,
    n.is_read,
    n.created_at
FROM lwt.notifications n
WHERE n.user_id BETWEEN 17 AND 26
ON DUPLICATE KEY UPDATE
    user_id = VALUES(user_id),
    type = VALUES(type),
    title = VALUES(title),
    content = VALUES(content),
    booking_id = VALUES(booking_id),
    is_read = VALUES(is_read),
    create_time = VALUES(create_time);

COMMIT;

-- 迁移结果核对
SELECT 'sys_user' AS tbl, COUNT(*) AS cnt FROM lwt_booking.sys_user
UNION ALL SELECT 'venue', COUNT(*) FROM lwt_booking.venue
UNION ALL SELECT 'coach_schedule', COUNT(*) FROM lwt_booking.coach_schedule
UNION ALL SELECT 'booking', COUNT(*) FROM lwt_booking.booking
UNION ALL SELECT 'recharge_record', COUNT(*) FROM lwt_booking.recharge_record
UNION ALL SELECT 'notification', COUNT(*) FROM lwt_booking.notification;
