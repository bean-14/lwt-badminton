-- ============================================================
-- 历史迁移：为 booking 增加 start_time / end_time / leave_reason / leave_time
-- 状态：已幂等化（2026-12 修复）
--
-- 说明：
--   * 全新安装请直接执行 schema.sql（已包含全部列），无需再跑本文件；
--   * 旧库（例如早期 lwt 库）可执行本文件补齐缺失列；
--   * 通过 information_schema 判断列是否已存在，重复执行不会报 Duplicate column。
-- ============================================================
USE lwt_booking;

DROP PROCEDURE IF EXISTS migrate_add_leave;
DELIMITER $$
CREATE PROCEDURE migrate_add_leave()
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking' AND COLUMN_NAME = 'start_time') THEN
        ALTER TABLE booking ADD COLUMN start_time TIME COMMENT 'Class start time' AFTER schedule_date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking' AND COLUMN_NAME = 'end_time') THEN
        ALTER TABLE booking ADD COLUMN end_time TIME COMMENT 'Class end time' AFTER start_time;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking' AND COLUMN_NAME = 'leave_reason') THEN
        ALTER TABLE booking ADD COLUMN leave_reason VARCHAR(500) COMMENT 'Leave reason' AFTER confirm_time;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'booking' AND COLUMN_NAME = 'leave_time') THEN
        ALTER TABLE booking ADD COLUMN leave_time DATETIME COMMENT 'Leave request time' AFTER leave_reason;
    END IF;
    ALTER TABLE booking
        MODIFY COLUMN status VARCHAR(20) NOT NULL DEFAULT 'pending'
        COMMENT 'pending / confirmed / completed / cancelled / rejected / no_confirm / leave / leave_pending';
END$$
DELIMITER ;

CALL migrate_add_leave();
DROP PROCEDURE IF EXISTS migrate_add_leave;
