package edu.scau.mis.lwt.controller;

import edu.scau.mis.lwt.common.base.BaseController;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.annotation.RequirePermission;
import edu.scau.mis.lwt.common.security.PermissionCatalog;
import edu.scau.mis.lwt.common.result.Result;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.pojo.entity.Notification;
import edu.scau.mis.lwt.service.NotificationService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/notifications")
@Validated
@RequirePermission(PermissionCatalog.NOTIFICATION_VIEW)
public class NotificationController extends BaseController {

    @Autowired
    private NotificationService notificationService;

    @GetMapping
    public Result<List<Notification>> list(
            @RequestAttribute("userId") Long userId,
            @RequestParam(defaultValue = "100") @Min(value = 1, message = "limit 必须大于等于 1")
            @Max(value = 200, message = "limit 不能超过 200") Integer limit) {
        return Result.ok(notificationService.getNotifications(userId, limit));
    }

    /**
     * 通知分页列表（Phase A：真正分页）
     * GET /notifications/page?pageNum=1&pageSize=10
     */
    @GetMapping("/page")
    public Result<PageHelper<Notification>> page(
            @RequestAttribute("userId") Long userId,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "pageNum 必须大于等于 1") Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "pageSize 必须大于等于 1")
            @Max(value = 100, message = "pageSize 不能超过 100") Integer pageSize) {
        return Result.ok(notificationService.getNotificationsPage(userId, pageNum, pageSize));
    }

    /**
     * 未读通知数量（铃铛角标，不必拉全量列表）
     */
    @GetMapping("/unread-count")
    public Result<Long> unreadCount(@RequestAttribute("userId") Long userId) {
        return Result.ok(notificationService.getUnreadCount(userId));
    }

    @PutMapping("/read/{id}")
    public Result<Void> markRead(@RequestAttribute("userId") Long userId, @PathVariable Long id) {
        if (!notificationService.markAsRead(id, userId)) {
            throw new BusinessException(403, "无权操作该通知");
        }
        return Result.ok();
    }

    @PutMapping("/read-all")
    public Result<Void> markAllRead(@RequestAttribute("userId") Long userId) {
        notificationService.markAllAsRead(userId);
        return Result.ok();
    }

    @DeleteMapping
    public Result<Void> clearAll(@RequestAttribute("userId") Long userId) {
        notificationService.clearNotifications(userId);
        return Result.ok();
    }
}
