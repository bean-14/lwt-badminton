-- ============================================================
-- Phase A (2026-12-28) 增量迁移：头像 URL 字段
-- 说明：
--   1. 仅用于已有 lwt_booking 库的增量升级；全新初始化请直接使用 schema.sql（已含该字段）。
--   2. 可重复执行：字段存在时不做任何修改。
--   3. 本脚本不涉及 lwt 源库；请勿在 lwt 库执行。
-- 用法：mysql -u root -p < sql/migration_phase_a_20261228.sql
-- ============================================================
USE lwt_booking;

SET @has_avatar := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'sys_user'
      AND COLUMN_NAME = 'avatar_url'
);
SET @sql := IF(
    @has_avatar = 0,
    'ALTER TABLE sys_user ADD COLUMN avatar_url VARCHAR(512) NULL COMMENT ''Avatar URL (Phase A: server/OSS storage)'' AFTER phone',
    'SELECT ''sys_user.avatar_url already exists'' AS info'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
