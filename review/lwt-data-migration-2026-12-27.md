# 2026-12-27 `lwt` 原始库数据迁移记录

## 背景

- 本仓库原本使用 `lwt` 数据库（旧 `sql/schema.sql`、旧 `sql/lwt.sql` 快照、原 `application.yml` 都指向它）。
- 但当前 MySQL 的 `lwt` 库已在 **2026-09-01** 被另一套基于 Flyway 的应用重建：
  `flyway_schema_history` 有 V1–V4（create v1 schema / enforce immutability / slot class booking / course feedback），
  24 张表为 `users`、`course_schedules`、`bookings`、`slot_classes`、`notifications` 等新结构，**没有**本仓库需要的
  `sys_user`、`coach_schedule`、`booking`、`venue`、`recharge_record`、`notification` 6 张旧表。
- 用户要求：**把原 `lwt` 库里的数据迁移到当前后端正在用的 `lwt_booking` 库，并保证当前运行正常**。

## 迁移前备份

使用 `mysqldump` 备份（未纳入 git，`.gitignore` 已忽略 `backup/`）：

- `backup/lwt_20261227_before_migration.sql`（源库，只读，迁移过程未修改）
- `backup/lwt_booking_20261227_before_migration.sql`（迁移前的当前库）

## 迁移策略

**只增不删、可重复执行**（脚本：`scripts/migrate_lwt_to_lwt_booking.sql`）：

1. 不改动 `lwt` 源库任何表/数据；所有迁移写入都发生在 `lwt_booking`。
2. 保留 `lwt_booking` 现有演示账号（`admin/admin123`、`coach1/coach123`、`coach2/coach123`、`student1/student123`、
   `student2/student123`）与 `Court 1-5` 场地——保证当前登录、测试与演示流程不受影响；迁移数据以新增 ID 并入。
3. 旧账号约定：`lwt.users` 里除 admin 外均无 `username/password_hash`（新版走微信身份）；迁移时生成
   `coach3..coach5` / `student3..student12`，统一初始口令 `coach123` / `student123`（MD5 入库）。
   手机号原样保留在 `sys_user.phone`（注意与已有 student1/student2 的手机号有重复，旧表 phone 无唯一约束）。

### 账号映射

| lwt.users | lwt_booking.sys_user | 角色 | 初始账号 / 口令 | 昵称 | 余额 → remaining_hours |
|---|---|---|---|---|---|
| id=1 admin | 复用现有 id=1 | admin | admin / admin123 | Administrator | 0 |
| id=2 测试教练 | id=6 | coach | coach3 / coach123 | 测试教练 | 0 |
| id=15 黄教练 | id=7 | coach | coach4 / coach123 | 黄教练 | 0 |
| id=16 林教练 | id=8 | coach | coach5 / coach123 | 林教练 | 0 |
| id=17 王小明 | id=9 | student | student3 / student123 | 王小明 | 7 |
| id=18 李小红 | id=10 | student | student4 / student123 | 李小红 | 3 |
| id=19 张小强 | id=11 | student | student5 / student123 | 张小强 | 3 |
| id=20 刘小芳 | id=12 | student | student6 / student123 | 刘小芳 | 5 |
| id=21 赵大宝 | id=13 | student | student7 / student123 | 赵大宝 | 5 |
| id=22 钱二宝 | id=14 | student | student8 / student123 | 钱二宝 | 5 |
| id=23 孙三宝 | id=15 | student | student9 / student123 | 孙三宝 | 0 |
| id=24 周小杰 | id=16 | student | student10 / student123 | 周小杰 | 3 |
| id=25 吴小丽 | id=17 | student | student11 / student123 | 吴小丽 | 2 |
| id=26 郑小天 | id=18 | student | student12 / student123 | 郑小天 | 2 |

### 其它表映射

| lwt 源表 | lwt_booking 目标表 | 规则 |
|---|---|---|
| `venues` (3 条: id 1/3/4) | `venue` | 映射到 id 6/7/8：演示馆→6、练习场B→7、流星雨→8；`ACTIVE→1`；保留原 id 1-5 的 Court 1-5 |
| `course_schedules` (95 条) | `coach_schedule` | 保留原 id 1–95；coach_id 按账号映射（2→6、15→7、16→8）；venue_id 1→6；`start_at/end_at` 拆成 `schedule_date/start_time/end_time`；全部为历史 `COMPLETED` → `status=0`（禁用，学生端不展示，教练端可见历史） |
| `bookings` (6 条，全 `COMPLETED`) | `booking` | 保留原 id 1–6；student_id 17–22 → 9–14；coach/venue/时间取自关联排课（新 id 精确对应）；`COMPLETED→completed`；`confirm_time=COALESCE(confirmed_at, completed_at)`；`leave_reason/leave_requested_at` 保留 |
| `credit_accounts` | `sys_user.remaining_hours` | balance → 对应学生 `remaining_hours`（见上表） |
| `credit_ledger` 中 `RECHARGE` (3 条) | `recharge_record` | 保留 id 7/8/9；user_id 17/21/22 → 9/13/14；hours=balance_delta；remark/created_at 保留 |
| `notifications` (9 条) | `notification` | 保留 id；user_id 17..26 → 9..18；type/title/content/booking_id/is_read/created_at 保留 |
| 其它（`course_announcements`、`course_feedback`、`slot_classes`、`slot_signups`、`student_groups`、`time_slots`、`time_slot_templates`、`time_slot_template_days`、`audit_logs`、`outbox_events`、`idempotency_records`、`refresh_sessions`、`coach_bind_tokens`、`wechat_identities`、`wechat_subscription_preferences`、`credit_ledger` 的 `CONSUME` 流水） | — | **旧代码没有对应模型，未迁移**；仍完整保留在 `lwt` 源库（可用备份还原/查看） |

## 迁移后数据（`lwt_booking`）

| 表 | 迁移前 | 迁移后 |
|---|---:|---:|
| `sys_user` | 5 | **18**（5 原有 + 13 迁移：3 教练 + 10 学生；admin 复用） |
| `venue` | 5 | **8**（5 原有 + 3 迁移） |
| `coach_schedule` | 0 | **95** |
| `booking` | 0 | **6** |
| `recharge_record` | 0 | **3** |
| `notification` | 0 | **9** |

`lwt` 源库未变化：users=14、venues=3、course_schedules=95、bookings=6（迁移前后核对一致）。

## 验证结果（2026-12-27，8080 后端 + 8848 前端）

- 管理端 API：
  - `/admin/students?pageSize=20` → total 12（student1/2 原有 + student3..12 迁移，昵称/课时正确）；
  - `/admin/coaches?pageSize=20` → total 5；`/admin/venues?pageSize=20` → total 8；
  - `/admin/dashboard` → `totalBookings=6`、`venueStats={"演示馆":6}`、`coachStats={"黄教练":4,"林教练":2}`、
    `totalVenues=8`、`totalCoaches=5`、`totalStudents=12`；
  - `/admin/stats/venue|coach|student` 合计均为 6；
  - 登录验证：admin/admin123、coach1/coach123、coach3-5/coach123、student1/student123、student3-12/student123 均 200。
- 业务数据：coach4（黄教练）看到 4 条 completed 预约（王小明/李小红/张小强/刘小芳 2026-09-06 01:00–03:00）；
  student3（王小明）看到 1 条 completed 预约/历史，`remainingHours=7`。
- Web UI（无头 Edge，用户实际 8848 前端 + 8080 后端）：**29/29 通过**，登录/看板/场地/用户/充值/通知/欢迎页/学生端各页正常；
  中文昵称/场地名显示正常；无 ESLint/Prettier 报错、无失败请求。

> 说明：迁移后管理端“用户管理”默认 Tab 是“教练”（5 条）；切到“学生”Tab 可见 12 条（分页 2 页）。
> 历史排课日期为 2026-08/09，学生端“可预约时段”只显示未来且启用的排课，因此不会出现这些历史课；如需演示预约流程，请用教练账号新建未来排课。
