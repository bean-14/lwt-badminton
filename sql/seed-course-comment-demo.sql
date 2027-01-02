-- ============================================================
-- 教练课后评语 · 演示数据（2027-01-02）
-- 依赖：先执行 migration_course_comment.sql（或 schema.sql 已包含 course_comment）。
-- 幂等：按 booking_id 判断，已存在则不覆盖（不破坏通过页面新写的评语）。
--
-- 初始演示数据（5 条）：
--   coach1（Coach Wang）的已完成课次 5 个，其中 3 个已写、2 个待写：
--     - booking 57 王小明（2026-12-26 15:00-17:00 演示馆）  已写 5★ 技术动作/进步明显/课堂专注
--     - booking 56 刘小芳（2026-12-26 15:00-17:00 演示馆）  已写 4★ 体能耐力/课堂态度/需加强
--     - booking 29 孙三宝（2026-10-18 14:00-15:30 练习场B） 已写 4★ 技术动作/课堂态度
--     - booking 55 郑小天（2026-12-26 15:00-17:00 演示馆）  待写（用于演示“写评语” / 可清理的测试）
--     - booking 28 郑小天（2026-10-18 14:00-15:30 练习场B） 待写
--   student1（Student Zhang）的已完成课次 3 个，其中 2 个已写（黄教练 12-21 的 booking 75 故意留白，
--     供教练端/学生端联调：coach4 写评语后，student1 在“课堂评语/上课历史”即可看到）：
--     - booking 73 林教练（2026-12-27 10:00-11:00 练习场B） 已写 5★ 技术动作/体能耐力/进步明显
--     - booking 76 测试教练（2026-12-15 19:00-20:00 流星雨） 已写 4★ 课堂态度/技术动作
--     - booking 75 黄教练（2026-12-21 18:00-19:30 演示馆）  初始无评语
--   合计初始 5 条评语；不改 completed 64 / 班课 24 / 7889 分钟、不改预约状态与课时。
-- ============================================================
USE lwt_booking;

INSERT INTO course_comment (booking_id, coach_id, student_id, rating, content, tags, create_time, update_time)
SELECT s.booking_id, s.coach_id, s.student_id, s.rating, s.content, s.tags, s.create_time, s.update_time
FROM (
    SELECT 57 AS booking_id, 2 AS coach_id, 9 AS student_id, 5 AS rating,
           '小明今天反手高远球的发力明显更顺了，多球训练几乎都能打到后场。网前搓球还要注意拍面稳定，课后建议每天做 3 组挥拍练习加 10 分钟跳绳，保持手感。' AS content,
           '技术动作,进步明显,课堂专注' AS tags,
           TIMESTAMP(DATE '2026-12-26', TIME '17:25:00') AS create_time,
           TIMESTAMP(DATE '2026-12-26', TIME '17:25:00') AS update_time
    UNION ALL
    SELECT 56, 2, 12, 4,
           '小芳步法移动很积极，防守覆盖面积大。今天在接杀转守为攻时几次站位偏前，被对手重复压后场；下次课我们重点练一下后退步法与击球点选择。',
           '体能耐力,课堂态度,需加强',
           TIMESTAMP(DATE '2026-12-26', TIME '17:28:00'), TIMESTAMP(DATE '2026-12-26', TIME '17:28:00')
    UNION ALL
    SELECT 29, 2, 15, 4,
           '三宝的控球手感不错，发球和放网都很稳。建议把重心再压低一点，启动会更快；课后可以多做弓步压腿和启动步练习。',
           '技术动作,课堂态度',
           TIMESTAMP(DATE '2026-10-18', TIME '15:45:00'), TIMESTAMP(DATE '2026-10-18', TIME '15:45:00')
    UNION ALL
    SELECT 73, 8, 4, 5,
           '今天正手高远球动作舒展，连续拉球 20 拍不掉质量，体能储备很好。反手过渡球有几拍回球偏浅，建议课后对墙练习反手抽挡 5 分钟。',
           '技术动作,体能耐力,进步明显',
           TIMESTAMP(DATE '2026-12-27', TIME '11:20:00'), TIMESTAMP(DATE '2026-12-27', TIME '11:20:00')
    UNION ALL
    SELECT 76, 6, 4, 4,
           '基础步法掌握扎实，课堂纪律和配合度都很好。建议加强发接发的前三拍意识，多观察对手站位再出球。',
           '课堂态度,技术动作',
           TIMESTAMP(DATE '2026-12-15', TIME '20:15:00'), TIMESTAMP(DATE '2026-12-15', TIME '20:15:00')
) s
WHERE NOT EXISTS (
    SELECT 1 FROM course_comment cc WHERE cc.booking_id = s.booking_id
);
