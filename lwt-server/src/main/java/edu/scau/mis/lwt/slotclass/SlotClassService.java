package edu.scau.mis.lwt.slotclass;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.mapper.BookingMapper;
import edu.scau.mis.lwt.mapper.CoachScheduleMapper;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.mapper.VenueMapper;
import edu.scau.mis.lwt.pojo.entity.Booking;
import edu.scau.mis.lwt.pojo.entity.CoachSchedule;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.pojo.entity.Venue;
import edu.scau.mis.lwt.slotclass.SlotClassModels.AssignCoachRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.DismissClassRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.GroupCreateRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.GroupUpdateRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.GroupView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.Recurrence;
import edu.scau.mis.lwt.slotclass.SlotClassModels.SlotClassMemberView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.SlotClassView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.SlotSignupView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.StudentGroupStatus;
import edu.scau.mis.lwt.slotclass.SlotClassModels.StudentSlotProfile;
import edu.scau.mis.lwt.slotclass.SlotClassModels.StudentWithGroupView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.TemplateCreateRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.TemplateDayInput;
import edu.scau.mis.lwt.slotclass.SlotClassModels.TemplateDayView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.TemplateUpdateRequest;
import edu.scau.mis.lwt.slotclass.SlotClassModels.TemplateView;
import edu.scau.mis.lwt.slotclass.SlotClassModels.TimeSlotView;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 时段班课（学员分组 / 时段模板 / 报名 / 结算成班 / 分配教练）全部业务逻辑。
 *
 * <p>从 Downloads 重构版 M12 移植到老项目时做的适配：</p>
 * <ul>
 *   <li>时间一律使用本地时间（Asia/Shanghai），与老项目 coach_schedule / booking 的 DATE + TIME 字段对齐；</li>
 *   <li>“分配成课”落到老项目：新建 coach_schedule + 批量写 booking(confirmed) + sys_user.remaining_hours 扣 1；</li>
 *   <li>老项目没有 PRIVATE / GROUP 课程容量概念，因此所有已分配班课都可补录，也不再写课程修订表；</li>
 *   <li>通知继续走“落库 + WebSocket”；不引入新项目的 Outbox / 幂等记录表。</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class SlotClassService {

    private static final int EXPANSION_DAYS = 14;
    private static final DateTimeFormatter CLASS_TIME_FORMAT = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private final StudentGroupMapper groupMapper;
    private final TimeSlotTemplateMapper templateMapper;
    private final TimeSlotTemplateDayMapper templateDayMapper;
    private final TimeSlotMapper timeSlotMapper;
    private final SlotClassMapper slotClassMapper;
    private final SlotSignupMapper signupMapper;
    private final SysUserMapper sysUserMapper;
    private final VenueMapper venueMapper;
    private final CoachScheduleMapper coachScheduleMapper;
    private final BookingMapper bookingMapper;
    private final SlotClassNotifier notifier;

    // =====================================================================
    // 学员分组
    // =====================================================================

    @Transactional(readOnly = true)
    public PageHelper<GroupView> listGroups(Integer pageNum, Integer pageSize) {
        int pn = page(pageNum, 1);
        int ps = size(pageSize, 20);
        Page<StudentGroup> page = groupMapper.selectPage(new Page<>(pn, ps),
                new LambdaQueryWrapper<StudentGroup>().orderByAsc(StudentGroup::getId));
        List<GroupView> list = page.getRecords().stream().map(this::groupView).collect(Collectors.toList());
        return new PageHelper<>(pn, ps, page.getTotal(), list);
    }

    @Transactional
    public GroupView createGroup(GroupCreateRequest request) {
        String name = requiredText(request.name(), "分组名称不能为空");
        String description = optionalText(request.description());
        Long sameName = groupMapper.selectCount(new LambdaQueryWrapper<StudentGroup>().eq(StudentGroup::getName, name));
        if (sameName != null && sameName > 0) {
            throw new BusinessException(400, "分组名称已存在");
        }
        LocalDateTime now = LocalDateTime.now();
        StudentGroup group = new StudentGroup();
        group.setName(name);
        group.setDescription(description);
        group.setStatus(request.status().name());
        group.setVersion(0L);
        group.setCreateTime(now);
        group.setUpdateTime(now);
        try {
            groupMapper.insert(group);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(400, "分组名称已存在");
        }
        return groupView(groupMapper.selectById(group.getId()));
    }

    @Transactional
    public GroupView updateGroup(Long groupId, GroupUpdateRequest request) {
        StudentGroup existing = groupMapper.lockById(groupId);
        if (existing == null) {
            throw new BusinessException(404, "分组不存在");
        }
        if (!Objects.equals(existing.getVersion(), request.version())) {
            throw new BusinessException(409, "分组信息已被修改，请刷新后重试");
        }
        String name = requiredText(request.name(), "分组名称不能为空");
        String description = optionalText(request.description());
        Long sameName = groupMapper.selectCount(new LambdaQueryWrapper<StudentGroup>()
                .eq(StudentGroup::getName, name).ne(StudentGroup::getId, groupId));
        if (sameName != null && sameName > 0) {
            throw new BusinessException(400, "分组名称已存在");
        }
        LocalDateTime now = LocalDateTime.now();
        int rows = groupMapper.update(null, new LambdaUpdateWrapper<StudentGroup>()
                .eq(StudentGroup::getId, groupId)
                .eq(StudentGroup::getVersion, request.version())
                .set(StudentGroup::getName, name)
                .set(StudentGroup::getDescription, description)
                .set(StudentGroup::getStatus, request.status().name())
                .set(StudentGroup::getVersion, request.version() + 1)
                .set(StudentGroup::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(409, "分组信息已被修改，请刷新后重试");
        }
        return groupView(groupMapper.selectById(groupId));
    }

    @Transactional
    public void deleteGroup(Long groupId) {
        StudentGroup existing = groupMapper.lockById(groupId);
        if (existing == null) {
            throw new BusinessException(404, "分组不存在");
        }
        Long students = sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getGroupId, groupId));
        if (students != null && students > 0) {
            throw new BusinessException(400, "该分组下仍有 " + students + " 名学员，请先调整学员分组");
        }
        Long signups = signupMapper.selectCount(new LambdaQueryWrapper<SlotSignup>().eq(SlotSignup::getGroupId, groupId));
        Long classes = slotClassMapper.selectCount(new LambdaQueryWrapper<SlotClass>().eq(SlotClass::getGroupId, groupId));
        if ((signups != null && signups > 0) || (classes != null && classes > 0)) {
            throw new BusinessException(400, "该分组已有报名或班课记录，不能删除，请改为停用");
        }
        groupMapper.deleteById(groupId);
    }

    @Transactional(readOnly = true)
    public PageHelper<StudentWithGroupView> listStudents(Integer pageNum, Integer pageSize, String keyword,
                                                          Long groupId, Boolean ungrouped) {
        int pn = page(pageNum, 1);
        int ps = size(pageSize, 20);
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<SysUser>().eq(SysUser::getUserType, "student");
        if (keyword != null && !keyword.trim().isEmpty()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(SysUser::getUsername, kw).or().like(SysUser::getNickname, kw)
                    .or().like(SysUser::getPhone, kw));
        }
        if (groupId != null) {
            wrapper.eq(SysUser::getGroupId, groupId);
        } else if (Boolean.TRUE.equals(ungrouped)) {
            wrapper.isNull(SysUser::getGroupId);
        }
        wrapper.orderByAsc(SysUser::getId);
        Page<SysUser> page = sysUserMapper.selectPage(new Page<>(pn, ps), wrapper);
        Map<Long, StudentGroup> groups = groupMapper.selectList(null).stream()
                .collect(Collectors.toMap(StudentGroup::getId, g -> g));
        List<StudentWithGroupView> list = page.getRecords().stream()
                .map(u -> studentWithGroup(u, groups)).collect(Collectors.toList());
        return new PageHelper<>(pn, ps, page.getTotal(), list);
    }

    @Transactional
    public void assignStudentGroup(Long studentId, Long groupId) {
        SysUser student = sysUserMapper.selectById(studentId);
        if (student == null || !"student".equals(student.getUserType())) {
            throw new BusinessException(404, "学员不存在");
        }
        if (groupId != null) {
            StudentGroup group = groupMapper.selectById(groupId);
            if (group == null) {
                throw new BusinessException(404, "目标分组不存在");
            }
            if (!"ACTIVE".equals(group.getStatus())) {
                throw new BusinessException(400, "目标分组已停用，无法分配");
            }
        }
        sysUserMapper.updateStudentGroup(studentId, groupId);
    }

    @Transactional(readOnly = true)
    public StudentSlotProfile studentProfile(Long studentId) {
        SysUser student = sysUserMapper.selectById(studentId);
        if (student == null) {
            throw new BusinessException(404, "用户不存在");
        }
        StudentGroup group = student.getGroupId() == null ? null : groupMapper.selectById(student.getGroupId());
        return new StudentSlotProfile(student.getGroupId(), group == null ? null : group.getName(),
                student.getGroupId() != null);
    }

    // =====================================================================
    // 时段模板
    // =====================================================================

    @Transactional(readOnly = true)
    public PageHelper<TemplateView> listTemplates(Integer pageNum, Integer pageSize, String status) {
        int pn = page(pageNum, 1);
        int ps = size(pageSize, 20);
        LambdaQueryWrapper<TimeSlotTemplate> wrapper = new LambdaQueryWrapper<>();
        if (status != null && !status.trim().isEmpty()) {
            wrapper.eq(TimeSlotTemplate::getStatus, status.trim());
        }
        wrapper.orderByDesc(TimeSlotTemplate::getId);
        Page<TimeSlotTemplate> page = templateMapper.selectPage(new Page<>(pn, ps), wrapper);
        List<TemplateView> list = page.getRecords().stream().map(this::templateView).collect(Collectors.toList());
        return new PageHelper<>(pn, ps, page.getTotal(), list);
    }

    @Transactional
    public TemplateView createTemplate(TemplateCreateRequest request) {
        TemplateCommand command = normalizeTemplate(request.title(), request.venueId(),
                request.recurrence() == null ? null : request.recurrence().name(), request.activeFrom(),
                request.activeUntil(), request.signupCutoffHours(), request.minGroupSize(), request.days());
        validateVenueActive(command.venueId());
        LocalDateTime now = LocalDateTime.now();
        TimeSlotTemplate template = new TimeSlotTemplate();
        template.setTitle(command.title());
        template.setVenueId(command.venueId());
        template.setRecurrence(command.recurrence());
        template.setActiveFrom(command.activeFrom());
        template.setActiveUntil(command.activeUntil());
        template.setSignupCutoffHours(command.signupCutoffHours());
        template.setMinGroupSize(command.minGroupSize());
        template.setStatus("ACTIVE");
        template.setVersion(0L);
        template.setCreateTime(now);
        template.setUpdateTime(now);
        templateMapper.insert(template);
        insertTemplateDays(template.getId(), command.days(), now);
        if (Recurrence.ONCE.name().equals(command.recurrence())) {
            createOnceSlots(template, command.days(), now);
        } else {
            expandWeeklyInternal(now);
        }
        return templateView(templateMapper.selectById(template.getId()));
    }

    @Transactional
    public TemplateView updateTemplate(Long templateId, TemplateUpdateRequest request) {
        TimeSlotTemplate existing = templateMapper.lockById(templateId);
        if (existing == null) {
            throw new BusinessException(404, "时段模板不存在");
        }
        if (!Objects.equals(existing.getVersion(), request.version())) {
            throw new BusinessException(409, "模板已被修改，请刷新后重试");
        }
        TemplateCommand command = normalizeTemplate(request.title(), request.venueId(),
                request.recurrence() == null ? null : request.recurrence().name(), request.activeFrom(),
                request.activeUntil(), request.signupCutoffHours(), request.minGroupSize(), request.days());
        if (!existing.getRecurrence().equals(command.recurrence())) {
            throw new BusinessException(400, "重复类型（每周/单次）创建后不能修改，请停用后新建模板");
        }
        validateVenueActive(command.venueId());
        LocalDateTime now = LocalDateTime.now();
        boolean once = Recurrence.ONCE.name().equals(command.recurrence());
        if (once) {
            List<TimeSlot> oldSlots = timeSlotMapper.selectList(
                    new LambdaQueryWrapper<TimeSlot>().eq(TimeSlot::getTemplateId, templateId));
            for (TimeSlot old : oldSlots) {
                Long signupCount = signupMapper.selectCount(
                        new LambdaQueryWrapper<SlotSignup>().eq(SlotSignup::getTimeSlotId, old.getId()));
                if (signupCount != null && signupCount > 0) {
                    throw new BusinessException(400, "该单次时段已有学员报名，不能修改模板；可取消时段或停用后新建");
                }
            }
            if (!oldSlots.isEmpty()) {
                timeSlotMapper.delete(new LambdaQueryWrapper<TimeSlot>().eq(TimeSlot::getTemplateId, templateId));
            }
        }
        int rows = templateMapper.update(null, new LambdaUpdateWrapper<TimeSlotTemplate>()
                .eq(TimeSlotTemplate::getId, templateId)
                .eq(TimeSlotTemplate::getVersion, request.version())
                .set(TimeSlotTemplate::getTitle, command.title())
                .set(TimeSlotTemplate::getVenueId, command.venueId())
                .set(TimeSlotTemplate::getActiveFrom, command.activeFrom())
                .set(TimeSlotTemplate::getActiveUntil, command.activeUntil())
                .set(TimeSlotTemplate::getSignupCutoffHours, command.signupCutoffHours())
                .set(TimeSlotTemplate::getMinGroupSize, command.minGroupSize())
                .set(TimeSlotTemplate::getStatus, request.status().name())
                .set(TimeSlotTemplate::getVersion, request.version() + 1)
                .set(TimeSlotTemplate::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(409, "模板已被修改，请刷新后重试");
        }
        templateDayMapper.delete(new LambdaQueryWrapper<TimeSlotTemplateDay>()
                .eq(TimeSlotTemplateDay::getTemplateId, templateId));
        insertTemplateDays(templateId, command.days(), now);
        TimeSlotTemplate updated = templateMapper.selectById(templateId);
        if (once) {
            createOnceSlots(updated, command.days(), now);
        } else {
            expandWeeklyInternal(now);
        }
        return templateView(templateMapper.selectById(templateId));
    }

    @Transactional
    public TemplateView disableTemplate(Long templateId, Long version) {
        TimeSlotTemplate existing = templateMapper.lockById(templateId);
        if (existing == null) {
            throw new BusinessException(404, "时段模板不存在");
        }
        if (!Objects.equals(existing.getVersion(), version)) {
            throw new BusinessException(409, "模板已被修改，请刷新后重试");
        }
        if ("DISABLED".equals(existing.getStatus())) {
            return templateView(existing);
        }
        int rows = templateMapper.update(null, new LambdaUpdateWrapper<TimeSlotTemplate>()
                .eq(TimeSlotTemplate::getId, templateId)
                .eq(TimeSlotTemplate::getVersion, version)
                .set(TimeSlotTemplate::getStatus, "DISABLED")
                .set(TimeSlotTemplate::getVersion, version + 1)
                .set(TimeSlotTemplate::getUpdateTime, LocalDateTime.now()));
        if (rows == 0) {
            throw new BusinessException(409, "模板已被修改，请刷新后重试");
        }
        return templateView(templateMapper.selectById(templateId));
    }

    @Transactional
    public int cancelTemplateInstances(Long templateId, Long version) {
        TimeSlotTemplate template = templateMapper.lockById(templateId);
        if (template == null) {
            throw new BusinessException(404, "时段模板不存在");
        }
        if (!Objects.equals(template.getVersion(), version)) {
            throw new BusinessException(409, "模板已被修改，请刷新后重试");
        }
        List<TimeSlot> slots = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                .eq(TimeSlot::getTemplateId, templateId).in(TimeSlot::getStatus, "OPEN", "CLOSED"));
        LocalDateTime now = LocalDateTime.now();
        int count = 0;
        for (TimeSlot slot : slots) {
            cancelSlotInternal(slot, now);
            count++;
        }
        return count;
    }

    // =====================================================================
    // 时段实例
    // =====================================================================

    @Transactional(readOnly = true)
    public PageHelper<TimeSlotView> listTimeSlots(Integer pageNum, Integer pageSize, Long templateId, String status,
                                                  LocalDate dateFrom, LocalDate dateTo) {
        int pn = page(pageNum, 1);
        int ps = size(pageSize, 20);
        LambdaQueryWrapper<TimeSlot> wrapper = new LambdaQueryWrapper<>();
        if (templateId != null) {
            wrapper.eq(TimeSlot::getTemplateId, templateId);
        }
        if (status != null && !status.trim().isEmpty()) {
            wrapper.eq(TimeSlot::getStatus, status.trim());
        }
        if (dateFrom != null) {
            wrapper.ge(TimeSlot::getScheduleDate, dateFrom);
        }
        if (dateTo != null) {
            wrapper.le(TimeSlot::getScheduleDate, dateTo);
        }
        wrapper.orderByAsc(TimeSlot::getScheduleDate).orderByAsc(TimeSlot::getStartTime).orderByAsc(TimeSlot::getId);
        Page<TimeSlot> page = timeSlotMapper.selectPage(new Page<>(pn, ps), wrapper);
        List<TimeSlotView> list = page.getRecords().stream()
                .map(s -> timeSlotView(s, null)).collect(Collectors.toList());
        return new PageHelper<>(pn, ps, page.getTotal(), list);
    }

    @Transactional
    public TimeSlotView cancelTimeSlot(Long timeSlotId, Long version) {
        TimeSlot slot = timeSlotMapper.lockById(timeSlotId);
        if (slot == null) {
            throw new BusinessException(404, "时段不存在");
        }
        if (!Objects.equals(slot.getVersion(), version)) {
            throw new BusinessException(409, "时段已被修改，请刷新后重试");
        }
        if (!"OPEN".equals(slot.getStatus()) && !"CLOSED".equals(slot.getStatus())) {
            throw new BusinessException(400, "该时段当前状态不可取消");
        }
        cancelSlotInternal(slot, LocalDateTime.now());
        return timeSlotView(timeSlotMapper.selectById(timeSlotId), null);
    }

    /**
     * 滚动展开每周模板：未来 14 天（含今天）内、在模板生效范围内的时段实例。
     * 对同一 (template_id, schedule_date, start_time) 幂等；已有实例不会被重建或覆盖。
     */
    @Transactional
    public int expandWeekly() {
        return expandWeeklyInternal(LocalDateTime.now());
    }

    private int expandWeeklyInternal(LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        LocalDate horizon = today.plusDays(EXPANSION_DAYS);
        List<TimeSlotTemplate> templates = templateMapper.selectList(new LambdaQueryWrapper<TimeSlotTemplate>()
                .eq(TimeSlotTemplate::getStatus, "ACTIVE")
                .eq(TimeSlotTemplate::getRecurrence, "WEEKLY")
                .isNotNull(TimeSlotTemplate::getActiveFrom)
                .le(TimeSlotTemplate::getActiveFrom, horizon)
                .and(w -> w.isNull(TimeSlotTemplate::getActiveUntil).or()
                        .ge(TimeSlotTemplate::getActiveUntil, today)));
        int created = 0;
        for (TimeSlotTemplate template : templates) {
            List<TimeSlotTemplateDay> days = templateDayMapper.selectList(
                    new LambdaQueryWrapper<TimeSlotTemplateDay>().eq(TimeSlotTemplateDay::getTemplateId, template.getId())
                            .isNotNull(TimeSlotTemplateDay::getDayOfWeek));
            if (days.isEmpty()) {
                continue;
            }
            for (LocalDate date = today; date.isBefore(horizon); date = date.plusDays(1)) {
                if (date.isBefore(template.getActiveFrom())) {
                    continue;
                }
                if (template.getActiveUntil() != null && date.isAfter(template.getActiveUntil())) {
                    continue;
                }
                int weekday = date.getDayOfWeek().getValue();
                for (TimeSlotTemplateDay day : days) {
                    if (day.getDayOfWeek() == null || day.getDayOfWeek() != weekday) {
                        continue;
                    }
                    LocalDateTime start = LocalDateTime.of(date, day.getStartTime());
                    LocalDateTime end = LocalDateTime.of(date, day.getEndTime());
                    if (!start.isAfter(now) || !end.isAfter(start)) {
                        continue;
                    }
                    try {
                        if (insertTimeSlotIfAbsent(template, date, day.getStartTime(), day.getEndTime(), now)) {
                            created++;
                        }
                    } catch (DuplicateKeyException ignored) {
                        // 唯一键 (template_id, schedule_date, start_time) 兜底：并发任务下跳过已生成实例
                    }
                }
            }
        }
        return created;
    }

    private void createOnceSlots(TimeSlotTemplate template, List<TemplateDayInput> days, LocalDateTime now) {
        for (TemplateDayInput day : days) {
            LocalDate date = day.occurrenceDate();
            LocalDateTime start = LocalDateTime.of(date, day.startTime());
            if (!start.isAfter(now)) {
                // 已开始的单次时段没有报名意义，但仍按模板创建，便于管理员查看/取消
            }
            try {
                insertTimeSlotIfAbsent(template, date, day.startTime(), day.endTime(), now);
            } catch (DuplicateKeyException ignored) {
            }
        }
    }

    private boolean insertTimeSlotIfAbsent(TimeSlotTemplate template, LocalDate date, LocalTime startTime,
                                            LocalTime endTime, LocalDateTime now) {
        Long exists = timeSlotMapper.selectCount(new LambdaQueryWrapper<TimeSlot>()
                .eq(TimeSlot::getTemplateId, template.getId())
                .eq(TimeSlot::getScheduleDate, date)
                .eq(TimeSlot::getStartTime, startTime));
        if (exists != null && exists > 0) {
            return false;
        }
        LocalDateTime start = LocalDateTime.of(date, startTime);
        TimeSlot slot = new TimeSlot();
        slot.setTemplateId(template.getId());
        slot.setTitle(template.getTitle());
        slot.setVenueId(template.getVenueId());
        slot.setScheduleDate(date);
        slot.setStartTime(startTime);
        slot.setEndTime(endTime);
        slot.setSignupDeadline(start.minusHours(template.getSignupCutoffHours()));
        slot.setMinGroupSize(template.getMinGroupSize());
        slot.setStatus("OPEN");
        slot.setVersion(0L);
        slot.setCreateTime(now);
        slot.setUpdateTime(now);
        timeSlotMapper.insert(slot);
        return true;
    }

    private void cancelSlotInternal(TimeSlot slot, LocalDateTime now) {
        int rows = timeSlotMapper.update(null, new LambdaUpdateWrapper<TimeSlot>()
                .eq(TimeSlot::getId, slot.getId())
                .eq(TimeSlot::getVersion, slot.getVersion())
                .set(TimeSlot::getStatus, "CANCELLED")
                .set(TimeSlot::getVersion, slot.getVersion() + 1)
                .set(TimeSlot::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(409, "时段状态已变化，请刷新后重试");
        }
        List<SlotSignup> signups = signupMapper.selectList(new LambdaQueryWrapper<SlotSignup>()
                .eq(SlotSignup::getTimeSlotId, slot.getId()).eq(SlotSignup::getStatus, "REGISTERED"));
        String when = slot.getScheduleDate() + " " + shortTime(slot.getStartTime()) + "-" + shortTime(slot.getEndTime());
        for (SlotSignup signup : signups) {
            int updated = signupMapper.update(null, new LambdaUpdateWrapper<SlotSignup>()
                    .eq(SlotSignup::getId, signup.getId())
                    .eq(SlotSignup::getVersion, signup.getVersion())
                    .set(SlotSignup::getStatus, "CANCELLED")
                    .set(SlotSignup::getCancelledAt, now)
                    .set(SlotSignup::getVersion, signup.getVersion() + 1)
                    .set(SlotSignup::getUpdateTime, now));
            if (updated > 0) {
                notifier.notifyStudent(signup.getStudentId(), "SLOT_CANCELLED", "时段已取消",
                        "您报名的时段「" + slot.getTitle() + "」（" + when + "）已被管理员取消，报名已取消，可改选其他时段");
            }
        }
    }

    // =====================================================================
    // 学员端：报名 / 取消 / 我的报名
    // =====================================================================

    @Transactional(readOnly = true)
    public List<TimeSlotView> listOpenTimeSlots(Long studentId) {
        SysUser student = sysUserMapper.selectById(studentId);
        Long groupId = student == null ? null : student.getGroupId();
        LocalDateTime now = LocalDateTime.now();
        List<TimeSlot> slots = timeSlotMapper.selectList(new LambdaQueryWrapper<TimeSlot>()
                .eq(TimeSlot::getStatus, "OPEN")
                .gt(TimeSlot::getSignupDeadline, now)
                .orderByAsc(TimeSlot::getScheduleDate)
                .orderByAsc(TimeSlot::getStartTime));
        return slots.stream().map(s -> timeSlotView(s, groupId)).collect(Collectors.toList());
    }

    @Transactional
    public SlotSignupView createSignup(Long studentId, Long timeSlotId) {
        SysUser student = sysUserMapper.selectById(studentId);
        if (student == null) {
            throw new BusinessException(404, "用户不存在");
        }
        if (student.getStatus() == null || student.getStatus() != 1) {
            throw new BusinessException(403, "账号已被禁用，无法报名");
        }
        if (student.getGroupId() == null) {
            throw new BusinessException(400, "您尚未分组，暂时无法报名时段班课，请联系管理员设置学员分组");
        }
        TimeSlot slot = timeSlotMapper.lockById(timeSlotId);
        if (slot == null) {
            throw new BusinessException(404, "时段不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        if (!"OPEN".equals(slot.getStatus())) {
            throw new BusinessException(400, "该时段当前不可报名");
        }
        if (!slot.getSignupDeadline().isAfter(now)) {
            throw new BusinessException(400, "该时段报名已截止");
        }
        SlotSignup existing = signupMapper.selectOne(new LambdaQueryWrapper<SlotSignup>()
                .eq(SlotSignup::getTimeSlotId, timeSlotId).eq(SlotSignup::getStudentId, studentId)
                .last("LIMIT 1"));
        if (existing != null) {
            boolean reactivatable = "CANCELLED".equals(existing.getStatus()) && existing.getClassId() == null;
            if (!reactivatable) {
                throw new BusinessException(400, "您已报名该时段，请勿重复报名");
            }
            // 学员在结算前取消后，如时段仍在报名窗口内，允许重新报名（复用原记录，刷新报名时的分组快照）
            int rows = signupMapper.update(null, new LambdaUpdateWrapper<SlotSignup>()
                    .eq(SlotSignup::getId, existing.getId())
                    .eq(SlotSignup::getVersion, existing.getVersion())
                    .set(SlotSignup::getStatus, "REGISTERED")
                    .set(SlotSignup::getGroupId, student.getGroupId())
                    .set(SlotSignup::getCancelledAt, null)
                    .set(SlotSignup::getExcludedReason, null)
                    .set(SlotSignup::getVersion, existing.getVersion() + 1)
                    .set(SlotSignup::getUpdateTime, now));
            if (rows == 0) {
                throw new BusinessException(409, "报名信息已被修改，请刷新后重试");
            }
            return signupView(signupMapper.selectById(existing.getId()));
        }
        SlotSignup signup = new SlotSignup();
        signup.setTimeSlotId(timeSlotId);
        signup.setStudentId(studentId);
        signup.setGroupId(student.getGroupId());
        signup.setStatus("REGISTERED");
        signup.setVersion(0L);
        signup.setCreateTime(now);
        signup.setUpdateTime(now);
        try {
            signupMapper.insert(signup);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(400, "您已报名该时段，请勿重复报名");
        }
        return signupView(signupMapper.selectById(signup.getId()));
    }

    @Transactional
    public SlotSignupView cancelSignup(Long studentId, Long signupId, Long version) {
        SlotSignup signup = signupMapper.lockById(signupId);
        if (signup == null) {
            throw new BusinessException(404, "报名记录不存在");
        }
        if (!Objects.equals(signup.getStudentId(), studentId)) {
            throw new BusinessException(403, "无权操作该报名记录");
        }
        if (!"REGISTERED".equals(signup.getStatus())) {
            throw new BusinessException(400, "当前报名状态不可取消");
        }
        if (version != null && !Objects.equals(signup.getVersion(), version)) {
            throw new BusinessException(409, "报名信息已变化，请刷新后重试");
        }
        LocalDateTime now = LocalDateTime.now();
        if (signup.getClassId() != null) {
            SlotClass clazz = slotClassMapper.lockById(signup.getClassId());
            if (clazz != null && "FORMED".equals(clazz.getStatus())) {
                int remaining = Math.max(0, (clazz.getMemberCount() == null ? 0 : clazz.getMemberCount()) - 1);
                LambdaUpdateWrapper<SlotClass> update = new LambdaUpdateWrapper<SlotClass>()
                        .eq(SlotClass::getId, clazz.getId())
                        .eq(SlotClass::getVersion, clazz.getVersion())
                        .set(SlotClass::getMemberCount, remaining)
                        .set(SlotClass::getStatus, remaining == 0 ? "DISMISSED" : "FORMED")
                        .set(SlotClass::getVersion, clazz.getVersion() + 1)
                        .set(SlotClass::getUpdateTime, now);
                slotClassMapper.update(null, update);
            }
        }
        int rows = signupMapper.update(null, new LambdaUpdateWrapper<SlotSignup>()
                .eq(SlotSignup::getId, signupId)
                .eq(SlotSignup::getVersion, signup.getVersion())
                .set(SlotSignup::getStatus, "CANCELLED")
                .set(SlotSignup::getCancelledAt, now)
                .set(SlotSignup::getVersion, signup.getVersion() + 1)
                .set(SlotSignup::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(409, "报名信息已变化，请刷新后重试");
        }
        return signupView(signupMapper.selectById(signupId));
    }

    @Transactional(readOnly = true)
    public PageHelper<SlotSignupView> listMySignups(Long studentId, Integer pageNum, Integer pageSize, String status) {
        int pn = page(pageNum, 1);
        int ps = size(pageSize, 20);
        LambdaQueryWrapper<SlotSignup> wrapper = new LambdaQueryWrapper<SlotSignup>().eq(SlotSignup::getStudentId, studentId);
        if (status != null && !status.trim().isEmpty()) {
            wrapper.eq(SlotSignup::getStatus, status.trim());
        }
        wrapper.orderByDesc(SlotSignup::getId);
        Page<SlotSignup> page = signupMapper.selectPage(new Page<>(pn, ps), wrapper);
        List<SlotSignupView> list = page.getRecords().stream().map(this::signupView).collect(Collectors.toList());
        return new PageHelper<>(pn, ps, page.getTotal(), list);
    }

    // =====================================================================
    // 截止结算（定时任务）
    // =====================================================================

    /**
     * 扫描已到报名截止时间的 OPEN 时段并逐个结算（每个时段一个事务，由定时任务按批调用）。
     * 结算只生成“临时班”，不扣课时；扣课时发生在管理员分配教练时。
     */
    @Transactional
    public int settleDue() {
        LocalDateTime now = LocalDateTime.now();
        List<TimeSlot> due = timeSlotMapper.selectDue(now);
        int settled = 0;
        for (TimeSlot preview : due) {
            TimeSlot slot = timeSlotMapper.lockById(preview.getId());
            if (slot == null || !"OPEN".equals(slot.getStatus())) {
                continue;
            }
            if (slot.getSignupDeadline().isAfter(now)) {
                continue;
            }
            settleSlotLocked(slot, now);
            settled++;
        }
        return settled;
    }

    private void settleSlotLocked(TimeSlot slot, LocalDateTime now) {
        List<SlotSignup> active = signupMapper.selectList(new LambdaQueryWrapper<SlotSignup>()
                .eq(SlotSignup::getTimeSlotId, slot.getId()).eq(SlotSignup::getStatus, "REGISTERED"));
        Map<Long, List<SlotSignup>> byGroup = new LinkedHashMap<>();
        for (SlotSignup signup : active) {
            byGroup.computeIfAbsent(signup.getGroupId(), k -> new ArrayList<>()).add(signup);
        }
        String when = slot.getScheduleDate() + " " + shortTime(slot.getStartTime()) + "-" + shortTime(slot.getEndTime());
        for (Map.Entry<Long, List<SlotSignup>> entry : byGroup.entrySet()) {
            Long groupId = entry.getKey();
            List<SlotSignup> members = entry.getValue();
            if (members.size() >= slot.getMinGroupSize()) {
                Long exists = slotClassMapper.selectCount(new LambdaQueryWrapper<SlotClass>()
                        .eq(SlotClass::getTimeSlotId, slot.getId()).eq(SlotClass::getGroupId, groupId));
                if (exists != null && exists > 0) {
                    continue;
                }
                SlotClass clazz = new SlotClass();
                clazz.setTimeSlotId(slot.getId());
                clazz.setGroupId(groupId);
                clazz.setVenueId(slot.getVenueId());
                clazz.setScheduleDate(slot.getScheduleDate());
                clazz.setStartTime(slot.getStartTime());
                clazz.setEndTime(slot.getEndTime());
                clazz.setMemberCount(members.size());
                clazz.setStatus("FORMED");
                clazz.setVersion(0L);
                clazz.setCreateTime(now);
                clazz.setUpdateTime(now);
                try {
                    slotClassMapper.insert(clazz);
                } catch (DuplicateKeyException e) {
                    continue;
                }
                for (SlotSignup signup : members) {
                    signupMapper.update(null, new LambdaUpdateWrapper<SlotSignup>()
                            .eq(SlotSignup::getId, signup.getId())
                            .eq(SlotSignup::getStatus, "REGISTERED")
                            .set(SlotSignup::getClassId, clazz.getId())
                            .set(SlotSignup::getUpdateTime, now));
                    notifier.notifyStudent(signup.getStudentId(), "SLOT_CLASS_FORMED", "时段班课已成班",
                            "您报名的时段「" + slot.getTitle() + "」（" + when + "）已达到开班人数，等待管理员分配教练；分配成课后才会扣 1 课时。");
                }
            } else {
                for (SlotSignup signup : members) {
                    int rows = signupMapper.update(null, new LambdaUpdateWrapper<SlotSignup>()
                            .eq(SlotSignup::getId, signup.getId())
                            .eq(SlotSignup::getStatus, "REGISTERED")
                            .set(SlotSignup::getStatus, "VOIDED")
                            .set(SlotSignup::getVersion, signup.getVersion() + 1)
                            .set(SlotSignup::getUpdateTime, now));
                    if (rows > 0) {
                        notifier.notifyStudent(signup.getStudentId(), "SLOT_VOIDED", "报名已作废",
                                "您报名的时段「" + slot.getTitle() + "」（" + when + "）未达到最低开班人数（"
                                        + slot.getMinGroupSize() + " 人），报名已作废，不扣课时，可改选其他时段。");
                    }
                }
            }
        }
        int rows = timeSlotMapper.update(null, new LambdaUpdateWrapper<TimeSlot>()
                .eq(TimeSlot::getId, slot.getId())
                .eq(TimeSlot::getVersion, slot.getVersion())
                .set(TimeSlot::getStatus, "SETTLED")
                .set(TimeSlot::getVersion, slot.getVersion() + 1)
                .set(TimeSlot::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(409, "时段状态已变化，结算失败");
        }
    }

    // =====================================================================
    // 管理端：成班列表 / 分配教练 / 解散 / 补录 / 退报
    // =====================================================================

    @Transactional(readOnly = true)
    public PageHelper<SlotClassView> listClasses(Integer pageNum, Integer pageSize, String status, Long timeSlotId) {
        int pn = page(pageNum, 1);
        int ps = size(pageSize, 20);
        LambdaQueryWrapper<SlotClass> wrapper = new LambdaQueryWrapper<>();
        if (status != null && !status.trim().isEmpty()) {
            wrapper.eq(SlotClass::getStatus, status.trim());
        }
        if (timeSlotId != null) {
            wrapper.eq(SlotClass::getTimeSlotId, timeSlotId);
        }
        wrapper.orderByDesc(SlotClass::getId);
        Page<SlotClass> page = slotClassMapper.selectPage(new Page<>(pn, ps), wrapper);
        List<SlotClassView> list = page.getRecords().stream().map(this::classView).collect(Collectors.toList());
        return new PageHelper<>(pn, ps, page.getTotal(), list);
    }

    @Transactional(readOnly = true)
    public PageHelper<SlotSignupView> listAdminSignups(Integer pageNum, Integer pageSize, String status,
                                                        Long classId, Long timeSlotId) {
        int pn = page(pageNum, 1);
        int ps = size(pageSize, 20);
        LambdaQueryWrapper<SlotSignup> wrapper = new LambdaQueryWrapper<>();
        if (status != null && !status.trim().isEmpty()) {
            wrapper.eq(SlotSignup::getStatus, status.trim());
        }
        if (classId != null) {
            wrapper.eq(SlotSignup::getClassId, classId);
        }
        if (timeSlotId != null) {
            wrapper.eq(SlotSignup::getTimeSlotId, timeSlotId);
        }
        wrapper.orderByDesc(SlotSignup::getId);
        Page<SlotSignup> page = signupMapper.selectPage(new Page<>(pn, ps), wrapper);
        List<SlotSignupView> list = page.getRecords().stream().map(this::signupView).collect(Collectors.toList());
        return new PageHelper<>(pn, ps, page.getTotal(), list);
    }

    @Transactional
    public SlotClassView assignCoach(Long classId, AssignCoachRequest request) {
        SlotClass clazz = slotClassMapper.lockById(classId);
        if (clazz == null) {
            throw new BusinessException(404, "班级不存在");
        }
        if (!"FORMED".equals(clazz.getStatus()) && !"BLOCKED".equals(clazz.getStatus())) {
            throw new BusinessException(400, "当前班级状态不可分配教练（仅待分配/分配失败状态可操作）");
        }
        if (!Objects.equals(clazz.getVersion(), request.version())) {
            throw new BusinessException(409, "班级信息已被修改，请刷新后重试");
        }
        SysUser coach = sysUserMapper.selectById(request.coachId());
        if (coach == null || !"coach".equals(coach.getUserType()) || coach.getStatus() == null || coach.getStatus() != 1) {
            throw new BusinessException(400, "教练不存在或已被禁用");
        }
        Venue venue = venueMapper.selectById(clazz.getVenueId());
        if (venue == null || venue.getStatus() == null || venue.getStatus() != 1) {
            throw new BusinessException(400, "场地不存在或已被禁用，无法分配");
        }
        if (hasCoachScheduleConflict(coach.getId(), clazz.getScheduleDate(), clazz.getStartTime(), clazz.getEndTime())) {
            throw new BusinessException(400, "该教练在该时间段已有其他排课，请换一位教练或调整时间");
        }
        if (hasVenueScheduleConflict(clazz.getVenueId(), clazz.getScheduleDate(), clazz.getStartTime(), clazz.getEndTime())) {
            throw new BusinessException(400, "该场地在该时间段已被其他排课占用，无法分配");
        }
        LocalDateTime now = LocalDateTime.now();
        List<SlotSignup> members = signupMapper.selectList(new LambdaQueryWrapper<SlotSignup>()
                .eq(SlotSignup::getClassId, classId)
                .in(SlotSignup::getStatus, "REGISTERED", "EXCLUDED")
                .orderByAsc(SlotSignup::getStudentId));
        List<SlotSignup> eligible = new ArrayList<>();
        Map<Long, String> excludeReasons = new LinkedHashMap<>();
        for (SlotSignup member : members) {
            SysUser student = sysUserMapper.selectById(member.getStudentId());
            String reason = null;
            if (student == null || student.getStatus() == null || student.getStatus() != 1) {
                reason = "学员账号不存在或已被禁用";
            } else if (hasStudentConflict(member.getStudentId(), clazz.getScheduleDate(),
                    clazz.getStartTime(), clazz.getEndTime())) {
                reason = "学员在该时段已有其他预约";
            } else if (sysUserMapper.deductHours(member.getStudentId(), 1) == 0) {
                reason = "课时不足";
            }
            if (reason == null) {
                eligible.add(member);
            } else {
                excludeReasons.put(member.getId(), reason);
            }
        }
        TimeSlot slot = timeSlotMapper.selectById(clazz.getTimeSlotId());
        String title = slot == null ? "时段班课" : slot.getTitle();
        String when = classTime(clazz);
        if (eligible.isEmpty()) {
            for (SlotSignup member : members) {
                String reason = excludeReasons.getOrDefault(member.getId(), "暂未满足入班条件");
                signupMapper.update(null, new LambdaUpdateWrapper<SlotSignup>()
                        .eq(SlotSignup::getId, member.getId())
                        .eq(SlotSignup::getVersion, member.getVersion())
                        .set(SlotSignup::getStatus, "EXCLUDED")
                        .set(SlotSignup::getExcludedReason, reason)
                        .set(SlotSignup::getVersion, member.getVersion() + 1)
                        .set(SlotSignup::getUpdateTime, now));
                notifier.notifyStudent(member.getStudentId(), "CLASS_CREDIT_SHORT", "暂未入班",
                        "您报名的「" + title + "」（" + when + "）暂未入班，原因：" + reason
                                + "。请充值或处理冲突后联系管理员补录/重新分配。");
            }
            int rows = slotClassMapper.update(null, new LambdaUpdateWrapper<SlotClass>()
                    .eq(SlotClass::getId, classId)
                    .eq(SlotClass::getVersion, clazz.getVersion())
                    .set(SlotClass::getStatus, "BLOCKED")
                    .set(SlotClass::getVersion, clazz.getVersion() + 1)
                    .set(SlotClass::getUpdateTime, now));
            if (rows == 0) {
                throw new BusinessException(409, "班级信息已被修改，请刷新后重试");
            }
            notifier.notifyAdmins("SLOT_CLASS_BLOCKED", "班课分配失败",
                    "「" + title + "」（" + when + "）没有可入班学员（课时不足或时间冲突），已标记为分配失败，请充值后重新分配或解散。");
            return classView(slotClassMapper.selectById(classId));
        }

        CoachSchedule schedule = new CoachSchedule();
        schedule.setCoachId(coach.getId());
        schedule.setVenueId(clazz.getVenueId());
        schedule.setScheduleDate(clazz.getScheduleDate());
        schedule.setStartTime(clazz.getStartTime());
        schedule.setEndTime(clazz.getEndTime());
        schedule.setStatus(1);
        schedule.setCreateTime(now);
        coachScheduleMapper.insert(schedule);

        for (SlotSignup member : eligible) {
            Booking booking = new Booking();
            booking.setStudentId(member.getStudentId());
            booking.setCoachId(coach.getId());
            booking.setVenueId(clazz.getVenueId());
            booking.setScheduleDate(clazz.getScheduleDate());
            booking.setStartTime(clazz.getStartTime());
            booking.setEndTime(clazz.getEndTime());
            booking.setStatus("confirmed");
            booking.setCreateTime(now);
            booking.setConfirmTime(now);
            bookingMapper.insert(booking);
            signupMapper.update(null, new LambdaUpdateWrapper<SlotSignup>()
                    .eq(SlotSignup::getId, member.getId())
                    .eq(SlotSignup::getVersion, member.getVersion())
                    .set(SlotSignup::getStatus, "CONVERTED")
                    .set(SlotSignup::getExcludedReason, null)
                    .set(SlotSignup::getVersion, member.getVersion() + 1)
                    .set(SlotSignup::getUpdateTime, now));
        }
        for (SlotSignup member : members) {
            if (eligible.stream().anyMatch(e -> Objects.equals(e.getId(), member.getId()))) {
                continue;
            }
            String reason = excludeReasons.getOrDefault(member.getId(), "暂未满足入班条件");
            signupMapper.update(null, new LambdaUpdateWrapper<SlotSignup>()
                    .eq(SlotSignup::getId, member.getId())
                    .eq(SlotSignup::getVersion, member.getVersion())
                    .set(SlotSignup::getStatus, "EXCLUDED")
                    .set(SlotSignup::getExcludedReason, reason)
                    .set(SlotSignup::getVersion, member.getVersion() + 1)
                    .set(SlotSignup::getUpdateTime, now));
            notifier.notifyStudent(member.getStudentId(), "CLASS_CREDIT_SHORT", "暂未入班",
                    "您报名的「" + title + "」（" + when + "）暂未入班，原因：" + reason
                            + "。请充值或处理冲突后联系管理员补录。");
        }
        int rows = slotClassMapper.update(null, new LambdaUpdateWrapper<SlotClass>()
                .eq(SlotClass::getId, classId)
                .eq(SlotClass::getVersion, clazz.getVersion())
                .set(SlotClass::getCoachId, coach.getId())
                .set(SlotClass::getCoachScheduleId, schedule.getId())
                .set(SlotClass::getMemberCount, eligible.size())
                .set(SlotClass::getAssignedAt, now)
                .set(SlotClass::getStatus, "ASSIGNED")
                .set(SlotClass::getVersion, clazz.getVersion() + 1)
                .set(SlotClass::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(409, "班级信息已被修改，请刷新后重试");
        }
        for (SlotSignup member : eligible) {
            notifier.notifyStudent(member.getStudentId(), "CLASS_CONFIRMED", "时段班课已成课",
                    "您报名的时段「" + title + "」（" + when + "）已分配教练 " + safeName(coach)
                            + "，已生成确认预约并扣除 1 课时，可在“我的预约”中查看。");
        }
        notifier.notifyCoach(coach.getId(), "CLASS_ASSIGNED_TO_COACH", "新班课分配",
                "您被分配教授「" + title + "」（" + when + "，场地：" + venue.getName() + "），共 "
                        + eligible.size() + " 名学员，请在预约列表中查看。");
        return classView(slotClassMapper.selectById(classId));
    }

    @Transactional
    public SlotClassView dismissClass(Long classId, DismissClassRequest request) {
        SlotClass clazz = slotClassMapper.lockById(classId);
        if (clazz == null) {
            throw new BusinessException(404, "班级不存在");
        }
        if (!"FORMED".equals(clazz.getStatus()) && !"BLOCKED".equals(clazz.getStatus())) {
            throw new BusinessException(400, "仅尚未分配成课的班级可解散");
        }
        if (!Objects.equals(clazz.getVersion(), request.version())) {
            throw new BusinessException(409, "班级信息已被修改，请刷新后重试");
        }
        LocalDateTime now = LocalDateTime.now();
        TimeSlot slot = timeSlotMapper.selectById(clazz.getTimeSlotId());
        String title = slot == null ? "时段班课" : slot.getTitle();
        String when = classTime(clazz);
        List<SlotSignup> members = signupMapper.selectList(new LambdaQueryWrapper<SlotSignup>()
                .eq(SlotSignup::getClassId, classId).in(SlotSignup::getStatus, "REGISTERED", "EXCLUDED"));
        for (SlotSignup member : members) {
            int updated = signupMapper.update(null, new LambdaUpdateWrapper<SlotSignup>()
                    .eq(SlotSignup::getId, member.getId())
                    .eq(SlotSignup::getVersion, member.getVersion())
                    .set(SlotSignup::getStatus, "VOIDED")
                    .set(SlotSignup::getVersion, member.getVersion() + 1)
                    .set(SlotSignup::getUpdateTime, now));
            if (updated > 0) {
                notifier.notifyStudent(member.getStudentId(), "SLOT_VOIDED", "班课已取消",
                        "您报名的「" + title + "」（" + when + "）已被管理员解散，报名作废，可改选其他时段。"
                                + (request.reason() == null || request.reason().trim().isEmpty()
                                ? "" : "原因：" + request.reason().trim()));
            }
        }
        int rows = slotClassMapper.update(null, new LambdaUpdateWrapper<SlotClass>()
                .eq(SlotClass::getId, classId)
                .eq(SlotClass::getVersion, clazz.getVersion())
                .set(SlotClass::getStatus, "DISMISSED")
                .set(SlotClass::getMemberCount, 0)
                .set(SlotClass::getVersion, clazz.getVersion() + 1)
                .set(SlotClass::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(409, "班级信息已被修改，请刷新后重试");
        }
        return classView(slotClassMapper.selectById(classId));
    }

    /**
     * 补录：班级已 ASSIGNED 后，对 EXCLUDED 学员在余额/冲突恢复后再次入班。
     * 老项目没有课程容量字段，因此不写“容量 +1 修订”，直接追加一条 confirmed 预约并扣 1 课时。
     */
    @Transactional
    public SlotSignupView retrySignup(Long signupId, Long version) {
        SlotSignup signup = signupMapper.lockById(signupId);
        if (signup == null) {
            throw new BusinessException(404, "报名记录不存在");
        }
        if (!"EXCLUDED".equals(signup.getStatus())) {
            throw new BusinessException(400, "仅待补录（课时不足/时间冲突被排除）的报名可以补录");
        }
        if (!Objects.equals(signup.getVersion(), version)) {
            throw new BusinessException(409, "报名信息已被修改，请刷新后重试");
        }
        if (signup.getClassId() == null) {
            throw new BusinessException(400, "该报名尚未进入班级，无法补录");
        }
        SlotClass clazz = slotClassMapper.lockById(signup.getClassId());
        if (clazz == null || !"ASSIGNED".equals(clazz.getStatus()) || clazz.getCoachScheduleId() == null) {
            throw new BusinessException(400, "班级尚未分配成课，无法补录；请让管理员重新分配教练");
        }
        LocalDateTime start = LocalDateTime.of(clazz.getScheduleDate(), clazz.getStartTime());
        if (!start.isAfter(LocalDateTime.now())) {
            throw new BusinessException(400, "课程已开始，不能补录");
        }
        CoachSchedule schedule = coachScheduleMapper.selectById(clazz.getCoachScheduleId());
        if (schedule == null || schedule.getStatus() == null || schedule.getStatus() != 1) {
            throw new BusinessException(400, "原课程排课已取消或不可用，无法补录");
        }
        if (hasStudentConflict(signup.getStudentId(), clazz.getScheduleDate(), clazz.getStartTime(), clazz.getEndTime())) {
            throw new BusinessException(400, "该学员此时段已有其他预约，无法补录");
        }
        if (sysUserMapper.deductHours(signup.getStudentId(), 1) == 0) {
            throw new BusinessException(400, "学员课时不足，请先在“课时充值”中充值");
        }
        LocalDateTime now = LocalDateTime.now();
        Booking booking = new Booking();
        booking.setStudentId(signup.getStudentId());
        booking.setCoachId(clazz.getCoachId());
        booking.setVenueId(clazz.getVenueId());
        booking.setScheduleDate(clazz.getScheduleDate());
        booking.setStartTime(clazz.getStartTime());
        booking.setEndTime(clazz.getEndTime());
        booking.setStatus("confirmed");
        booking.setCreateTime(now);
        booking.setConfirmTime(now);
        bookingMapper.insert(booking);
        int signupRows = signupMapper.update(null, new LambdaUpdateWrapper<SlotSignup>()
                .eq(SlotSignup::getId, signupId)
                .eq(SlotSignup::getVersion, signup.getVersion())
                .set(SlotSignup::getStatus, "CONVERTED")
                .set(SlotSignup::getExcludedReason, null)
                .set(SlotSignup::getVersion, signup.getVersion() + 1)
                .set(SlotSignup::getUpdateTime, now));
        if (signupRows == 0) {
            throw new BusinessException(409, "报名信息已被修改，请刷新后重试");
        }
        int classRows = slotClassMapper.update(null, new LambdaUpdateWrapper<SlotClass>()
                .eq(SlotClass::getId, clazz.getId())
                .eq(SlotClass::getVersion, clazz.getVersion())
                .set(SlotClass::getMemberCount, (clazz.getMemberCount() == null ? 0 : clazz.getMemberCount()) + 1)
                .set(SlotClass::getVersion, clazz.getVersion() + 1)
                .set(SlotClass::getUpdateTime, now));
        if (classRows == 0) {
            throw new BusinessException(409, "班级信息已被修改，请刷新后重试");
        }
        TimeSlot slot = timeSlotMapper.selectById(clazz.getTimeSlotId());
        String title = slot == null ? "时段班课" : slot.getTitle();
        notifier.notifyStudent(signup.getStudentId(), "CLASS_CONFIRMED", "补录成功",
                "您已成功补录「" + title + "」（" + classTime(clazz) + "），已生成确认预约并扣除 1 课时，可在“我的预约”中查看。");
        return signupView(signupMapper.selectById(signupId));
    }

    @Transactional
    public void withdrawSignup(Long signupId) {
        SlotSignup signup = signupMapper.lockById(signupId);
        if (signup == null) {
            throw new BusinessException(404, "报名记录不存在");
        }
        if (!"EXCLUDED".equals(signup.getStatus())) {
            throw new BusinessException(400, "仅待补录（EXCLUDED）的学员可以退报");
        }
        LocalDateTime now = LocalDateTime.now();
        int rows = signupMapper.update(null, new LambdaUpdateWrapper<SlotSignup>()
                .eq(SlotSignup::getId, signupId)
                .eq(SlotSignup::getVersion, signup.getVersion())
                .set(SlotSignup::getStatus, "CANCELLED")
                .set(SlotSignup::getCancelledAt, now)
                .set(SlotSignup::getVersion, signup.getVersion() + 1)
                .set(SlotSignup::getUpdateTime, now));
        if (rows == 0) {
            throw new BusinessException(409, "报名信息已被修改，请刷新后重试");
        }
    }

    // =====================================================================
    // 内部校验 / 转换 / 视图
    // =====================================================================

    private boolean hasStudentConflict(Long studentId, LocalDate date, LocalTime start, LocalTime end) {
        Long count = bookingMapper.selectCount(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getStudentId, studentId)
                .eq(Booking::getScheduleDate, date)
                .in(Booking::getStatus, "pending", "confirmed", "leave_pending")
                .lt(Booking::getStartTime, end)
                .gt(Booking::getEndTime, start));
        return count != null && count > 0;
    }

    private boolean hasCoachScheduleConflict(Long coachId, LocalDate date, LocalTime start, LocalTime end) {
        Long count = coachScheduleMapper.selectCount(new LambdaQueryWrapper<CoachSchedule>()
                .eq(CoachSchedule::getCoachId, coachId)
                .eq(CoachSchedule::getScheduleDate, date)
                .eq(CoachSchedule::getStatus, 1)
                .lt(CoachSchedule::getStartTime, end)
                .gt(CoachSchedule::getEndTime, start));
        return count != null && count > 0;
    }

    private boolean hasVenueScheduleConflict(Long venueId, LocalDate date, LocalTime start, LocalTime end) {
        Long count = coachScheduleMapper.selectCount(new LambdaQueryWrapper<CoachSchedule>()
                .eq(CoachSchedule::getVenueId, venueId)
                .eq(CoachSchedule::getScheduleDate, date)
                .eq(CoachSchedule::getStatus, 1)
                .lt(CoachSchedule::getStartTime, end)
                .gt(CoachSchedule::getEndTime, start));
        return count != null && count > 0;
    }

    private void validateVenueActive(Long venueId) {
        Venue venue = venueMapper.selectById(venueId);
        if (venue == null) {
            throw new BusinessException(404, "场地不存在");
        }
        if (venue.getStatus() == null || venue.getStatus() != 1) {
            throw new BusinessException(400, "场地已被禁用，无法创建时段模板");
        }
    }

    private TemplateCommand normalizeTemplate(String title, Long venueId, String recurrence, LocalDate activeFrom,
                                               LocalDate activeUntil, Integer cutoffHours, Integer minGroupSize,
                                               List<TemplateDayInput> days) {
        String normalizedTitle = requiredText(title, "模板标题不能为空");
        if (venueId == null) {
            throw new BusinessException(400, "场地不能为空");
        }
        if (!Recurrence.ONCE.name().equals(recurrence) && !Recurrence.WEEKLY.name().equals(recurrence)) {
            throw new BusinessException(400, "重复类型不合法");
        }
        if (days == null || days.isEmpty()) {
            throw new BusinessException(400, "至少需要一个时间档");
        }
        if (cutoffHours == null || cutoffHours < 1 || cutoffHours > 720) {
            throw new BusinessException(400, "报名截止提前小时数须在 1-720 之间");
        }
        if (minGroupSize == null || minGroupSize < 1 || minGroupSize > 200) {
            throw new BusinessException(400, "最低开班人数须在 1-200 之间");
        }
        boolean weekly = Recurrence.WEEKLY.name().equals(recurrence);
        if (weekly) {
            if (activeFrom == null) {
                throw new BusinessException(400, "每周模板必须填写生效开始日期");
            }
            if (activeUntil != null && activeUntil.isBefore(activeFrom)) {
                throw new BusinessException(400, "生效结束日期不能早于开始日期");
            }
        } else {
            activeFrom = null;
            activeUntil = null;
        }
        List<TemplateDayInput> seen = new ArrayList<>();
        for (TemplateDayInput day : days) {
            if (day.startTime() == null || day.endTime() == null) {
                throw new BusinessException(400, "每个时间档都需要开始时间和结束时间");
            }
            if (!day.endTime().isAfter(day.startTime())) {
                throw new BusinessException(400, "结束时间必须晚于开始时间");
            }
            if (weekly) {
                if (day.dayOfWeek() == null || day.dayOfWeek() < 1 || day.dayOfWeek() > 7 || day.occurrenceDate() != null) {
                    throw new BusinessException(400, "每周模板的时间档使用 dayOfWeek(1-7)，不能填 occurrenceDate");
                }
            } else {
                if (day.occurrenceDate() == null || day.dayOfWeek() != null) {
                    throw new BusinessException(400, "单次模板的时间档需要 occurrenceDate，不能填 dayOfWeek");
                }
            }
            for (TemplateDayInput other : seen) {
                boolean sameDay = weekly
                        ? Objects.equals(other.dayOfWeek(), day.dayOfWeek())
                        : Objects.equals(other.occurrenceDate(), day.occurrenceDate());
                if (sameDay && other.startTime().equals(day.startTime())) {
                    throw new BusinessException(400, "同一天存在开始时间相同的重复时间档");
                }
            }
            seen.add(day);
        }
        List<TemplateDayInput> sorted = new ArrayList<>(days);
        sorted.sort(Comparator
                .comparing((TemplateDayInput d) -> d.dayOfWeek() == null ? 8 : d.dayOfWeek())
                .thenComparing(d -> d.occurrenceDate() == null ? LocalDate.MAX : d.occurrenceDate())
                .thenComparing(TemplateDayInput::startTime));
        return new TemplateCommand(normalizedTitle, venueId, recurrence, activeFrom, activeUntil, cutoffHours,
                minGroupSize, sorted);
    }

    private void insertTemplateDays(Long templateId, List<TemplateDayInput> days, LocalDateTime now) {
        for (TemplateDayInput input : days) {
            TimeSlotTemplateDay day = new TimeSlotTemplateDay();
            day.setTemplateId(templateId);
            day.setDayOfWeek(input.dayOfWeek());
            day.setOccurrenceDate(input.occurrenceDate());
            day.setStartTime(input.startTime());
            day.setEndTime(input.endTime());
            day.setCreateTime(now);
            templateDayMapper.insert(day);
        }
    }

    private GroupView groupView(StudentGroup group) {
        return new GroupView(group.getId(), group.getName(), group.getDescription(), group.getStatus(),
                group.getVersion(), group.getCreateTime(), group.getUpdateTime());
    }

    private StudentWithGroupView studentWithGroup(SysUser user, Map<Long, StudentGroup> groups) {
        StudentGroup group = user.getGroupId() == null ? null : groups.get(user.getGroupId());
        return new StudentWithGroupView(user.getId(), user.getUsername(), user.getNickname(), user.getPhone(),
                user.getUserType(), user.getRemainingHours(), user.getStatus(), user.getGroupId(),
                group == null ? null : group.getName());
    }

    private TemplateView templateView(TimeSlotTemplate template) {
        Venue venue = venueMapper.selectById(template.getVenueId());
        List<TemplateDayView> days = templateDayMapper.selectList(new LambdaQueryWrapper<TimeSlotTemplateDay>()
                        .eq(TimeSlotTemplateDay::getTemplateId, template.getId()))
                .stream()
                .map(d -> new TemplateDayView(d.getDayOfWeek(), d.getOccurrenceDate(), d.getStartTime(), d.getEndTime()))
                .sorted(Comparator
                        .comparing((TemplateDayView d) -> d.dayOfWeek() == null ? 8 : d.dayOfWeek())
                        .thenComparing(d -> d.occurrenceDate() == null ? LocalDate.MAX : d.occurrenceDate())
                        .thenComparing(TemplateDayView::startTime))
                .collect(Collectors.toList());
        return new TemplateView(template.getId(), template.getTitle(), template.getVenueId(),
                venue == null ? null : venue.getName(), template.getRecurrence(), template.getActiveFrom(),
                template.getActiveUntil(), template.getSignupCutoffHours(), template.getMinGroupSize(),
                template.getStatus(), days, template.getVersion(), template.getCreateTime(), template.getUpdateTime());
    }

    private TimeSlotView timeSlotView(TimeSlot slot, Long viewerGroupId) {
        Venue venue = venueMapper.selectById(slot.getVenueId());
        Long signupCount = signupMapper.selectCount(new LambdaQueryWrapper<SlotSignup>()
                .eq(SlotSignup::getTimeSlotId, slot.getId()).eq(SlotSignup::getStatus, "REGISTERED"));
        Long groupSignupCount = 0L;
        if (viewerGroupId != null) {
            groupSignupCount = signupMapper.selectCount(new LambdaQueryWrapper<SlotSignup>()
                    .eq(SlotSignup::getTimeSlotId, slot.getId())
                    .eq(SlotSignup::getStatus, "REGISTERED")
                    .eq(SlotSignup::getGroupId, viewerGroupId));
        }
        return new TimeSlotView(slot.getId(), slot.getTemplateId(), slot.getTitle(), slot.getVenueId(),
                venue == null ? null : venue.getName(), slot.getScheduleDate(), slot.getStartTime(), slot.getEndTime(),
                slot.getSignupDeadline(), slot.getMinGroupSize(), slot.getStatus(), signupCount, groupSignupCount,
                slot.getVersion(), slot.getCreateTime());
    }

    private SlotSignupView signupView(SlotSignup signup) {
        TimeSlot slot = timeSlotMapper.selectById(signup.getTimeSlotId());
        Venue venue = slot == null ? null : venueMapper.selectById(slot.getVenueId());
        SysUser student = sysUserMapper.selectById(signup.getStudentId());
        StudentGroup group = signup.getGroupId() == null ? null : groupMapper.selectById(signup.getGroupId());
        SlotClass clazz = signup.getClassId() == null ? null : slotClassMapper.selectById(signup.getClassId());
        SysUser coach = clazz == null || clazz.getCoachId() == null ? null : sysUserMapper.selectById(clazz.getCoachId());
        return new SlotSignupView(signup.getId(), signup.getTimeSlotId(),
                slot == null ? null : slot.getTitle(), slot == null ? null : slot.getVenueId(),
                venue == null ? null : venue.getName(), slot == null ? null : slot.getScheduleDate(),
                slot == null ? null : slot.getStartTime(), slot == null ? null : slot.getEndTime(),
                signup.getStudentId(), safeName(student), signup.getGroupId(),
                group == null ? null : group.getName(), signup.getClassId(),
                clazz == null ? null : clazz.getStatus(),
                clazz == null ? null : clazz.getCoachScheduleId(),
                clazz == null ? null : clazz.getCoachId(), coach == null ? null : safeName(coach),
                signup.getExcludedReason(), signup.getStatus(), signup.getVersion(), signup.getCreateTime());
    }

    private SlotClassView classView(SlotClass clazz) {
        TimeSlot slot = timeSlotMapper.selectById(clazz.getTimeSlotId());
        StudentGroup group = groupMapper.selectById(clazz.getGroupId());
        Venue venue = venueMapper.selectById(clazz.getVenueId());
        SysUser coach = clazz.getCoachId() == null ? null : sysUserMapper.selectById(clazz.getCoachId());
        List<SlotSignup> signups = signupMapper.selectList(new LambdaQueryWrapper<SlotSignup>()
                .eq(SlotSignup::getClassId, clazz.getId()).orderByAsc(SlotSignup::getStudentId));
        List<SlotClassMemberView> members = new ArrayList<>();
        for (SlotSignup signup : signups) {
            SysUser student = sysUserMapper.selectById(signup.getStudentId());
            StudentGroup memberGroup = groupMapper.selectById(signup.getGroupId());
            members.add(new SlotClassMemberView(signup.getId(), signup.getStudentId(), safeName(student),
                    signup.getGroupId(), memberGroup == null ? null : memberGroup.getName(),
                    student == null ? null : student.getRemainingHours(), signup.getExcludedReason(),
                    signup.getStatus(), signup.getVersion()));
        }
        return new SlotClassView(clazz.getId(), clazz.getTimeSlotId(), slot == null ? null : slot.getTitle(),
                clazz.getGroupId(), group == null ? null : group.getName(), clazz.getVenueId(),
                venue == null ? null : venue.getName(), clazz.getScheduleDate(), clazz.getStartTime(),
                clazz.getEndTime(), clazz.getCoachId(), coach == null ? null : safeName(coach),
                clazz.getCoachScheduleId(), clazz.getMemberCount(), clazz.getStatus(), clazz.getVersion(),
                clazz.getCreateTime(), clazz.getUpdateTime(), members);
    }

    private static String safeName(SysUser user) {
        if (user == null) {
            return "未知";
        }
        return user.getNickname() != null && !user.getNickname().trim().isEmpty()
                ? user.getNickname() : user.getUsername();
    }

    private static String classTime(SlotClass clazz) {
        return clazz.getScheduleDate() + " " + shortTime(clazz.getStartTime()) + "-" + shortTime(clazz.getEndTime());
    }

    private static String shortTime(LocalTime time) {
        return time == null ? "" : time.format(DateTimeFormatter.ofPattern("HH:mm"));
    }

    private static String requiredText(String value, String message) {
        if (value == null || value.trim().isEmpty()) {
            throw new BusinessException(400, message);
        }
        return value.trim();
    }

    private static String optionalText(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static int page(Integer value, int fallback) {
        return value == null || value < 1 ? fallback : value;
    }

    private static int size(Integer value, int fallback) {
        if (value == null || value < 1) {
            return fallback;
        }
        return Math.min(value, 100);
    }

    private record TemplateCommand(String title, Long venueId, String recurrence, LocalDate activeFrom,
                                   LocalDate activeUntil, Integer signupCutoffHours, Integer minGroupSize,
                                   List<TemplateDayInput> days) {
    }
}
