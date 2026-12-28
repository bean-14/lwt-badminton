package edu.scau.mis.lwt.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.mapper.NotificationMapper;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.pojo.entity.Notification;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
public class NotificationServiceImpl implements NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationServiceImpl.class);
    private static final String ONLINE_PREFIX = "user_online:";
    private static final String WS_SESSIONS_PREFIX = "user_ws_sessions:";

    @Autowired
    private SimpMessagingTemplate messagingTemplate;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private NotificationMapper notificationMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    private void saveNotification(Long userId, String type, String title, String content, Long bookingId) {
        Notification n = new Notification();
        n.setUserId(userId);
        n.setType(type);
        n.setTitle(title);
        n.setContent(content);
        n.setBookingId(bookingId);
        n.setIsRead(0);
        notificationMapper.insert(n);
    }

    /**
     * 向所有管理员发送通知（WebSocket 频道 /topic/admin/{adminId} + 持久化）
     * 管理员通知中心据此展示新预约 / 请假申请等关键事件。
     */
    private void notifyAdmins(String type, String title, String content, Long bookingId, Map<String, Object> extra) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysUser::getUserType, "admin").eq(SysUser::getStatus, 1);
        List<SysUser> admins = sysUserMapper.selectList(wrapper);
        for (SysUser admin : admins) {
            Map<String, Object> message = new HashMap<>();
            message.put("type", type);
            message.put("bookingId", bookingId);
            message.put("title", title);
            message.put("message", content);
            message.put("timestamp", System.currentTimeMillis());
            if (extra != null) {
                message.putAll(extra);
            }
            messagingTemplate.convertAndSend("/topic/admin/" + admin.getId(), message);
            try {
                saveNotification(admin.getId(), type, title, content, bookingId);
            } catch (Exception e) {
                log.warn("Save admin notification failed for admin {}: {}", admin.getId(), e.getMessage());
            }
        }
    }

    @Override
    public void setUserOnline(Long userId) {
        redisTemplate.opsForValue().set(ONLINE_PREFIX + userId, "1", 1, TimeUnit.DAYS);
    }

    @Override
    public void setUserOffline(Long userId) {
        redisTemplate.delete(WS_SESSIONS_PREFIX + userId);
        redisTemplate.delete(ONLINE_PREFIX + userId);
    }

    @Override
    public void registerOnlineSession(Long userId, String sessionId) {
        if (userId == null || sessionId == null) {
            return;
        }
        String key = WS_SESSIONS_PREFIX + userId;
        redisTemplate.opsForSet().add(key, sessionId);
        redisTemplate.expire(key, 1, TimeUnit.DAYS);
        setUserOnline(userId);
    }

    @Override
    public void unregisterOnlineSession(Long userId, String sessionId) {
        if (userId == null) {
            return;
        }
        String key = WS_SESSIONS_PREFIX + userId;
        if (sessionId != null) {
            redisTemplate.opsForSet().remove(key, sessionId);
        }
        Long remaining = redisTemplate.opsForSet().size(key);
        if (remaining == null || remaining == 0) {
            // 最后一个 WebSocket 会话断开：才真正清在线标记
            redisTemplate.delete(key);
            redisTemplate.delete(ONLINE_PREFIX + userId);
        } else {
            // 还有其他标签页/连接在线：保持在线，续期
            redisTemplate.expire(key, 1, TimeUnit.DAYS);
            setUserOnline(userId);
        }
    }

    @Override
    public void notifyCoachNewBooking(Long coachId, Long bookingId, String studentName) {
        Map<String, Object> message = new HashMap<>();
        message.put("type", "BOOKING_NEW");
        message.put("bookingId", bookingId);
        message.put("studentName", studentName);
        message.put("timestamp", System.currentTimeMillis());
        messagingTemplate.convertAndSend("/topic/coach/" + coachId, message);
        saveNotification(coachId, "BOOKING_NEW", "新预约通知", "学生 " + studentName + " 预约了课程", bookingId);
        notifyAdmins("BOOKING_NEW", "新预约通知", "学生 " + studentName + " 预约了课程", bookingId,
                Map.of("studentName", studentName));
        log.info("WebSocket pushed to coach {}: new booking {}", coachId, bookingId);
    }

    @Override
    public void notifyStudentConfirmed(Long studentId, Long bookingId, String coachName) {
        Map<String, Object> message = new HashMap<>();
        message.put("type", "BOOKING_CONFIRMED");
        message.put("bookingId", bookingId);
        message.put("coachName", coachName);
        message.put("message", "教练已确认，预约成功！");
        message.put("timestamp", System.currentTimeMillis());
        messagingTemplate.convertAndSend("/topic/student/" + studentId, message);
        saveNotification(studentId, "BOOKING_CONFIRMED", "预约已确认", "教练 " + coachName + " 已确认预约", bookingId);
        log.info("WebSocket pushed to student {}: booking confirmed {}", studentId, bookingId);
    }

    @Override
    public void notifyCoachLeaveRequest(Long coachId, Long bookingId, String studentName) {
        Map<String, Object> message = new HashMap<>();
        message.put("type", "LEAVE_NEW");
        message.put("bookingId", bookingId);
        message.put("studentName", studentName);
        message.put("timestamp", System.currentTimeMillis());
        messagingTemplate.convertAndSend("/topic/coach/" + coachId, message);
        saveNotification(coachId, "LEAVE_NEW", "学生请假申请", "学生 " + studentName + " 申请请假", bookingId);
        notifyAdmins("LEAVE_NEW", "学生请假申请", "学生 " + studentName + " 申请请假", bookingId,
                Map.of("studentName", studentName));
        log.info("WebSocket pushed to coach {}: leave request booking {}", coachId, bookingId);
    }

    @Override
    public void notifyLeaveAutoApproved(Long coachId, Long bookingId, String studentName) {
        String title = "学生提前请假";
        String content = "学生 " + studentName + " 已提前请假，课程已取消并退还 1 课时";
        Map<String, Object> message = new HashMap<>();
        message.put("type", "LEAVE_AUTO_APPROVED");
        message.put("bookingId", bookingId);
        message.put("studentName", studentName);
        message.put("title", title);
        message.put("message", content);
        message.put("timestamp", System.currentTimeMillis());
        messagingTemplate.convertAndSend("/topic/coach/" + coachId, message);
        saveNotification(coachId, "LEAVE_AUTO_APPROVED", title, content, bookingId);
        notifyAdmins("LEAVE_AUTO_APPROVED", title, content, bookingId,
                Map.of("studentName", studentName));
        log.info("WebSocket pushed to coach {} and admins: early leave booking {}", coachId, bookingId);
    }

    @Override
    public void notifyStudentLeaveApproved(Long studentId, Long bookingId) {
        Map<String, Object> message = new HashMap<>();
        message.put("type", "LEAVE_APPROVED");
        message.put("bookingId", bookingId);
        message.put("message", "请假已批准");
        message.put("timestamp", System.currentTimeMillis());
        messagingTemplate.convertAndSend("/topic/student/" + studentId, message);
        saveNotification(studentId, "LEAVE_APPROVED", "请假已批准", "您的请假已通过", bookingId);
        log.info("WebSocket pushed to student {}: leave approved {}", studentId, bookingId);
    }

    @Override
    public void notifyStudentLeaveRejected(Long studentId, Long bookingId) {
        Map<String, Object> message = new HashMap<>();
        message.put("type", "LEAVE_REJECTED");
        message.put("bookingId", bookingId);
        message.put("message", "请假被拒绝");
        message.put("timestamp", System.currentTimeMillis());
        messagingTemplate.convertAndSend("/topic/student/" + studentId, message);
        saveNotification(studentId, "LEAVE_REJECTED", "请假被拒绝", "您的请假被拒绝", bookingId);
        log.info("WebSocket pushed to student {}: leave rejected {}", studentId, bookingId);
    }

    @Override
    public void notifyStudentRejected(Long studentId, Long bookingId) {
        Map<String, Object> message = new HashMap<>();
        message.put("type", "BOOKING_REJECTED");
        message.put("bookingId", bookingId);
        message.put("message", "教练已拒绝预约");
        message.put("timestamp", System.currentTimeMillis());
        messagingTemplate.convertAndSend("/topic/student/" + studentId, message);
        saveNotification(studentId, "BOOKING_REJECTED", "预约被拒绝", "教练拒绝了您的预约", bookingId);
        log.info("WebSocket pushed to student {}: booking rejected {}", studentId, bookingId);
    }

    @Override
    public List<Notification> getNotifications(Long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        LambdaQueryWrapper<Notification> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Notification::getUserId, userId)
               .orderByDesc(Notification::getCreateTime)
               .orderByDesc(Notification::getId)
               .last("LIMIT " + safeLimit);
        return notificationMapper.selectList(wrapper);
    }

    @Override
    public PageHelper<Notification> getNotificationsPage(Long userId, Integer pageNum, Integer pageSize) {
        int safePageNum = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int safePageSize = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 100);
        LambdaQueryWrapper<Notification> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Notification::getUserId, userId)
               .orderByDesc(Notification::getCreateTime)
               .orderByDesc(Notification::getId);
        Page<Notification> page = notificationMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return new PageHelper<>(safePageNum, safePageSize, page.getTotal(), page.getRecords());
    }

    @Override
    public long getUnreadCount(Long userId) {
        Long count = notificationMapper.selectCount(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(Notification::getIsRead, 0));
        return count == null ? 0L : count;
    }

    @Override
    public boolean markAsRead(Long notificationId, Long userId) {
        Notification existing = notificationMapper.selectOne(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getId, notificationId)
                .eq(Notification::getUserId, userId));
        if (existing == null) {
            return false;
        }
        if (Integer.valueOf(1).equals(existing.getIsRead())) {
            return true;
        }
        LambdaUpdateWrapper<Notification> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Notification::getId, notificationId)
               .eq(Notification::getUserId, userId)
               .set(Notification::getIsRead, 1);
        notificationMapper.update(null, wrapper);
        return true;
    }

    @Override
    public void markAllAsRead(Long userId) {
        Notification update = new Notification();
        update.setIsRead(1);
        notificationMapper.update(update, new LambdaUpdateWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(Notification::getIsRead, 0));
    }

    @Override
    public void clearNotifications(Long userId) {
        LambdaQueryWrapper<Notification> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Notification::getUserId, userId);
        notificationMapper.delete(wrapper);
    }
}
