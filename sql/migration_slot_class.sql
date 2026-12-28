-- ============================================================
-- 时段班课（M12 移植）增量迁移：可重复执行，不清空既有数据。
-- 全新安装直接执行 schema.sql 即可（已包含同样结构）。
-- 内容：sys_user.group_id + student_group / time_slot_template /
--       time_slot_template_day / time_slot / slot_class / slot_signup
-- ============================================================
USE lwt_booking;

DROP PROCEDURE IF EXISTS migrate_add_student_group;
DELIMITER $$
CREATE PROCEDURE migrate_add_student_group()
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'group_id') THEN
        ALTER TABLE sys_user ADD COLUMN group_id BIGINT NULL COMMENT 'Student group id (student_group.id)' AFTER phone;
    END IF;
END$$
DELIMITER ;
CALL migrate_add_student_group();
DROP PROCEDURE IF EXISTS migrate_add_student_group;

CREATE TABLE IF NOT EXISTS student_group (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(40) NOT NULL,
    description VARCHAR(200) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    version BIGINT NOT NULL DEFAULT 0,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_student_group_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Student groups for slot-class booking';

CREATE TABLE IF NOT EXISTS time_slot_template (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(80) NOT NULL,
    venue_id BIGINT NOT NULL,
    recurrence VARCHAR(8) NOT NULL,
    active_from DATE NULL,
    active_until DATE NULL,
    signup_cutoff_hours INT NOT NULL DEFAULT 24,
    min_group_size INT NOT NULL DEFAULT 1,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    version BIGINT NOT NULL DEFAULT 0,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_ts_template_status (status),
    INDEX idx_ts_template_venue (venue_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Time-slot template (weekly / once)';

CREATE TABLE IF NOT EXISTS time_slot_template_day (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    template_id BIGINT NOT NULL,
    day_of_week TINYINT NULL,
    occurrence_date DATE NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_ts_template_day_template (template_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Template time slots; WEEKLY uses day_of_week, ONCE uses occurrence_date';

CREATE TABLE IF NOT EXISTS time_slot (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    template_id BIGINT NOT NULL,
    title VARCHAR(80) NOT NULL,
    venue_id BIGINT NOT NULL,
    schedule_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    signup_deadline DATETIME NOT NULL,
    min_group_size INT NOT NULL DEFAULT 1,
    status VARCHAR(16) NOT NULL DEFAULT 'OPEN',
    version BIGINT NOT NULL DEFAULT 0,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_time_slot_template_start (template_id, schedule_date, start_time),
    INDEX idx_time_slot_status_deadline (status, signup_deadline),
    INDEX idx_time_slot_venue_time (venue_id, schedule_date, start_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Concrete bookable time-slot instances';

CREATE TABLE IF NOT EXISTS slot_class (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    time_slot_id BIGINT NOT NULL,
    group_id BIGINT NOT NULL,
    venue_id BIGINT NOT NULL,
    schedule_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    coach_id BIGINT NULL,
    coach_schedule_id BIGINT NULL,
    member_count INT NOT NULL DEFAULT 0,
    assigned_at DATETIME NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'FORMED',
    version BIGINT NOT NULL DEFAULT 0,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_slot_class_slot_group (time_slot_id, group_id),
    INDEX idx_slot_class_status (status, time_slot_id),
    INDEX idx_slot_class_coach (coach_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Temporary class formed by settlement, then assigned to a coach';

CREATE TABLE IF NOT EXISTS slot_signup (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    time_slot_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    group_id BIGINT NOT NULL,
    class_id BIGINT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'REGISTERED',
    excluded_reason VARCHAR(200) NULL,
    cancelled_at DATETIME NULL,
    version BIGINT NOT NULL DEFAULT 0,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_slot_signup_slot_student (time_slot_id, student_id),
    INDEX idx_slot_signup_student (student_id, status, create_time),
    INDEX idx_slot_signup_slot_group (time_slot_id, group_id, status),
    INDEX idx_slot_signup_class (class_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Student intent signups for time-slot instances';
