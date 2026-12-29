package edu.scau.mis.lwt.report;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.mapper.BookingMapper;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.mapper.VenueMapper;
import edu.scau.mis.lwt.pojo.entity.Booking;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.pojo.entity.Venue;
import edu.scau.mis.lwt.pojo.vo.CoachStatsVO;
import edu.scau.mis.lwt.pojo.vo.StudentStatsVO;
import edu.scau.mis.lwt.pojo.vo.VenueStatsVO;
import edu.scau.mis.lwt.service.BookingService;
import edu.scau.mis.lwt.slotclass.StudentGroup;
import edu.scau.mis.lwt.slotclass.StudentGroupMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 收集“上课统计 Excel 报表”所需数据（管理员数据看板导出）。
 * <p>
 * 复用看板的三个统计查询（场地/教练/学生，均只统计 completed），并补充：
 * 用户名/手机号/学员分组/剩余课时、已上课逐条明细、导出人/导出时间。
 * 报表的统计口径与数据看板保持一致（日期按 booking.schedule_date 过滤）。
 */
@Service
@RequiredArgsConstructor
public class ClassReportService {

    public static final String REPORT_TITLE = "羽毛球课程上课统计报表";

    private final BookingService bookingService;
    private final BookingMapper bookingMapper;
    private final VenueMapper venueMapper;
    private final SysUserMapper sysUserMapper;
    private final StudentGroupMapper studentGroupMapper;

    /**
     * 构建报表数据。
     *
     * @param startDate       统计开始日期，可为 null
     * @param endDate         统计结束日期，可为 null
     * @param operatorId      当前导出管理员 ID
     * @param operatorUsername 当前导出管理员用户名（兜底）
     */
    public ClassReportData buildReport(LocalDate startDate, LocalDate endDate,
                                       Long operatorId, String operatorUsername) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new BusinessException(400, "开始日期不能晚于结束日期");
        }

        // 先做一次过期结算，确保 completed 口径与看板一致
        bookingService.processExpiredBookings();
        List<VenueStatsVO> venueStats = safeList(bookingService.getVenueStats(startDate, endDate));
        List<CoachStatsVO> coachStats = safeList(bookingService.getCoachStats(startDate, endDate));
        List<StudentStatsVO> studentStats = safeList(bookingService.getStudentStats(startDate, endDate));

        // 已上课明细（与看板统计同口径：completed + 日期范围；按日期/开始时间/ID 升序）
        LambdaQueryWrapper<Booking> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Booking::getStatus, "completed");
        if (startDate != null) {
            wrapper.ge(Booking::getScheduleDate, startDate);
        }
        if (endDate != null) {
            wrapper.le(Booking::getScheduleDate, endDate);
        }
        wrapper.orderByAsc(Booking::getScheduleDate)
                .orderByAsc(Booking::getStartTime)
                .orderByAsc(Booking::getId);
        List<Booking> completed = safeList(bookingMapper.selectList(wrapper));

        // 一次性加载明细/统计涉及的用户、场地、分组，避免 N+1
        Set<Long> userIds = new HashSet<>();
        for (CoachStatsVO c : coachStats) {
            if (c.getCoachId() != null) {
                userIds.add(c.getCoachId());
            }
        }
        for (StudentStatsVO s : studentStats) {
            if (s.getStudentId() != null) {
                userIds.add(s.getStudentId());
            }
        }
        for (Booking b : completed) {
            if (b.getCoachId() != null) {
                userIds.add(b.getCoachId());
            }
            if (b.getStudentId() != null) {
                userIds.add(b.getStudentId());
            }
        }
        Map<Long, SysUser> users = loadUsers(userIds);

        Set<Long> venueIds = new HashSet<>();
        for (Booking b : completed) {
            if (b.getVenueId() != null) {
                venueIds.add(b.getVenueId());
            }
        }
        Map<Long, Venue> venuesById = loadVenues(venueIds);

        Set<Long> groupIds = new HashSet<>();
        for (SysUser u : users.values()) {
            if (u.getGroupId() != null) {
                groupIds.add(u.getGroupId());
            }
        }
        Map<Long, String> groupNames = loadGroupNames(groupIds);

        long totalClasses = completed.size();

        List<ClassReportData.VenueRow> venueRows = new ArrayList<>();
        for (VenueStatsVO v : venueStats) {
            long count = v.getUsageCount() == null ? 0L : v.getUsageCount();
            venueRows.add(ClassReportData.VenueRow.builder()
                    .venueName(hasText(v.getVenueName()) ? v.getVenueName() : "未知场地")
                    .location(hasText(v.getLocation()) ? v.getLocation() : "—")
                    .usageCount(count)
                    .share(share(count, totalClasses))
                    .build());
        }

        List<ClassReportData.CoachRow> coachRows = new ArrayList<>();
        for (CoachStatsVO c : coachStats) {
            SysUser u = users.get(c.getCoachId());
            long count = c.getClassCount() == null ? 0L : c.getClassCount();
            coachRows.add(ClassReportData.CoachRow.builder()
                    .coachId(c.getCoachId())
                    .coachName(coachDisplayName(c, u))
                    .username(u == null ? "—" : orDash(u.getUsername()))
                    .phone(u == null ? "—" : orDash(u.getPhone()))
                    .classCount(count)
                    .share(share(count, totalClasses))
                    .build());
        }

        List<ClassReportData.StudentRow> studentRows = new ArrayList<>();
        for (StudentStatsVO s : studentStats) {
            SysUser u = users.get(s.getStudentId());
            long count = s.getClassCount() == null ? 0L : s.getClassCount();
            String groupName = "未分组";
            if (u != null && u.getGroupId() != null) {
                groupName = groupNames.getOrDefault(u.getGroupId(), "未分组");
            }
            studentRows.add(ClassReportData.StudentRow.builder()
                    .studentId(s.getStudentId())
                    .studentName(studentDisplayName(s, u))
                    .username(u == null ? "—" : orDash(u.getUsername()))
                    .phone(u == null ? "—" : orDash(u.getPhone()))
                    .groupName(groupName)
                    .remainingHours(u == null ? null : u.getRemainingHours())
                    .classCount(count)
                    .share(share(count, totalClasses))
                    .build());
        }

        List<ClassReportData.ClassDetailRow> detailRows = new ArrayList<>();
        for (Booking b : completed) {
            Venue v = venuesById.get(b.getVenueId());
            SysUser c = users.get(b.getCoachId());
            SysUser s = users.get(b.getStudentId());
            detailRows.add(ClassReportData.ClassDetailRow.builder()
                    .bookingId(b.getId())
                    .studentId(b.getStudentId())
                    .coachId(b.getCoachId())
                    .venueId(b.getVenueId())
                    .scheduleDate(b.getScheduleDate())
                    .startTime(b.getStartTime())
                    .endTime(b.getEndTime())
                    .venueName(v != null && hasText(v.getName()) ? v.getName() : "未知场地")
                    .location(v != null && hasText(v.getLocation()) ? v.getLocation() : "—")
                    .coachName(displayName(c, "未知教练", b.getCoachId()))
                    .studentName(displayName(s, "未知学生", b.getStudentId()))
                    .status("已完成")
                    .build());
        }

        long totalVenues = nvl(venueMapper.selectCount(null));
        long totalCoaches = nvl(sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUserType, "coach").eq(SysUser::getStatus, 1)));
        long totalStudents = nvl(sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUserType, "student").eq(SysUser::getStatus, 1)));

        return ClassReportData.builder()
                .title(REPORT_TITLE)
                .startDate(startDate)
                .endDate(endDate)
                .generatedAt(LocalDateTime.now())
                .generatedBy(operatorLabel(operatorId, operatorUsername))
                .totalClasses(totalClasses)
                .totalVenues(totalVenues)
                .totalCoaches(totalCoaches)
                .totalStudents(totalStudents)
                .activeVenues(venueRows.size())
                .activeCoaches(coachRows.size())
                .activeStudents(studentRows.size())
                .venues(venueRows)
                .coaches(coachRows)
                .students(studentRows)
                .details(detailRows)
                .build();
    }

    /**
     * 数据看板趋势汇总（按周/按月/按季/按日）；与导出共用同一套明细与 {@link ClassTrendCalculator}。
     */
    public TrendSummary buildTrend(LocalDate startDate, LocalDate endDate, TrendGranularity granularity) {
        ClassReportData data = buildReport(startDate, endDate, null, null);
        return ClassTrendCalculator.summarize(data, granularity);
    }

    private Map<Long, SysUser> loadUsers(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, SysUser> map = new HashMap<>();
        for (SysUser u : safeList(sysUserMapper.selectBatchIds(ids))) {
            if (u.getId() != null) {
                map.put(u.getId(), u);
            }
        }
        return map;
    }

    private Map<Long, Venue> loadVenues(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, Venue> map = new HashMap<>();
        for (Venue v : safeList(venueMapper.selectBatchIds(ids))) {
            if (v.getId() != null) {
                map.put(v.getId(), v);
            }
        }
        return map;
    }

    private Map<Long, String> loadGroupNames(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> map = new LinkedHashMap<>();
        for (StudentGroup g : safeList(studentGroupMapper.selectBatchIds(ids))) {
            if (g.getId() != null) {
                map.put(g.getId(), hasText(g.getName()) ? g.getName() : ("分组 #" + g.getId()));
            }
        }
        return map;
    }

    private String operatorLabel(Long operatorId, String operatorUsername) {
        SysUser operator = operatorId == null ? null : sysUserMapper.selectById(operatorId);
        if (operator != null) {
            String nickname = operator.getNickname();
            String username = operator.getUsername();
            if (hasText(nickname) && hasText(username) && !nickname.equals(username)) {
                return nickname + "（" + username + "）";
            }
            if (hasText(nickname)) {
                return nickname;
            }
            if (hasText(username)) {
                return username;
            }
        }
        return hasText(operatorUsername) ? operatorUsername : "—";
    }

    private String coachDisplayName(CoachStatsVO c, SysUser u) {
        if (hasText(c.getCoachName())) {
            return c.getCoachName();
        }
        return displayName(u, "未知教练", c.getCoachId());
    }

    private String studentDisplayName(StudentStatsVO s, SysUser u) {
        if (hasText(s.getStudentName())) {
            return s.getStudentName();
        }
        return displayName(u, "未知学生", s.getStudentId());
    }

    private String displayName(SysUser u, String fallback, Long id) {
        if (u != null) {
            if (hasText(u.getNickname())) {
                return u.getNickname();
            }
            if (hasText(u.getUsername())) {
                return u.getUsername();
            }
        }
        return hasText(fallback) ? fallback + (id == null ? "" : " #" + id) : "未知用户";
    }

    private static double share(long count, long total) {
        if (total <= 0 || count <= 0) {
            return 0.0;
        }
        return Math.round(count * 1000.0 / total) / 10.0;
    }

    private static boolean hasText(String s) {
        return StringUtils.hasText(s);
    }

    private static String orDash(String s) {
        return hasText(s) ? s : "—";
    }

    private static long nvl(Long value) {
        return value == null ? 0L : value;
    }

    private static <T> List<T> safeList(List<T> list) {
        return list == null ? Collections.emptyList() : list;
    }
}
