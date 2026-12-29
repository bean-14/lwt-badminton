package edu.scau.mis.lwt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.mapper.BookingMapper;
import edu.scau.mis.lwt.mapper.CoachScheduleMapper;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.mapper.VenueMapper;
import edu.scau.mis.lwt.pojo.entity.Booking;
import edu.scau.mis.lwt.pojo.entity.CoachSchedule;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.pojo.entity.Venue;
import edu.scau.mis.lwt.pojo.vo.CoachEnrollmentStudentVO;
import edu.scau.mis.lwt.pojo.vo.CoachScheduleStudentsVO;
import edu.scau.mis.lwt.pojo.vo.ScheduleVO;
import edu.scau.mis.lwt.slotclass.StudentGroup;
import edu.scau.mis.lwt.slotclass.StudentGroupMapper;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 教练端“查看课程报名学生”：
 * <ul>
 *   <li>课程 = 教练的一条排课（coach_schedule）；预约通过教练 + 日期 + 开始/结束时间关联（与排课已约人数口径一致）；</li>
 *   <li>“报名学生”包含 pending / confirmed / leave_pending / completed（已报名且未取消/未拒绝/非教练未确认），
 *       已取消 / 已拒绝 / 教练未确认不进入名单；</li>
 *   <li>按报名时间升序（同时间按预约 ID 升序），同一学生多条有效记录只保留最早一条；</li>
 *   <li>仅排课所属教练可查看（他人排课返回 403，不存在返回 404）。</li>
 * </ul>
 */
@Service
public class CoachEnrollmentService {

    /** 进入报名学生名单的预约状态 */
    private static final Set<String> ROSTER_STATUSES =
            Set.of("pending", "confirmed", "leave_pending", "completed");

    private final CoachScheduleMapper coachScheduleMapper;
    private final BookingMapper bookingMapper;
    private final SysUserMapper sysUserMapper;
    private final VenueMapper venueMapper;
    private final StudentGroupMapper studentGroupMapper;

    public CoachEnrollmentService(CoachScheduleMapper coachScheduleMapper,
                                  BookingMapper bookingMapper,
                                  SysUserMapper sysUserMapper,
                                  VenueMapper venueMapper,
                                  StudentGroupMapper studentGroupMapper) {
        this.coachScheduleMapper = coachScheduleMapper;
        this.bookingMapper = bookingMapper;
        this.sysUserMapper = sysUserMapper;
        this.venueMapper = venueMapper;
        this.studentGroupMapper = studentGroupMapper;
    }

    /**
     * 查询某节排课的报名学生（完整名单 + 统计）。hover 预览取前 5 条，详情页展示全部。
     */
    public CoachScheduleStudentsVO getScheduleStudents(Long scheduleId, Long coachId) {
        if (scheduleId == null) {
            throw new BusinessException(400, "排课ID不能为空");
        }
        CoachSchedule schedule = coachScheduleMapper.selectById(scheduleId);
        if (schedule == null) {
            throw new BusinessException(404, "排课不存在");
        }
        if (coachId == null || !Objects.equals(schedule.getCoachId(), coachId)) {
            throw new BusinessException(403, "无权查看该课程的报名学生");
        }

        // 与排课“已约人数”相同的关联口径：教练 + 日期 + 开始 + 结束时间
        LambdaQueryWrapper<Booking> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Booking::getCoachId, schedule.getCoachId())
               .eq(Booking::getScheduleDate, schedule.getScheduleDate())
               .eq(Booking::getStartTime, schedule.getStartTime())
               .eq(Booking::getEndTime, schedule.getEndTime())
               .in(Booking::getStatus, ROSTER_STATUSES);
        List<Booking> rows = bookingMapper.selectList(wrapper);
        if (rows == null) {
            rows = Collections.emptyList();
        }
        // 双保险：即使上层 mock / 数据源返回了其他状态，也只保留“报名学生”口径内的状态
        rows = rows.stream()
                .filter(b -> b != null && b.getStatus() != null && ROSTER_STATUSES.contains(b.getStatus()))
                .collect(Collectors.toList());

        // 按报名时间升序（空时间排最后；同时间按预约 ID 升序）
        List<Booking> sorted = new ArrayList<>(rows);
        sorted.sort(Comparator
                .comparing(Booking::getCreateTime, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Booking::getId, Comparator.nullsLast(Comparator.naturalOrder())));

        // 同一学生多条有效记录时，只保留最早报名的记录
        Map<Long, Booking> byStudent = new LinkedHashMap<>();
        for (Booking booking : sorted) {
            if (booking.getStudentId() == null) {
                continue;
            }
            byStudent.putIfAbsent(booking.getStudentId(), booking);
        }
        List<Booking> roster = new ArrayList<>(byStudent.values());

        // 批量加载学生 / 分组信息
        List<Long> studentIds = roster.stream().map(Booking::getStudentId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, SysUser> userMap = new HashMap<>();
        if (!studentIds.isEmpty()) {
            List<SysUser> users = sysUserMapper.selectBatchIds(studentIds);
            if (users != null) {
                for (SysUser user : users) {
                    if (user != null && user.getId() != null) {
                        userMap.put(user.getId(), user);
                    }
                }
            }
        }
        List<Long> groupIds = userMap.values().stream().map(SysUser::getGroupId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, String> groupNames = new HashMap<>();
        if (!groupIds.isEmpty()) {
            List<StudentGroup> groups = studentGroupMapper.selectBatchIds(groupIds);
            if (groups != null) {
                for (StudentGroup group : groups) {
                    if (group != null && group.getId() != null) {
                        groupNames.put(group.getId(), group.getName());
                    }
                }
            }
        }

        int pending = 0;
        int confirmed = 0;
        int leavePending = 0;
        int completed = 0;
        List<CoachEnrollmentStudentVO> students = new ArrayList<>();
        for (Booking booking : roster) {
            SysUser user = userMap.get(booking.getStudentId());
            CoachEnrollmentStudentVO vo = new CoachEnrollmentStudentVO();
            vo.setBookingId(booking.getId());
            vo.setStudentId(booking.getStudentId());
            if (user != null) {
                vo.setUsername(user.getUsername());
                String displayName = user.getNickname();
                if (displayName == null || displayName.isBlank()) {
                    displayName = user.getUsername();
                }
                vo.setNickname(displayName == null || displayName.isBlank() ? "未知学生" : displayName);
                vo.setPhone(user.getPhone());
                vo.setAvatarUrl(user.getAvatarUrl());
                vo.setGroupId(user.getGroupId());
                vo.setGroupName(user.getGroupId() == null ? null : groupNames.get(user.getGroupId()));
                vo.setRemainingHours(user.getRemainingHours());
            } else {
                vo.setNickname("未知学生");
            }
            vo.setStatus(booking.getStatus());
            vo.setCreateTime(booking.getCreateTime());
            vo.setConfirmTime(booking.getConfirmTime());
            vo.setLeaveReason(booking.getLeaveReason());
            vo.setLeaveTime(booking.getLeaveTime());
            students.add(vo);

            switch (booking.getStatus() == null ? "" : booking.getStatus()) {
                case "pending" -> pending++;
                case "confirmed" -> confirmed++;
                case "leave_pending" -> leavePending++;
                case "completed" -> completed++;
                default -> { /* 不在名单状态内的不会出现 */ }
            }
        }
        int activeCount = pending + confirmed + leavePending;

        ScheduleVO scheduleVO = new ScheduleVO();
        BeanUtils.copyProperties(schedule, scheduleVO);
        SysUser coach = schedule.getCoachId() == null ? null : sysUserMapper.selectById(schedule.getCoachId());
        if (coach != null) {
            scheduleVO.setCoachName(coach.getNickname());
        }
        Venue venue = schedule.getVenueId() == null ? null : venueMapper.selectById(schedule.getVenueId());
        if (venue != null) {
            scheduleVO.setVenueName(venue.getName());
        }
        // 与卡片“已约 N 人”同一口径：当前有效报名人数（不含已完成）
        scheduleVO.setBookedCount(activeCount);

        CoachScheduleStudentsVO result = new CoachScheduleStudentsVO();
        result.setSchedule(scheduleVO);
        result.setTotal(students.size());
        result.setActiveCount(activeCount);
        result.setPendingCount(pending);
        result.setConfirmedCount(confirmed);
        result.setLeavePendingCount(leavePending);
        result.setCompletedCount(completed);
        result.setStudents(students);
        return result;
    }
}
