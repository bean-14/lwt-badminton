package edu.scau.mis.lwt.slotclass;

import edu.scau.mis.lwt.common.annotation.RequireRole;
import edu.scau.mis.lwt.common.result.Result;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.slotclass.SlotClassModels.SlotSignupView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.StudentSlotProfile;
import edu.scau.mis.lwt.slotclass.SlotClassModels.TimeSlotView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.VersionRequest;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 学生端时段班课：查看可报名时段、意向报名、取消、我的报名。
 * 沿用老项目的用户名/密码 JWT 登录，不依赖微信手机号授权（个人主体小程序也能用）。
 */
@RestController
@RequestMapping("/student")
@RequireRole("student")
@Validated
public class SlotClassStudentController {

    private final SlotClassService service;

    public SlotClassStudentController(SlotClassService service) {
        this.service = service;
    }

    @GetMapping("/slotclass/profile")
    public Result<StudentSlotProfile> profile(@org.springframework.web.bind.annotation.RequestAttribute("userId") Long userId) {
        return Result.ok(service.studentProfile(userId));
    }

    @GetMapping("/time-slots")
    public Result<List<TimeSlotView>> listOpenTimeSlots(
            @org.springframework.web.bind.annotation.RequestAttribute("userId") Long userId) {
        return Result.ok(service.listOpenTimeSlots(userId));
    }

    @PostMapping("/time-slots/{timeSlotId}/signup")
    public Result<SlotSignupView> createSignup(
            @org.springframework.web.bind.annotation.RequestAttribute("userId") Long userId,
            @PathVariable Long timeSlotId) {
        return Result.ok("报名成功", service.createSignup(userId, timeSlotId));
    }

    @GetMapping("/signups")
    public Result<PageHelper<SlotSignupView>> listMySignups(
            @org.springframework.web.bind.annotation.RequestAttribute("userId") Long userId,
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize,
            @RequestParam(required = false) String status) {
        return Result.ok(service.listMySignups(userId, pageNum, pageSize, status));
    }

    @PostMapping("/signups/{signupId}/cancel")
    public Result<SlotSignupView> cancelSignup(
            @org.springframework.web.bind.annotation.RequestAttribute("userId") Long userId,
            @PathVariable Long signupId,
            @RequestBody(required = false) VersionRequest request) {
        return Result.ok("已取消报名", service.cancelSignup(userId, signupId, request == null ? null : request.version()));
    }
}
