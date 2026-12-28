package edu.scau.mis.lwt.slotclass;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 时段班课（M12）的请求 / 视图模型。
 *
 * <p>本模块从 Downloads 的 V1 重构版移植到老项目：保留“学员组 → 时段模板 → 时段实例 →
 * 意向报名 → 截止结算成班 → 管理员分配教练”的业务链路，但继续沿用老项目的
 * 用户名/密码登录、Result 包装、PageHelper 分页与 coach_schedule / booking 数据模型。</p>
 */
public final class SlotClassModels {

    private SlotClassModels() {
    }

    public enum StudentGroupStatus {ACTIVE, DISABLED}

    public enum Recurrence {ONCE, WEEKLY}

    public enum TimeSlotStatus {OPEN, CLOSED, SETTLED, CANCELLED}

    public enum SlotSignupStatus {REGISTERED, CANCELLED, VOIDED, CONVERTED, EXCLUDED}

    public enum SlotClassStatus {FORMED, ASSIGNED, BLOCKED, DISMISSED}

    // ---------- 学员分组 ----------

    public record GroupCreateRequest(
            @NotBlank(message = "分组名称不能为空") @Size(max = 40, message = "分组名称不能超过 40 个字") String name,
            @Size(max = 200, message = "分组说明不能超过 200 个字") String description,
            @NotNull(message = "分组状态不能为空") StudentGroupStatus status) {
    }

    public record GroupUpdateRequest(
            @NotBlank(message = "分组名称不能为空") @Size(max = 40, message = "分组名称不能超过 40 个字") String name,
            @Size(max = 200, message = "分组说明不能超过 200 个字") String description,
            @NotNull(message = "分组状态不能为空") StudentGroupStatus status,
            @NotNull(message = "version 不能为空") @Min(value = 0, message = "version 不合法") Long version) {
    }

    public record GroupView(
            Long id,
            String name,
            String description,
            String status,
            Long version,
            LocalDateTime createTime,
            LocalDateTime updateTime) {
    }

    /** 学员分组管理页使用：学员 + 当前分组。 */
    public record StudentWithGroupView(
            Long id,
            String username,
            String nickname,
            String phone,
            String userType,
            Integer remainingHours,
            Integer status,
            Long groupId,
            String groupName) {
    }

    public record GroupAssignRequest(Long groupId) {
    }

    public record StudentSlotProfile(Long groupId, String groupName, Boolean grouped) {
    }

    // ---------- 时段模板 ----------

    public record TemplateDayInput(
            @Min(value = 1, message = "dayOfWeek 取值范围 1-7") @Max(value = 7, message = "dayOfWeek 取值范围 1-7") Integer dayOfWeek,
            LocalDate occurrenceDate,
            @NotNull(message = "开始时间不能为空") LocalTime startTime,
            @NotNull(message = "结束时间不能为空") LocalTime endTime) {
    }

    public record TemplateDayView(
            Integer dayOfWeek,
            LocalDate occurrenceDate,
            LocalTime startTime,
            LocalTime endTime) {
    }

    public record TemplateCreateRequest(
            @NotBlank(message = "模板标题不能为空") @Size(max = 80, message = "模板标题不能超过 80 个字") String title,
            @NotNull(message = "场地不能为空") Long venueId,
            @NotNull(message = "重复类型不能为空") Recurrence recurrence,
            LocalDate activeFrom,
            LocalDate activeUntil,
            @NotNull(message = "报名截止提前小时数不能为空")
            @Min(value = 1, message = "报名截止提前小时数至少为 1")
            @Max(value = 720, message = "报名截止提前小时数不能超过 720") Integer signupCutoffHours,
            @NotNull(message = "最低开班人数不能为空")
            @Min(value = 1, message = "最低开班人数至少为 1")
            @Max(value = 200, message = "最低开班人数不能超过 200") Integer minGroupSize,
            @NotEmpty(message = "至少需要一个时间档") @Valid List<TemplateDayInput> days) {
    }

    public record TemplateUpdateRequest(
            @NotBlank(message = "模板标题不能为空") @Size(max = 80, message = "模板标题不能超过 80 个字") String title,
            @NotNull(message = "场地不能为空") Long venueId,
            @NotNull(message = "重复类型不能为空") Recurrence recurrence,
            LocalDate activeFrom,
            LocalDate activeUntil,
            @NotNull(message = "报名截止提前小时数不能为空")
            @Min(value = 1, message = "报名截止提前小时数至少为 1")
            @Max(value = 720, message = "报名截止提前小时数不能超过 720") Integer signupCutoffHours,
            @NotNull(message = "最低开班人数不能为空")
            @Min(value = 1, message = "最低开班人数至少为 1")
            @Max(value = 200, message = "最低开班人数不能超过 200") Integer minGroupSize,
            @NotNull(message = "模板状态不能为空") StudentGroupStatus status,
            @NotNull(message = "version 不能为空") @Min(value = 0, message = "version 不合法") Long version,
            @NotEmpty(message = "至少需要一个时间档") @Valid List<TemplateDayInput> days) {
    }

    public record TemplateView(
            Long id,
            String title,
            Long venueId,
            String venueName,
            String recurrence,
            LocalDate activeFrom,
            LocalDate activeUntil,
            Integer signupCutoffHours,
            Integer minGroupSize,
            String status,
            List<TemplateDayView> days,
            Long version,
            LocalDateTime createTime,
            LocalDateTime updateTime) {
    }

    public record VersionRequest(
            @NotNull(message = "version 不能为空") @Min(value = 0, message = "version 不合法") Long version) {
    }

    // ---------- 时段实例 / 报名 ----------

    public record TimeSlotView(
            Long id,
            Long templateId,
            String title,
            Long venueId,
            String venueName,
            LocalDate scheduleDate,
            LocalTime startTime,
            LocalTime endTime,
            LocalDateTime signupDeadline,
            Integer minGroupSize,
            String status,
            Long signupCount,
            Long groupSignupCount,
            Long version,
            LocalDateTime createTime) {
    }

    public record SlotSignupView(
            Long id,
            Long timeSlotId,
            String timeSlotTitle,
            Long venueId,
            String venueName,
            LocalDate scheduleDate,
            LocalTime startTime,
            LocalTime endTime,
            Long studentId,
            String studentName,
            Long groupId,
            String groupName,
            Long classId,
            String classStatus,
            Long coachScheduleId,
            Long coachId,
            String coachName,
            String excludedReason,
            String status,
            Long version,
            LocalDateTime createTime) {
    }

    // ---------- 成班 / 分配 ----------

    public record SlotClassMemberView(
            Long signupId,
            Long studentId,
            String studentName,
            Long groupId,
            String groupName,
            Integer remainingHours,
            String excludedReason,
            String status,
            Long version) {
    }

    public record SlotClassView(
            Long id,
            Long timeSlotId,
            String timeSlotTitle,
            Long groupId,
            String groupName,
            Long venueId,
            String venueName,
            LocalDate scheduleDate,
            LocalTime startTime,
            LocalTime endTime,
            Long coachId,
            String coachName,
            Long coachScheduleId,
            Integer memberCount,
            String status,
            Long version,
            LocalDateTime createTime,
            LocalDateTime updateTime,
            List<SlotClassMemberView> members) {
    }

    public record AssignCoachRequest(
            @NotNull(message = "请选择教练") Long coachId,
            @NotNull(message = "version 不能为空") @Min(value = 0, message = "version 不合法") Long version) {
    }

    public record DismissClassRequest(
            @Size(max = 500, message = "解散原因不能超过 500 个字") String reason,
            @NotNull(message = "version 不能为空") @Min(value = 0, message = "version 不合法") Long version) {
    }
}
