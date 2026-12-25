-- 通知记录表（可单独执行；schema.sql 已包含本表，全新安装只需跑 schema.sql）
-- 用于持久化存储用户通知，支持离线通知和历史通知查看
-- 触发时机：预约、确认、请假、审批等操作时自动写入
USE lwt_booking;

CREATE TABLE IF NOT EXISTS notification (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '通知ID',
    user_id     BIGINT       NOT NULL COMMENT '接收通知的用户ID',
    type        VARCHAR(30)  NOT NULL COMMENT '通知类型：BOOKING_NEW/BOOKING_CONFIRMED/BOOKING_REJECTED/LEAVE_NEW/LEAVE_APPROVED/LEAVE_REJECTED',
    title       VARCHAR(100) COMMENT '通知标题',
    content     VARCHAR(500) COMMENT '通知内容',
    booking_id  BIGINT       COMMENT '关联的预约ID',
    is_read     TINYINT      NOT NULL DEFAULT 0 COMMENT '是否已读：0-未读，1-已读',
    create_time DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_notification_user (user_id, create_time),
    INDEX idx_notification_read (user_id, is_read)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通知记录表';
