package edu.scau.mis.lwt.controller;

import edu.scau.mis.lwt.common.base.BaseController;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.result.Result;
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
