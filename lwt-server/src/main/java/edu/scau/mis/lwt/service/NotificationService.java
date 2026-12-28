package edu.scau.mis.lwt.service;

import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.pojo.entity.Notification;
import java.util.List;

/**
 * 通知服务接口
 * <p>
 * 负责：
 * 1. WebSocket 实时推送（始终推送 + 持久化通知，离线用户可在通知中心看到）
 * 2. 在线状态标记（Redis，user_online:{id}，仅参考；不决定是否推送）
 * <p>
 * 这里的"通知"指的是内存中的实时推送（WebSocket），
 * 和 MQ（RabbitMQ）不同：MQ 是跨服务、可持久化、保证最终送达的异步消息。
 * 两者是互补关系：WebSocket 追求"快"，MQ 追求"稳"。
 */
public interface NotificationService {

    /**
     * 标记用户在线
     * 在 Redis 中写入 "user_online:{userId}" = "1"，有效期 1 天。
     * 说明：该标记仅用于展示/状态参考，不决定是否推送；通知始终 WS 推送 + 落库。
     */
    void setUserOnline(Long userId);

    /**
     * 标记用户离线
     * 从 Redis 中删除 "user_online:{userId}"。
     */
    void setUserOffline(Long userId);

    /**
     * 注册一个 WebSocket 在线会话（多标签页在线计数）。
     * 同一用户多个 WS 会话都会加入 Redis Set，最后一个会话断开时才清除在线标记。
     */
    void registerOnlineSession(Long userId, String sessionId);

    /**
     * 注销一个 WebSocket 会话；仅当该用户已无任何 WS 会话时才标记离线。
     */
    void unregisterOnlineSession(Long userId, String sessionId);

    /**
     * 推送新预约通知给教练（WebSocket）
     * 向 STOMP 频道 /topic/coach/{coachId} 发送消息。
     * 教练前端如果订阅了此频道，会实时收到弹窗。
     */
    void notifyCoachNewBooking(Long coachId, Long bookingId, String studentName);

    /**
     * 推送确认成功通知给学员（WebSocket）
     * 向 STOMP 频道 /topic/student/{studentId} 发送消息。
     * 学员前端收到后可以自动刷新页面，显示"教练已确认"。
     */
    void notifyStudentConfirmed(Long studentId, Long bookingId, String coachName);

    /**
     * 推送请假申请通知给教练（WebSocket）
     * 学生发起当天请假时调用。
     */
    void notifyCoachLeaveRequest(Long coachId, Long bookingId, String studentName);

    /**
     * 学生提前请假（自动同意、已取消并退课时）：通知对应教练 + 所有启用管理员
     */
    void notifyLeaveAutoApproved(Long coachId, Long bookingId, String studentName);

    /**
     * 推送请假批准通知给学员（WebSocket）
     * 教练同意请假时调用。
     */
    void notifyStudentLeaveApproved(Long studentId, Long bookingId);

    /**
     * 推送请假拒绝通知给学员（WebSocket）
     * 教练拒绝请假时调用。
     */
    void notifyStudentLeaveRejected(Long studentId, Long bookingId);

    /**
     * 推送拒绝预约通知给学员（WebSocket）
     * 教练拒绝预约时调用。
     */
    void notifyStudentRejected(Long studentId, Long bookingId);

    /**
     * 获取用户的通知列表（按时间倒序，最多 limit 条，防止一次性拉取全部）
     */
    List<Notification> getNotifications(Long userId, int limit);

    /**
     * 通知真正分页列表（按 createTime、id 倒序；pageSize 上限 100）
     */
    PageHelper<Notification> getNotificationsPage(Long userId, Integer pageNum, Integer pageSize);

    /**
     * 当前用户未读通知数量（铃铛角标使用）
     */
    long getUnreadCount(Long userId);

    /**
     * 标记通知为已读
     * @param notificationId 通知ID
     * @param userId 当前登录用户ID（用于归属校验，只能操作自己的通知）
     * @return true=成功，false=通知不存在或不属于当前用户
     */
    boolean markAsRead(Long notificationId, Long userId);

    /**
     * 将当前用户所有未读通知标记为已读（单条 UPDATE，不逐条查询/更新）
     */
    void markAllAsRead(Long userId);

    /**
     * 清空用户所有通知
     */
    void clearNotifications(Long userId);
}
