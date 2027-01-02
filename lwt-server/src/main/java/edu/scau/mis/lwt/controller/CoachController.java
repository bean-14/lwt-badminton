package edu.scau.mis.lwt.controller;

import edu.scau.mis.lwt.common.annotation.RequireRole;
import edu.scau.mis.lwt.common.annotation.RequirePermission;
import edu.scau.mis.lwt.common.base.BaseController;
import edu.scau.mis.lwt.common.result.Result;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.pojo.dto.ScheduleBatchDTO;
import edu.scau.mis.lwt.pojo.dto.ScheduleDTO;
import edu.scau.mis.lwt.pojo.dto.CourseCommentDTO;
import edu.scau.mis.lwt.pojo.entity.Venue;
import edu.scau.mis.lwt.pojo.vo.BookingVO;
import edu.scau.mis.lwt.pojo.vo.CoachCommentSummaryVO;
import edu.scau.mis.lwt.pojo.vo.CoachCommentTaskVO;
import edu.scau.mis.lwt.pojo.vo.CoachScheduleStudentsVO;
import edu.scau.mis.lwt.pojo.vo.CourseCommentVO;
import edu.scau.mis.lwt.pojo.vo.ScheduleBatchResultVO;
import edu.scau.mis.lwt.pojo.vo.ScheduleVO;
import edu.scau.mis.lwt.service.BookingService;
import edu.scau.mis.lwt.service.CoachEnrollmentService;
import edu.scau.mis.lwt.service.CoachScheduleService;
import edu.scau.mis.lwt.service.CourseCommentService;
import edu.scau.mis.lwt.service.VenueService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 教练控制器
 * 处理教练相关的所有操作：设置可用时间、查看预约、确认课程等
 * 所有接口都需要JWT认证，且只能操作教练自己的数据
 */
@RestController
@RequestMapping("/coach")
@RequireRole("coach")
@Validated
public class CoachController extends BaseController {

    @Autowired
    private CoachScheduleService coachScheduleService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private VenueService venueService;

    @Autowired
    private CoachEnrollmentService coachEnrollmentService;

    @Autowired
    private CourseCommentService courseCommentService;

    /**
     * 教练可读的场地列表（仅启用场地，不分页）
     * 原先前端教练端误调管理员专属的 /admin/venues 会 403，导致无法新增排课。
     */
    @GetMapping("/venues")
    @RequirePermission("coach:venue:view")
    public Result<List<Venue>> getVenues() {
        LambdaQueryWrapper<Venue> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Venue::getStatus, 1).orderByAsc(Venue::getId);
        return Result.ok(venueService.list(wrapper));
    }

    /**
     * 添加可用时间段（教练设置自己可预约的时间）
     * @param scheduleDTO 排课信息（日期、开始时间、结束时间、场地等）
     * @return 成功响应
     */
    @PostMapping("/schedule")
    @RequirePermission("coach:schedule:manage")
    public Result<Void> addSchedule(@RequestAttribute("userId") Long coachId,
                                    @Valid @RequestBody ScheduleDTO scheduleDTO) {
        scheduleDTO.setCoachId(coachId);
        coachScheduleService.addSchedule(scheduleDTO);
        return Result.ok();
    }

    /**
     * 重复添加时段（教练端排课管理“重复添加”）：
     * 设定好“场地 + 开始/结束时间”模板后，从起始日期起一键连续添加：
     * range=day（1 天）/ week（7 天）/ month（30 天）。
     * 逐日按单条排课相同规则校验（不能过去、同教练/同场地时间冲突、场地启用）；
     * 冲突/已过期日期跳过并在结果中返回原因，其余日期正常创建。
     *
     * @param coachId 教练ID（从JWT解析）
     * @param dto     场地、模板起止时间、起始日期、range
     * @return 新增/跳过明细
     */
    @PostMapping("/schedule/batch")
    @RequirePermission("coach:schedule:manage")
    public Result<ScheduleBatchResultVO> addSchedulesBatch(
            @RequestAttribute("userId") Long coachId,
            @Valid @RequestBody ScheduleBatchDTO dto) {
        return Result.ok(coachScheduleService.addSchedulesBatch(dto, coachId));
    }

    /**
     * 查看我的排课安排
     * @param coachId 教练ID（从JWT解析）
     * @param date 可选，按日期筛选
     * @return 排课安排列表
     */
    @GetMapping("/schedules")
    @RequirePermission("coach:schedule:view")
    public Result<PageHelper<ScheduleVO>> getMySchedules(
            @RequestAttribute("userId") Long coachId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "pageNum 必须大于等于 1") Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "pageSize 必须大于等于 1")
            @Max(value = 100, message = "pageSize 不能超过 100") Integer pageSize) {
        return Result.ok(coachScheduleService.getCoachSchedules(coachId, date, pageNum, pageSize));
    }

    /**
     * 查看某节排课的报名学生（教练端“查看课程”组件 / 详情页）：
     * 返回课程摘要 + 报名学生完整名单（按报名先后排序；含待确认/已确认/请假待审批/已完成）。
     * 仅排课所属教练可查看；其他教练 403，排课不存在 404。
     *
     * @param coachId    教练ID（从JWT解析）
     * @param scheduleId 排课ID
     * @return 报名学生聚合结果
     */
    @GetMapping("/schedules/{scheduleId}/students")
    @RequirePermission("coach:schedule:view")
    public Result<CoachScheduleStudentsVO> getScheduleStudents(
            @RequestAttribute("userId") Long coachId,
            @PathVariable Long scheduleId) {
        return Result.ok(coachEnrollmentService.getScheduleStudents(scheduleId, coachId));
    }

    /**
     * 删除排课时间段
     * @param scheduleId 排课ID
     * @return 成功响应
     */
    @DeleteMapping("/schedule/{scheduleId}")
    @RequirePermission("coach:schedule:manage")
    public Result<Void> deleteSchedule(@RequestAttribute("userId") Long coachId,
                                       @PathVariable Long scheduleId) {
        coachScheduleService.deleteSchedule(scheduleId, coachId);
        return Result.ok();
    }

    /**
     * 启用/禁用排课
     * @param coachId 教练ID（从JWT解析）
     * @param scheduleId 排课ID
     * @param enable true=启用，false=禁用
     * @return 成功响应
     */
    @PutMapping("/schedule/{scheduleId}/toggle")
    @RequirePermission("coach:schedule:manage")
    public Result<Void> toggleSchedule(
            @RequestAttribute("userId") Long coachId,
            @PathVariable Long scheduleId,
            @RequestParam boolean enable) {
        coachScheduleService.toggleSchedule(scheduleId, coachId, enable);
        return Result.ok();
    }

    /**
     * 查看我的课程预约
     * @param coachId 教练ID（从JWT解析）
     * @param date 可选，按日期筛选
     * @return 预约记录列表
     */
    @GetMapping("/bookings")
    @RequirePermission("coach:booking:view")
    public Result<PageHelper<BookingVO>> getBookings(
            @RequestAttribute("userId") Long coachId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "pageNum 必须大于等于 1") Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "pageSize 必须大于等于 1")
            @Max(value = 100, message = "pageSize 不能超过 100") Integer pageSize) {
        return Result.ok(bookingService.getCoachBookings(coachId, date, pageNum, pageSize));
    }

    // ==================== 课后评语（2027-01-02） ====================

    /**
     * 教练端“课堂评语”任务列表：以已完成预约（一节课·一位学生）为任务。
     * status=all（默认）/ pending（待写）/ done（已写）；keyword 搜索学生昵称/用户名；待写优先、按课程倒序。
     *
     * @param coachId 教练ID（从JWT解析）
     */
    @GetMapping("/comments/tasks")
    @RequirePermission("coach:comment:manage")
    public Result<PageHelper<CoachCommentTaskVO>> getCommentTasks(
            @RequestAttribute("userId") Long coachId,
            @RequestParam(required = false, defaultValue = "all") String status,
            @RequestParam(required = false) @Size(max = 50, message = "keyword 不能超过 50 个字") String keyword,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "pageNum 必须大于等于 1") Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "pageSize 必须大于等于 1")
            @Max(value = 100, message = "pageSize 不能超过 100") Integer pageSize) {
        return Result.ok(courseCommentService.getCoachTasks(coachId, status, keyword, pageNum, pageSize));
    }

    /** 教练端“课堂评语”头部统计：已完成课次 / 已写 / 待写 / 评分人数 / 平均评分 */
    @GetMapping("/comments/summary")
    @RequirePermission("coach:comment:manage")
    public Result<CoachCommentSummaryVO> getCommentSummary(@RequestAttribute("userId") Long coachId) {
        return Result.ok(courseCommentService.getCoachSummary(coachId));
    }

    /**
     * 撰写/修改课后评语（按 bookingId upsert）：仅当前教练名下、status=completed 的预约可写。
     * 评语 1~500 字；rating 1~5 可空；tags 最多 5 个、每个 ≤12 字。保存后可反复修改。
     */
    @PutMapping("/comments")
    @RequirePermission("coach:comment:manage")
    public Result<CourseCommentVO> saveComment(@RequestAttribute("userId") Long coachId,
                                               @Valid @RequestBody CourseCommentDTO dto) {
        return Result.ok(courseCommentService.saveComment(coachId, dto));
    }

    /** 撤回评语（仅本人名下预约；幂等，评语不存在也返回成功） */
    @DeleteMapping("/comments/{bookingId}")
    @RequirePermission("coach:comment:manage")
    public Result<Void> deleteComment(@RequestAttribute("userId") Long coachId,
                                      @PathVariable Long bookingId) {
        courseCommentService.deleteComment(coachId, bookingId);
        return Result.ok();
    }

    /**
     * 确认预约（扣减学生课时）
     * @param coachId 教练ID（从JWT解析）
     * @param bookingId 预约ID
     * @return 成功响应
     */
    @PostMapping("/confirm/{bookingId}")
    @RequirePermission("coach:booking:confirm")
    public Result<Void> confirm(@RequestAttribute("userId") Long coachId, @PathVariable Long bookingId) {
        bookingService.confirm(coachId, bookingId);
        return Result.ok();
    }

    /**
     * 拒绝预约
     * @param coachId 教练ID（从JWT解析）
     * @param bookingId 预约ID
     * @return 成功响应
     */
    @PostMapping("/reject/{bookingId}")
    @RequirePermission("coach:booking:reject")
    public Result<Void> reject(@RequestAttribute("userId") Long coachId, @PathVariable Long bookingId) {
        bookingService.reject(coachId, bookingId);
        return Result.ok();
    }

    /**
     * 处理学生请假申请
     * @param coachId 教练ID（从JWT解析）
     * @param bookingId 预约ID
     * @param action approve=同意并退还课时, reject=拒绝
     * @return 成功响应
     */
    @PostMapping("/handle-leave/{bookingId}")
    @RequirePermission("coach:leave:handle")
    public Result<Void> handleLeave(@RequestAttribute("userId") Long coachId,
                                    @PathVariable Long bookingId,
                                    @RequestParam String action) {
        bookingService.handleLeave(coachId, bookingId, action);
        return Result.ok();
    }
}
