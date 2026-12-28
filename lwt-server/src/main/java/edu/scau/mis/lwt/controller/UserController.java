package edu.scau.mis.lwt.controller;

import edu.scau.mis.lwt.common.annotation.RequirePermission;
import edu.scau.mis.lwt.common.base.BaseController;
import edu.scau.mis.lwt.common.result.Result;
import edu.scau.mis.lwt.common.security.PermissionCatalog;
import edu.scau.mis.lwt.service.AvatarService;
import edu.scau.mis.lwt.service.NotificationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * 用户在线状态管理控制器
 * <p>
 * 说明（2026-12-28 起）：在线标记仅用于状态参考/运维观察，
 *   不再用于决定是否推送——所有通知始终 WebSocket 推送并落库，
 *   离线用户也能在通知中心看到记录；isUserOnline 死代码已移除。
 * <p>
 * 在线状态的生命周期：
 *   1. 用户登录成功 → AuthController 自动标记在线
 *   2. 用户打开页面 → 前端主动调用 POST /user/online（可选）
 *   3. WebSocket 断开 → WebSocketEventListener 自动清除在线标记
 *   4. 用户关闭页面 → 前端调用 POST /user/offline（可选）
 *   5. 24 小时无活动 → Redis TTL 到期自动清除（兜底）
 *   6. 多标签页关闭其中一个 WebSocket 可能提前清除标记，仅影响参考状态，不影响通知
 */
@RestController
@RequestMapping("/user")
public class UserController extends BaseController {

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private AvatarService avatarService;

    /**
     * 标记用户在线
     * 前端可以在以下时机调用：
     *   - 页面加载完成时（onLoad）
     *   - 用户切换回页面时（onShow）
     * Redis 操作：SET user_online:{userId} "1" EX 86400
     */
    @PostMapping("/online")
    public Result<Void> setOnline(@RequestAttribute("userId") Long userId) {
        notificationService.setUserOnline(userId);
        return Result.ok();
    }

    /**
     * 标记用户离线
     * 前端可以在以下时机调用：
     *   - 页面关闭时（onHide / onUnload）
     *   - 用户退出登录时
     * Redis 操作：DEL user_online:{userId}
     * <p>
     * 即使前端忘记调用，WebSocket 断开时也会自动清除。
     */
    @PostMapping("/offline")
    public Result<Void> setOffline(@RequestAttribute("userId") Long userId) {
        notificationService.setUserOffline(userId);
        return Result.ok();
    }

    /**
     * 上传/替换当前用户头像（Phase A：OSS/本地存储，跨设备同步）。
     * multipart/form-data，字段名 file；JPG/PNG/WebP，默认最大 2MB（见 app.avatar.max-size-kb）。
     * @return 头像公开访问 URL（OSS 或 /uploads/...）
     */
    @PostMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequirePermission(PermissionCatalog.AVATAR_UPLOAD)
    public Result<String> uploadAvatar(@RequestAttribute("userId") Long userId,
                                       @RequestParam("file") MultipartFile file) {
        return Result.ok(avatarService.upload(userId, file));
    }

    /**
     * 删除当前用户头像（清空 avatar_url 并删存储对象）
     */
    @DeleteMapping("/avatar")
    @RequirePermission(PermissionCatalog.AVATAR_UPLOAD)
    public Result<Void> deleteAvatar(@RequestAttribute("userId") Long userId) {
        avatarService.delete(userId);
        return Result.ok();
    }
}
