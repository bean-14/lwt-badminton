package edu.scau.mis.lwt.controller;

import edu.scau.mis.lwt.common.annotation.RequireRole;
import edu.scau.mis.lwt.common.annotation.RequirePermission;
import edu.scau.mis.lwt.common.base.BaseController;
import edu.scau.mis.lwt.common.result.Result;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.pojo.vo.BookingVO;
import edu.scau.mis.lwt.pojo.vo.CourseCommentVO;
import edu.scau.mis.lwt.pojo.vo.ScheduleVO;
import edu.scau.mis.lwt.service.BookingService;
import edu.scau.mis.lwt.service.CoachScheduleService;
import edu.scau.mis.lwt.service.CourseCommentService;
import edu.scau.mis.lwt.service.SysUserService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 学生控制器
 * 处理学生相关的所有操作：查看教练、预约课程、查看预约记录等
 * 所有接口都需要JWT认证，且只能操作学生自己的数据
 */
@RestController
@RequestMapping("/student")
@RequireRole("student")
@Validated
public class StudentController extends BaseController {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private CoachScheduleService coachScheduleService;

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private CourseCommentService courseCommentService;

    /**
     * 查看可用课程安排
     * @param date 可选，指定日期（格式：yyyy-MM-dd）
     * @param coachId 可选，指定教练ID
     * @return 可用的课程安排列表（包含教练、场地、时间等信息）
     */
    @GetMapping("/schedules")
    @RequirePermission("student:schedule:view")
    public Result<PageHelper<ScheduleVO>> getAvailableSchedules(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long coachId,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "pageNum 必须大于等于 1") Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "pageSize 必须大于等于 1")
            @Max(value = 100, message = "pageSize 不能超过 100") Integer pageSize) {
        return Result.ok(coachScheduleService.getAvailableSchedules(date, coachId, pageNum, pageSize));
    }

    /**
     * 预约课程（高并发写入 — Phase 1）
     * <p>
     * 业务流程：
     *   1. BookingServiceImpl 中写入 DB（事务）
     *   2. 事务提交后，尝试 WebSocket 推送给教练（在线则推送）
     *   3. 同时发送 RabbitMQ 消息（保证微信通知最终送达）
     *   4. 本接口立即返回，不等待微信通知完成
     * <p>
     * 响应示例：
     *   {"code":200, "msg":"预约请求已提交", "data":1001}
     *   前端拿到 bookingId 后可以跳转到预约详情页
     *
     * @param studentId 学生ID（从JWT解析，由拦截器设置）
     * @param scheduleId 课程安排ID
     * @return 快速返回，包含 bookingId
     */
    @PostMapping("/book/{scheduleId}")
    @RequirePermission("student:booking:create")
    public Result<Long> book(@RequestAttribute("userId") Long studentId, @PathVariable Long scheduleId) {
        Long bookingId = bookingService.book(studentId, scheduleId);
        return Result.ok("预约请求已提交", bookingId);
    }

    /**
     * 查看我的预约记录
     * @param studentId 学生ID（从JWT解析）
     * @param date 可选，按日期筛选
     * @return 预约记录列表（包含教练、场地、状态等信息）
     */
    @GetMapping("/bookings")
    @RequirePermission("student:booking:view")
    public Result<PageHelper<BookingVO>> getMyBookings(
            @RequestAttribute("userId") Long studentId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "pageNum 必须大于等于 1") Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "pageSize 必须大于等于 1")
            @Max(value = 100, message = "pageSize 不能超过 100") Integer pageSize) {
        return Result.ok(bookingService.getStudentBookings(studentId, date, pageNum, pageSize));
    }

    /**
     * 查看历史预约（已完成的课程）
     * @param studentId 学生ID（从JWT解析）
     * @return 历史预约记录列表
     */
    @GetMapping("/history")
    @RequirePermission("student:booking:view")
    public Result<PageHelper<BookingVO>> getHistory(
            @RequestAttribute("userId") Long studentId,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "pageNum 必须大于等于 1") Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "pageSize 必须大于等于 1")
            @Max(value = 100, message = "pageSize 不能超过 100") Integer pageSize) {
        return Result.ok(bookingService.getHistory(studentId, pageNum, pageSize));
    }

    /**
     * 学生端“课堂评语”：只返回当前学生自己收到的课后评语（教练/场地/课程日期时间/评分/标签/正文）。
     * 按上课日期倒序；无评语时返回空分页。
     */
    @GetMapping("/comments")
    @RequirePermission("student:comment:view")
    public Result<PageHelper<CourseCommentVO>> getMyComments(
            @RequestAttribute("userId") Long studentId,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "pageNum 必须大于等于 1") Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "pageSize 必须大于等于 1")
            @Max(value = 100, message = "pageSize 不能超过 100") Integer pageSize) {
        return Result.ok(courseCommentService.getStudentComments(studentId, pageNum, pageSize));
    }

    /**
     * 取消预约
     * @param studentId 学生ID（从JWT解析）
     * @param bookingId 预约ID
     * @return 成功响应
     * 注意：已确认的预约无法取消
     */
    @PostMapping("/cancel/{bookingId}")
    @RequirePermission("student:booking:cancel")
    public Result<Void> cancel(@RequestAttribute("userId") Long studentId, @PathVariable Long bookingId) {
        bookingService.cancel(studentId, bookingId);
        return Result.ok();
    }

    /**
     * 申请请假
     * @param studentId 学生ID（从JWT解析）
     * @param bookingId 预约ID
     * @param reason 请假原因
     * @return 成功响应
     */
    @PostMapping("/leave/{bookingId}")
    @RequirePermission("student:booking:leave")
    public Result<Void> leave(@RequestAttribute("userId") Long studentId,
                              @PathVariable Long bookingId,
                              @RequestParam String reason) {
        String trimmedReason = reason == null ? null : reason.trim();
        if (trimmedReason == null || trimmedReason.isEmpty()) {
            throw new edu.scau.mis.lwt.common.exception.BusinessException(400, "请假原因不能为空");
        }
        if (trimmedReason.length() > 500) {
            throw new edu.scau.mis.lwt.common.exception.BusinessException(400, "请假原因不能超过 500 个字符");
        }
        bookingService.leave(studentId, bookingId, trimmedReason);
        return Result.ok();
    }

    /**
     * 查看所有教练列表
     * @return 教练用户信息列表
     */
    @GetMapping("/coaches")
    @RequirePermission("student:coach:view")
    public Result<List<SysUser>> getCoaches() {
        return Result.ok(sysUserService.getCoaches());
    }

    /**
     * 查看我的信息（包含剩余课时）
     * @param userId 用户ID（从JWT解析）
     * @return 用户详细信息
     */
    @GetMapping("/info")
    @RequirePermission("profile:view")
    public Result<SysUser> getMyInfo(@RequestAttribute("userId") Long userId) {
        return Result.ok(sysUserService.getUserInfo(userId));
    }
}
