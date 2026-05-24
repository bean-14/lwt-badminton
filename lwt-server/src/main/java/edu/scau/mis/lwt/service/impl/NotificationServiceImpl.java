package edu.scau.mis.lwt.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import edu.scau.mis.lwt.mapper.NotificationMapper;
import edu.scau.mis.lwt.pojo.entity.Notification;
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

    @Autowired
    private SimpMessagingTemplate messagingTemplate;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private NotificationMapper notificationMapper;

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

    @Override
    public boolean isUserOnline(Long userId) {
        String val = redisTemplate.opsForValue().get(ONLINE_PREFIX + userId);
        return "1".equals(val);
    }

    @Override
    public void setUserOnline(Long userId) {
        redisTemplate.opsForValue().set(ONLINE_PREFIX + userId, "1", 1, TimeUnit.DAYS);
    }

    @Override
    public void setUserOffline(Long userId) {
        redisTemplate.delete(ONLINE_PREFIX + userId);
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
        log.info("WebSocket pushed to coach {}: leave request booking {}", coachId, bookingId);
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
    public List<Notification> getNotifications(Long userId) {
        LambdaQueryWrapper<Notification> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Notification::getUserId, userId)
               .orderByDesc(Notification::getCreateTime);
        return notificationMapper.selectList(wrapper);
    }

    @Override
    public void markAsRead(Long notificationId) {
        Notification n = new Notification();
        n.setId(notificationId);
        n.setIsRead(1);
        notificationMapper.updateById(n);
    }

    @Override
    public void clearNotifications(Long userId) {
        LambdaQueryWrapper<Notification> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Notification::getUserId, userId);
        notificationMapper.delete(wrapper);
    }
}
