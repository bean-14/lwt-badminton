package edu.scau.mis.lwt.controller;

import edu.scau.mis.lwt.common.base.BaseController;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.result.Result;
import edu.scau.mis.lwt.pojo.entity.Notification;
import edu.scau.mis.lwt.service.NotificationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/notifications")
public class NotificationController extends BaseController {

    @Autowired
    private NotificationService notificationService;

    @GetMapping
    public Result<List<Notification>> list(@RequestAttribute("userId") Long userId) {
        return Result.ok(notificationService.getNotifications(userId));
    }

    @PutMapping("/read/{id}")
    public Result<Void> markRead(@RequestAttribute("userId") Long userId, @PathVariable Long id) {
        if (!notificationService.markAsRead(id, userId)) {
            throw new BusinessException(403, "无权操作该通知");
        }
        return Result.ok();
    }

    @PutMapping("/read-all")
    public Result<Void> markAllRead(@RequestAttribute("userId") Long userId,
                                     @RequestBody(required = false) Map<String, Object> body) {
        List<Notification> list = notificationService.getNotifications(userId);
        list.stream().filter(n -> Integer.valueOf(0).equals(n.getIsRead())).forEach(n -> {
            notificationService.markAsRead(n.getId(), userId);
        });
        return Result.ok();
    }

    @DeleteMapping
    public Result<Void> clearAll(@RequestAttribute("userId") Long userId) {
        notificationService.clearNotifications(userId);
        return Result.ok();
    }
}
