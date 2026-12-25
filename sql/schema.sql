-- ============================================================
-- LWT Course Booking System - 完整数据库初始化脚本
-- 说明：
--   1. 本脚本使用独立数据库 `lwt_booking`（不覆盖本机原有的 `lwt` 库）。
--      如后端 application.yml 通过 DB_URL 指定了其它库，请同步修改本文件前两行。
--   2. 脚本可重复执行（会重建表并恢复默认数据），请勿在有正式数据时执行。
--   3. 需要 MySQL 8.0；同时需启动 Redis 与 RabbitMQ（见 README）。
-- ============================================================

CREATE DATABASE IF NOT EXISTS lwt_booking DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE lwt_booking;

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS notification;
DROP TABLE IF EXISTS recharge_record;
DROP TABLE IF EXISTS booking;
DROP TABLE IF EXISTS coach_schedule;
DROP TABLE IF EXISTS venue;
DROP TABLE IF EXISTS sys_user;
SET FOREIGN_KEY_CHECKS = 1;

-- 用户表（student / coach / admin）
CREATE TABLE sys_user (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE COMMENT 'Login username',
    password VARCHAR(128) NOT NULL COMMENT 'MD5 encrypted password',
    nickname VARCHAR(50) COMMENT 'Display name',
    phone VARCHAR(20) COMMENT 'Phone number',
    user_type VARCHAR(20) NOT NULL COMMENT 'student / coach / admin',
    remaining_hours INT NOT NULL DEFAULT 0 COMMENT 'Remaining course hours',
    status INT NOT NULL DEFAULT 1 COMMENT '1=active, 0=disabled',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted INT NOT NULL DEFAULT 0 COMMENT 'Logical delete: 0=active, 1=deleted',
    INDEX idx_user_type (user_type, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='User table';

-- 场地表
CREATE TABLE venue (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(50) NOT NULL COMMENT 'Venue name, e.g. Court 1',
    location VARCHAR(100) COMMENT 'Location description',
    status INT NOT NULL DEFAULT 1 COMMENT '1=available, 0=unavailable',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Venue table';

-- 教练排课（可预约时段）
-- 业务规则：同一教练同一时间只能有一个启用排课；同一场地同一时间只能有一个启用排课；
-- 一个排课可被 N 个学生预约（上课时为 1 对 N 授课）。
CREATE TABLE coach_schedule (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    coach_id BIGINT NOT NULL COMMENT 'Coach user ID',
    venue_id BIGINT NOT NULL COMMENT 'Venue ID',
    schedule_date DATE NOT NULL COMMENT 'Schedule date',
    start_time TIME NOT NULL COMMENT 'Start time',
    end_time TIME NOT NULL COMMENT 'End time',
    status INT NOT NULL DEFAULT 1 COMMENT '1=available, 0=disabled',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_coach_date (coach_id, schedule_date),
    INDEX idx_venue_date (venue_id, schedule_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Coach available schedule';

-- 预约记录
CREATE TABLE booking (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    student_id BIGINT NOT NULL COMMENT 'Student user ID',
    coach_id BIGINT NOT NULL COMMENT 'Coach user ID',
    venue_id BIGINT NOT NULL COMMENT 'Venue ID',
    schedule_date DATE NOT NULL COMMENT 'Booking date',
    start_time TIME COMMENT 'Class start time',
    end_time TIME COMMENT 'Class end time',
    status VARCHAR(20) NOT NULL DEFAULT 'pending' COMMENT 'pending / confirmed / completed / cancelled / rejected / no_confirm / leave / leave_pending',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    confirm_time DATETIME COMMENT 'Confirmation time',
    leave_reason VARCHAR(500) COMMENT 'Leave reason',
    leave_time DATETIME COMMENT 'Leave request time',
    INDEX idx_student_date (student_id, schedule_date),
    INDEX idx_coach_date (coach_id, schedule_date),
    INDEX idx_venue_date (venue_id, schedule_date),
    INDEX idx_status_date (status, schedule_date),
    INDEX idx_schedule_slot (coach_id, schedule_date, start_time, end_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Booking record';

-- 课时充值记录
CREATE TABLE recharge_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL COMMENT 'User ID',
    hours INT NOT NULL COMMENT 'Hours recharged',
    amount DECIMAL(10,2) DEFAULT 0.00 COMMENT 'Amount (manual record)',
    remark VARCHAR(200) COMMENT 'Remark',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Recharge record';

-- 通知记录表（WebSocket 推送同时落库，供通知中心/离线历史查看）
CREATE TABLE notification (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '通知ID',
    user_id BIGINT NOT NULL COMMENT '接收通知的用户ID',
    type VARCHAR(30) NOT NULL COMMENT '通知类型：BOOKING_NEW/BOOKING_CONFIRMED/BOOKING_REJECTED/LEAVE_NEW/LEAVE_APPROVED/LEAVE_REJECTED',
    title VARCHAR(100) COMMENT '通知标题',
    content VARCHAR(500) COMMENT '通知内容',
    booking_id BIGINT COMMENT '关联的预约ID',
    is_read TINYINT NOT NULL DEFAULT 0 COMMENT '是否已读：0-未读，1-已读',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_notification_user (user_id, create_time),
    INDEX idx_notification_read (user_id, is_read)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通知记录表';

-- ============================================================
-- 默认数据
-- 默认账号（口令为公开的初始化口令，演示环境使用；正式部署请立即修改）：
--   admin / admin123        管理员
--   coach1 / coach123       教练
--   coach2 / coach123       教练
--   student1 / student123   学生（10 课时）
--   student2 / student123   学生（5 课时）
-- 密码为 MD5(明文)，与后端登录逻辑一致。
-- ============================================================
INSERT INTO sys_user (username, password, nickname, phone, user_type, remaining_hours, status) VALUES
('admin', MD5('admin123'), 'Administrator', '13800000000', 'admin', 0, 1),
('coach1', MD5('coach123'), 'Coach Wang', '13800000001', 'coach', 0, 1),
('coach2', MD5('coach123'), 'Coach Li', '13800000002', 'coach', 0, 1),
('student1', MD5('student123'), 'Student Zhang', '13800000003', 'student', 10, 1),
('student2', MD5('student123'), 'Student Chen', '13800000004', 'student', 5, 1);

INSERT INTO venue (name, location, status) VALUES
('Court 1', 'Building A, Floor 1', 1),
('Court 2', 'Building A, Floor 1', 1),
('Court 3', 'Building A, Floor 2', 1),
('Court 4', 'Building B, Floor 1', 1),
('Court 5', 'Building B, Floor 2', 1);
