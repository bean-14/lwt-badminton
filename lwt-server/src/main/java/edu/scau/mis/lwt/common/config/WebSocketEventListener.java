package edu.scau.mis.lwt.common.config;

import edu.scau.mis.lwt.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/**
 * WebSocket 断开事件监听器
 * <p>
 * 当用户关闭浏览器、切换页面或网络断开时，WebSocket 连接会断开。
 * Phase A 起使用会话集合精确计数：每个 WS 会话有独立 sessionId，
 * 只有该用户的最后一个 WS 会话断开时才清除在线标记（多标签页场景）。
 */
@Component
public class WebSocketEventListener {

    private static final Logger log = LoggerFactory.getLogger(WebSocketEventListener.class);

    @Autowired
    private NotificationService notificationService;

    /**
     * 监听 WebSocket 断开事件
     * SessionDisconnectEvent 是 Spring 在 WebSocket 连接断开时自动发布的事件。
     * 这里通过 event.getUser() 拿到断开的用户 ID，然后从 Redis 清除在线标记。
     */
    @EventListener
    public void handleWebSocketDisconnect(SessionDisconnectEvent event) {
        String userId = event.getUser() != null ? event.getUser().getName() : null;
        if (userId != null) {
            // 移除当前 sessionId；若还有其它标签页/连接在线则保持在线标记
            notificationService.unregisterOnlineSession(Long.valueOf(userId), event.getSessionId());
            log.info("User {} WebSocket session {} disconnected (online kept if other sessions remain)",
                    userId, event.getSessionId());
        }
    }
}
