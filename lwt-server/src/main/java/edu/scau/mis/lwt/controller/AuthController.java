package edu.scau.mis.lwt.controller;

import edu.scau.mis.lwt.common.base.BaseController;
import edu.scau.mis.lwt.common.annotation.RequirePermission;
import edu.scau.mis.lwt.common.result.Result;
import edu.scau.mis.lwt.pojo.dto.LoginDTO;
import edu.scau.mis.lwt.pojo.dto.RegisterDTO;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.service.NotificationService;
import edu.scau.mis.lwt.service.SysUserService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 认证控制器
 * 处理用户登录、注册和获取用户信息等公开接口（无需JWT认证）
 */
@RestController
@RequestMapping("/auth")
@Validated
public class AuthController extends BaseController {

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private NotificationService notificationService;

    /**
     * 用户登录接口
     * <p>
     * 登录成功后自动在 Redis 中标记用户在线（user_online:{userId}）。
     * 说明：该标记仅作状态参考；通知始终 WebSocket 推送并落库，不依赖在线状态。
     * 在线状态也会在前端打开页面时通过 POST /user/online 更新，
     * 以及 WebSocket 断开时由 WebSocketEventListener 自动清除。
     *
     * @param loginDTO 登录信息（用户名、密码）
     * @return 包含JWT令牌的用户信息
     */
    @PostMapping("/login")
    public Result<Map<String, Object>> login(@Valid @RequestBody LoginDTO loginDTO) {
        Map<String, Object> result = sysUserService.login(loginDTO);
        // 登录成功，在 Redis 中标记用户在线
        // Redis SET user_online:{userId} "1" EX 86400
        Object userIdObj = result.get("userId");
        if (userIdObj != null) {
            notificationService.setUserOnline(Long.valueOf(userIdObj.toString()));
        }
        return Result.ok(result);
    }

    /**
     * 用户注册接口
     * @param registerDTO 注册信息（用户名、密码、用户类型等）
     * @return 成功响应
     */
    @PostMapping("/register")
    public Result<Void> register(@Valid @RequestBody RegisterDTO registerDTO) {
        sysUserService.register(registerDTO);
        return Result.ok();
    }

    /**
     * 退出登录
     * <p>
     * 删除服务端保存的会话令牌（user:token:{userId}）并清除在线标记。
     * 退出后旧 JWT 立即失效，即使客户端仍保留也无法再访问受保护接口。
     *
     * @param userId 从JWT解析出的用户ID
     * @return 成功响应
     */
    @PostMapping("/logout")
    public Result<Void> logout(@RequestAttribute("userId") Long userId) {
        sysUserService.logout(userId);
        return Result.ok();
    }

    /**
     * 获取当前登录用户信息
     * @param userId 从JWT解析出的用户ID（由拦截器设置）
     * @return 用户详细信息
     */
    @GetMapping("/info")
    @RequirePermission("profile:view")
    public Result<SysUser> getUserInfo(@RequestAttribute("userId") Long userId) {
        return Result.ok(sysUserService.getUserInfo(userId));
    }

    /**
     * 修改用户资料（昵称、手机号）
     * @param userId 从JWT解析出的用户ID
     * @param nickname 新昵称（可选）
     * @param phone 新手机号（可选）
     * @return 成功响应
     */
    @PostMapping("/profile")
    @RequirePermission("profile:edit")
    public Result<Void> updateProfile(@RequestAttribute("userId") Long userId,
                                      @RequestParam(required = false) String nickname,
                                      @RequestParam(required = false) String phone) {
        if (nickname != null && nickname.trim().length() > 50) {
            throw new edu.scau.mis.lwt.common.exception.BusinessException(400, "昵称长度不能超过 50 个字符");
        }
        if (phone != null && !phone.trim().isEmpty() && !phone.trim().matches("^1[3-9]\\d{9}$")) {
            throw new edu.scau.mis.lwt.common.exception.BusinessException(400, "手机号格式不正确");
        }
        SysUser user = new SysUser();
        user.setId(userId);
        if (nickname != null) {
            user.setNickname(nickname.trim());
        }
        if (phone != null) {
            user.setPhone(phone.trim());
        }
        sysUserService.updateById(user);
        return Result.ok();
    }
}
