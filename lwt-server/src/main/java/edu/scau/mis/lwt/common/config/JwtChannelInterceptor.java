package edu.scau.mis.lwt.common.config;

import edu.scau.mis.lwt.common.interceptor.JwtInterceptor;
import edu.scau.mis.lwt.common.security.UserSessionValidator;
import edu.scau.mis.lwt.common.utils.JwtUtils;
import edu.scau.mis.lwt.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.Map;

/**
 * STOMP 鉴权拦截器
 * <p>
 * 安全增强（2026-12）：
 * <ul>
 *   <li>CONNECT：校验 JWT 签名、过期时间，并比对 Redis 会话令牌（与 HTTP 鉴权一致）；</li>
 *   <li>SUBSCRIBE：只允许订阅自己的频道 /topic/{student|coach|admin}/{自己的 userId}，
 *       防止任意登录用户订阅他人频道窃听通知；</li>
 *   <li>SEND：禁止客户端直接向 /topic/**、/queue/** 广播消息，防止伪造通知。</li>
 * </ul>
 */
@Component
public class JwtChannelInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(JwtChannelInterceptor.class);

    @Autowired
    private JwtUtils jwtUtils;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private UserSessionValidator userSessionValidator;

    /**
     * @Lazy 打破构造器循环依赖：
     * SlotClassNotifier -> SimpMessagingTemplate -> WebSocketConfig -> JwtChannelInterceptor
     * -> NotificationServiceImpl -> SimpMessagingTemplate。该字段只在 STOMP CONNECT 时使用，
     * 延迟注入不影响鉴权逻辑。
     */
    @Lazy
    @Autowired
    private NotificationService notificationService;

    /** 携带角色信息的 STOMP Principal */
    public static class StompPrincipal implements Principal {
        private final String userId;
        private final String userType;

        public StompPrincipal(String userId, String userType) {
            this.userId = userId;
            this.userType = userType;
        }

        @Override
        public String getName() {
            return userId;
        }

        public String getUserId() {
            return userId;
        }

        public String getUserType() {
            return userType;
        }
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            accessor = StompHeaderAccessor.wrap(message);
        }
        StompCommand command = accessor.getCommand();
        if (command == null) {
            return message;
        }

        if (StompCommand.CONNECT.equals(command)) {
            return handleConnect(message, accessor);
        }

        if (StompCommand.SUBSCRIBE.equals(command)) {
            Principal principal = accessor.getUser();
            if (!(principal instanceof StompPrincipal sp)) {
                log.warn("STOMP SUBSCRIBE rejected: no authenticated principal");
                throw new MessageDeliveryException("未认证，无法订阅");
            }
            String destination = accessor.getDestination();
            String expected = "/topic/" + sp.getUserType() + "/" + sp.getUserId();
            if (destination == null || !destination.equals(expected)) {
                log.warn("STOMP SUBSCRIBE rejected: user {} ({}) tried to subscribe {}",
                        sp.getUserId(), sp.getUserType(), destination);
                throw new MessageDeliveryException("无权订阅该频道");
            }
            return message;
        }

        if (StompCommand.SEND.equals(command)) {
            String destination = accessor.getDestination();
            if (destination != null && (destination.startsWith("/topic/") || destination.startsWith("/queue/"))) {
                log.warn("STOMP SEND rejected: client tried to publish to {}", destination);
                throw new MessageDeliveryException("禁止客户端直接向广播频道发送消息");
            }
            return message;
        }

        return message;
    }

    private Message<?> handleConnect(Message<?> message, StompHeaderAccessor accessor) {
        String token = accessor.getFirstNativeHeader("Authorization");

        if (token != null && token.startsWith("Bearer ")) {
            token = token.substring(7);
            try {
                Long userId = jwtUtils.getUserId(token);
                String userType = jwtUtils.getUserType(token);
                if (userId == null || userType == null) {
                    throw new IllegalArgumentException("missing userId/userType in token");
                }
                // 与 HTTP 一致：会话令牌必须与 Redis 中保存的当前令牌一致（登出/重登后旧 token 失效）
                String cachedToken = stringRedisTemplate.opsForValue()
                        .get(JwtInterceptor.USER_TOKEN_PREFIX + userId);
                if (cachedToken == null || !cachedToken.equals(token)) {
                    throw new IllegalArgumentException("token session expired");
                }
                if (!userSessionValidator.isActive(userId, userType)) {
                    throw new IllegalArgumentException("user disabled or role changed");
                }
                accessor.setUser(new StompPrincipal(String.valueOf(userId), userType));
                Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
                if (sessionAttributes != null) {
                    sessionAttributes.put("userId", userId);
                    sessionAttributes.put("userType", userType);
                }
                // 多标签页在线计数：每个 WS 会话加入 Redis Set；最后一个断开才离线
                notificationService.registerOnlineSession(userId, accessor.getSessionId());
                log.info("WebSocket CONNECT success: userId={}, userType={}, sessionId={}",
                        userId, userType, accessor.getSessionId());
                return message;
            } catch (Exception e) {
                log.warn("WebSocket CONNECT JWT parse failed: {}", e.getMessage());
            }
        } else {
            log.warn("WebSocket CONNECT missing or invalid Authorization header: {}",
                    token != null ? "no Bearer prefix" : "null");
        }

        StompHeaderAccessor error = StompHeaderAccessor.create(StompCommand.ERROR);
        error.setMessage("JWT authentication failed");
        return MessageBuilder.createMessage(new byte[0], error.getMessageHeaders());
    }
}
