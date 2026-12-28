package edu.scau.mis.lwt.common.interceptor;

import edu.scau.mis.lwt.common.annotation.RequireRole;
import edu.scau.mis.lwt.common.annotation.RequirePermission;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.exception.ErrorCode;
import edu.scau.mis.lwt.common.security.PermissionCatalog;
import edu.scau.mis.lwt.common.security.UserSessionValidator;
import edu.scau.mis.lwt.common.utils.JwtUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Arrays;

/**
 * JWT 鉴权拦截器
 * <p>
 * 除了校验 JWT 签名与过期时间，还会比对 Redis 中保存的当前会话令牌
 * （user:token:{userId}）。这样登出、重复登录后旧令牌会立即失效。
 */
@Component
public class JwtInterceptor implements HandlerInterceptor {

    /** 与 SysUserServiceImpl 登录时写入的 key 保持一致 */
    public static final String USER_TOKEN_PREFIX = "user:token:";

    @Autowired
    private JwtUtils jwtUtils;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    /** server 模块提供；common 单独使用时可为空（退回仅 JWT + Redis 校验） */
    @Autowired(required = false)
    private UserSessionValidator userSessionValidator;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String token = request.getHeader("Authorization");

        if (!StringUtils.hasText(token)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }

        if (token.startsWith("Bearer ")) {
            token = token.substring(7);
        }

        try {
            Long userId = jwtUtils.getUserId(token);
            if (userId == null) {
                throw new BusinessException(ErrorCode.UNAUTHORIZED);
            }

            // 会话校验：登出/重新登录后旧 token 必须失效
            String cachedToken = stringRedisTemplate.opsForValue().get(USER_TOKEN_PREFIX + userId);
            if (!StringUtils.hasText(cachedToken) || !cachedToken.equals(token)) {
                throw new BusinessException(ErrorCode.UNAUTHORIZED);
            }

            request.setAttribute("userId", userId);
            request.setAttribute("username", jwtUtils.getUsername(token));

            String userType = jwtUtils.getUserType(token);
            request.setAttribute("userType", userType);

            // 账号被禁用/删除或角色被修改后，旧 token 立即失效
            if (userSessionValidator != null && !userSessionValidator.isActive(userId, userType)) {
                throw new BusinessException(ErrorCode.UNAUTHORIZED);
            }

            if (handler instanceof HandlerMethod handlerMethod) {
                RequireRole requireRole = handlerMethod.getMethodAnnotation(RequireRole.class);
                if (requireRole == null) {
                    requireRole = handlerMethod.getBeanType().getAnnotation(RequireRole.class);
                }
                if (requireRole != null) {
                    if (userType == null || !Arrays.asList(requireRole.value()).contains(userType)) {
                        throw new BusinessException(ErrorCode.FORBIDDEN);
                    }
                }
                // 静态角色权限（按钮/接口级）：@RequirePermission
                RequirePermission requirePermission = handlerMethod.getMethodAnnotation(RequirePermission.class);
                if (requirePermission == null) {
                    requirePermission = handlerMethod.getBeanType().getAnnotation(RequirePermission.class);
                }
                if (requirePermission != null
                        && !PermissionCatalog.has(userType, requirePermission.value())) {
                    throw new BusinessException(ErrorCode.PERMISSION_DENIED);
                }
            }

            return true;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            // JWT 过期/签名错误/格式错误等统一按未登录处理，前端据 401 清会话并跳登录
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
    }
}
