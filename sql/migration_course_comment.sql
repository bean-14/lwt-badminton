-- ============================================================
-- 教练课后评语（course_comment）增量迁移（2027-01-02）
-- 可重复执行：CREATE TABLE IF NOT EXISTS；不清空/不改动既有数据。
-- 全新安装：schema.sql 已包含同样结构。
-- 说明：
--   - 一条已完成预约（booking.status='completed'，即“一节课 · 一位学生”）最多一条评语；
--   - booking_id 唯一：同一节排课的多位学生各写各的评语；
--   - rating 可空（1~5 星课堂表现）；tags 为英文逗号分隔的固定标签（可空，最多 5 个）；
--   - 仅完成的课程可写；教练只能给自己名下的已完成预约写；学生只能看到自己的评语。
-- ============================================================
USE lwt_booking;

CREATE TABLE IF NOT EXISTS course_comment (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '评语ID',
    booking_id BIGINT NOT NULL COMMENT '预约ID（booking.id；一课一人一条）',
    coach_id BIGINT NOT NULL COMMENT '教练ID（冗余快照，便于查询/鉴权）',
    student_id BIGINT NOT NULL COMMENT '学生ID（冗余快照，便于查询）',
    rating TINYINT NULL COMMENT '课堂表现评分 1~5，可空',
    content VARCHAR(500) NOT NULL COMMENT '评语正文（1~500字）',
    tags VARCHAR(255) NULL COMMENT '评语标签，英文逗号分隔（如 技术动作,进步明显,课堂专注）',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次撰写时间',
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最近修改时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_course_comment_booking (booking_id),
    KEY idx_course_comment_student (student_id, update_time),
    KEY idx_course_comment_coach (coach_id, update_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='教练课后评语（每节已完成课程·每位学生一条）';
