package edu.scau.mis.lwt.slotclass;

import edu.scau.mis.lwt.common.annotation.RequireRole;
import edu.scau.mis.lwt.common.result.Result;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.slotclass.SlotClassModels.AssignCoachRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.DismissClassRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.GroupAssignRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.GroupCreateRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.GroupUpdateRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.GroupView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.SlotClassView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.SlotSignupView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.StudentWithGroupView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.TemplateCreateRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.TemplateUpdateRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.TemplateView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.TimeSlotView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.VersionRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

/**
 * 时段班课管理端（管理员）。统一挂在 /admin/slotclass 下，沿用老项目的 Result 包装与 JWT 角色拦截。
 */
@RestController
@RequestMapping("/admin/slotclass")
@RequireRole("admin")
@Validated
public class SlotClassAdminController {

    private final SlotClassService service;

    public SlotClassAdminController(SlotClassService service) {
        this.service = service;
    }

    // ---------- 学员分组 ----------

    @GetMapping("/groups")
    public Result<PageHelper<GroupView>> listGroups(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize) {
        return Result.ok(service.listGroups(pageNum, pageSize));
    }

    @PostMapping("/groups")
    public Result<GroupView> createGroup(@Valid @RequestBody GroupCreateRequest request) {
        return Result.ok("分组已创建", service.createGroup(request));
    }

    @PutMapping("/groups/{groupId}")
    public Result<GroupView> updateGroup(@PathVariable Long groupId,
                                        @Valid @RequestBody GroupUpdateRequest request) {
        return Result.ok("分组已更新", service.updateGroup(groupId, request));
    }

    @DeleteMapping("/groups/{groupId}")
    public Result<Void> deleteGroup(@PathVariable Long groupId) {
        service.deleteGroup(groupId);
        return Result.ok("分组已删除", null);
    }

    @GetMapping("/students")
    public Result<PageHelper<StudentWithGroupView>> listStudents(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long groupId,
            @RequestParam(required = false) Boolean ungrouped) {
        return Result.ok(service.listStudents(pageNum, pageSize, keyword, groupId, ungrouped));
    }

    @PutMapping("/students/{studentId}/group")
    public Result<Void> assignStudentGroup(@PathVariable Long studentId,
                                           @RequestBody(required = false) GroupAssignRequest request) {
        service.assignStudentGroup(studentId, request == null ? null : request.groupId());
        return Result.ok("学员分组已更新", null);
    }

    // ---------- 时段模板 ----------

    @GetMapping("/templates")
    public Result<PageHelper<TemplateView>> listTemplates(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize,
            @RequestParam(required = false) String status) {
        return Result.ok(service.listTemplates(pageNum, pageSize, status));
    }

    @PostMapping("/templates")
    public Result<TemplateView> createTemplate(@Valid @RequestBody TemplateCreateRequest request) {
        return Result.ok("模板已创建", service.createTemplate(request));
    }

    @PutMapping("/templates/{templateId}")
    public Result<TemplateView> updateTemplate(@PathVariable Long templateId,
                                               @Valid @RequestBody TemplateUpdateRequest request) {
        return Result.ok("模板已更新", service.updateTemplate(templateId, request));
    }

    @PostMapping("/templates/{templateId}/disable")
    public Result<TemplateView> disableTemplate(@PathVariable Long templateId,
                                                @Valid @RequestBody VersionRequest request) {
        return Result.ok("模板已停用", service.disableTemplate(templateId, request.version()));
    }

    @PostMapping("/templates/{templateId}/cancel-instances")
    public Result<Map<String, Object>> cancelTemplateInstances(@PathVariable Long templateId,
                                                               @Valid @RequestBody VersionRequest request) {
        int cancelled = service.cancelTemplateInstances(templateId, request.version());
        return Result.ok("已取消未结算时段", Map.of("cancelled", cancelled));
    }

    /** 手工触发展开（定时任务也会自动执行），便于创建/修改每周模板后立即看到新实例。 */
    @PostMapping("/templates/expand")
    public Result<Map<String, Object>> expandWeekly() {
        int created = service.expandWeekly();
        return Result.ok("已展开时段", Map.of("created", created));
    }

    // ---------- 时段实例 ----------

    @GetMapping("/time-slots")
    public Result<PageHelper<TimeSlotView>> listTimeSlots(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize,
            @RequestParam(required = false) Long templateId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo) {
        return Result.ok(service.listTimeSlots(pageNum, pageSize, templateId, status, dateFrom, dateTo));
    }

    @PostMapping("/time-slots/{timeSlotId}/cancel")
    public Result<TimeSlotView> cancelTimeSlot(@PathVariable Long timeSlotId,
                                               @Valid @RequestBody VersionRequest request) {
        return Result.ok("时段已取消", service.cancelTimeSlot(timeSlotId, request.version()));
    }

    // ---------- 成班与分配 ----------

    @GetMapping("/classes")
    public Result<PageHelper<SlotClassView>> listClasses(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long timeSlotId) {
        return Result.ok(service.listClasses(pageNum, pageSize, status, timeSlotId));
    }

    @PostMapping("/classes/{classId}/assign")
    public Result<SlotClassView> assignCoach(@PathVariable Long classId,
                                             @Valid @RequestBody AssignCoachRequest request) {
        return Result.ok("已分配教练并成课", service.assignCoach(classId, request));
    }

    @PostMapping("/classes/{classId}/dismiss")
    public Result<SlotClassView> dismissClass(@PathVariable Long classId,
                                              @Valid @RequestBody DismissClassRequest request) {
        return Result.ok("班级已解散", service.dismissClass(classId, request));
    }

    @GetMapping("/signups")
    public Result<PageHelper<SlotSignupView>> listSignups(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long classId,
            @RequestParam(required = false) Long timeSlotId) {
        return Result.ok(service.listAdminSignups(pageNum, pageSize, status, classId, timeSlotId));
    }

    @PostMapping("/signups/{signupId}/retry")
    public Result<SlotSignupView> retrySignup(@PathVariable Long signupId,
                                              @Valid @RequestBody VersionRequest request) {
        return Result.ok("补录成功", service.retrySignup(signupId, request.version()));
    }

    @DeleteMapping("/signups/{signupId}")
    public Result<Void> withdrawSignup(@PathVariable Long signupId) {
        service.withdrawSignup(signupId);
        return Result.ok("已退报", null);
    }
}
