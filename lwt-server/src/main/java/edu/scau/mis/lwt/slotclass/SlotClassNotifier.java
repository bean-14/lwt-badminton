package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import edu.scau.mis.lwt.mapper.NotificationMapper;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.pojo.entity.Notification;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 时段班课通知：沿用老项目的“站内通知落库 + STOMP WebSocket 推送”模式。
 *
 * <p>通知在事务提交后发送，避免事务回滚后误推消息；发送失败只记日志，不影响业务事务。
 * 新通知类型均为 {@code slotSignup} 的无 bookingId 事件，前端通知列表按 title/content 展示。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SlotClassNotifier {

    private final SimpMessagingTemplate messagingTemplate;
    private final NotificationMapper notificationMapper;
    private final SysUserMapper sysUserMapper;

    public void notifyStudent(Long studentId, String type, String title, String content) {
        afterCommit(() -> deliver("/topic/student/" + studentId, studentId, type, title, content));
    }

    public void notifyCoach(Long coachId, String type, String title, String content) {
        afterCommit(() -> deliver("/topic/coach/" + coachId, coachId, type, title, content));
    }

    /** 通知所有启用的管理员（站内通知 + /topic/admin/{id}）。 */
    public void notifyAdmins(String type, String title, String content) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysUser::getUserType, "admin").eq(SysUser::getStatus, 1);
        List<SysUser> admins = sysUserMapper.selectList(wrapper);
        for (SysUser admin : admins) {
            notifyAdmin(admin.getId(), type, title, content);
        }
    }

    public void notifyAdmin(Long adminId, String type, String title, String content) {
        afterCommit(() -> deliver("/topic/admin/" + adminId, adminId, type, title, content));
    }

    private void deliver(String destination, Long userId, String type, String title, String content) {
        try {
            Map<String, Object> message = new HashMap<>();
            message.put("type", type);
            message.put("title", title);
            message.put("message", content);
            message.put("content", content);
            message.put("timestamp", System.currentTimeMillis());
            messagingTemplate.convertAndSend(destination, message);
        } catch (Exception e) {
            log.warn("时段班课 WebSocket 推送失败: destination={}, type={}, msg={}", destination, type, e.getMessage());
        }
        try {
            Notification n = new Notification();
            n.setUserId(userId);
            n.setType(type);
            n.setTitle(truncate(title, 100));
            n.setContent(truncate(content, 500));
            n.setIsRead(0);
            notificationMapper.insert(n);
        } catch (Exception e) {
            log.warn("时段班课站内通知落库失败: userId={}, type={}, msg={}", userId, type, e.getMessage());
        }
    }

    private void afterCommit(Runnable action) {
        Runnable safe = () -> {
            try {
                action.run();
            } catch (Exception e) {
                log.warn("时段班课通知发送失败: {}", e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    safe.run();
                }
            });
        } else {
            safe.run();
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
