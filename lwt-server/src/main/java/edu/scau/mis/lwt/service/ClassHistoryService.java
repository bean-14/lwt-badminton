package edu.scau.mis.lwt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.mapper.BookingMapper;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.mapper.VenueMapper;
import edu.scau.mis.lwt.pojo.entity.Booking;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.pojo.entity.Venue;
import edu.scau.mis.lwt.pojo.vo.ClassHistoryStudentVO;
import edu.scau.mis.lwt.pojo.vo.ClassHistoryVO;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 管理端上课历史（按班课聚合）：
 * <ul>
 *   <li>只读取 completed（已上课）预约，与看板/导出/学生历史口径一致；</li>
 *   <li>同一 schedule_date + start_time + end_time + venue_id + coach_id 的预约合并成一个“班课”；</li>
 *   <li>班课按日期、开始时间倒序（最新在前）；每个班课保留完整学生名单；</li>
 *   <li>搜索：keyword 匹配学生或教练的昵称/用户名；searchType=all|student|coach；命中学生/教练带 matched 标记；</li>
 *   <li>分页按“班课”计（total=筛选后班课数），不是按预约条数。</li>
 * </ul>
 */
@Service
public class ClassHistoryService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final String[] WEEKDAYS = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
    private static final Set<String> SEARCH_TYPES = Set.of("all", "student", "coach");
    private static final int MAX_PAGE_SIZE = 100;

    private final BookingMapper bookingMapper;
    private final SysUserMapper sysUserMapper;
    private final VenueMapper venueMapper;

    public ClassHistoryService(BookingMapper bookingMapper, SysUserMapper sysUserMapper, VenueMapper venueMapper) {
        this.bookingMapper = bookingMapper;
        this.sysUserMapper = sysUserMapper;
        this.venueMapper = venueMapper;
    }

    public PageHelper<ClassHistoryVO> list(String keyword, String searchType,
                                           LocalDate startDate, LocalDate endDate,
                                           Integer pageNum, Integer pageSize) {
        String type = normalizeSearchType(searchType);
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new BusinessException(400, "开始日期不能晚于结束日期");
        }
        int safePageNum = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int safePageSize = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, MAX_PAGE_SIZE);

        LambdaQueryWrapper<Booking> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Booking::getStatus, "completed");
        if (startDate != null) {
            wrapper.ge(Booking::getScheduleDate, startDate);
        }
        if (endDate != null) {
            wrapper.le(Booking::getScheduleDate, endDate);
        }
        wrapper.orderByDesc(Booking::getScheduleDate)
                .orderByDesc(Booking::getStartTime)
                .orderByAsc(Booking::getId);
        List<Booking> bookings = bookingMapper.selectList(wrapper);
        if (bookings == null || bookings.isEmpty()) {
            return new PageHelper<>(safePageNum, safePageSize, 0L, Collections.emptyList());
        }

        // 批量补充用户/场地信息，避免 N+1
        Set<Long> userIds = new HashSet<>();
        Set<Long> venueIds = new HashSet<>();
        for (Booking b : bookings) {
            if (b.getStudentId() != null) {
                userIds.add(b.getStudentId());
            }
            if (b.getCoachId() != null) {
                userIds.add(b.getCoachId());
            }
            if (b.getVenueId() != null) {
                venueIds.add(b.getVenueId());
            }
        }
        Map<Long, SysUser> userMap = new HashMap<>();
        if (!userIds.isEmpty()) {
            List<SysUser> users = sysUserMapper.selectBatchIds(userIds);
            if (users != null) {
                for (SysUser u : users) {
                    userMap.put(u.getId(), u);
                }
            }
        }
        Map<Long, Venue> venueMap = new HashMap<>();
        if (!venueIds.isEmpty()) {
            List<Venue> venues = venueMapper.selectBatchIds(venueIds);
            if (venues != null) {
                for (Venue v : venues) {
                    venueMap.put(v.getId(), v);
                }
            }
        }

        // 按班课分组（同一日期/起止时间/场地/教练）
        Map<String, ClassAgg> grouped = new LinkedHashMap<>();
        for (Booking b : bookings) {
            String start = timeText(b.getStartTime());
            String end = timeText(b.getEndTime());
            String key = b.getScheduleDate() + "|" + start + "|" + end + "|" + b.getVenueId() + "|" + b.getCoachId();
            ClassAgg agg = grouped.computeIfAbsent(key, k -> new ClassAgg(key, b));
            agg.addStudent(b, userMap);
        }

        List<ClassHistoryVO> all = new ArrayList<>(grouped.size());
        for (ClassAgg agg : grouped.values()) {
            all.add(buildVO(agg, userMap, venueMap));
        }
        all.sort(Comparator
                .comparing(ClassHistoryVO::getScheduleDate, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(ClassHistoryVO::getStartTime, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(ClassHistoryVO::getEndTime, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(ClassHistoryVO::getVenueId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(ClassHistoryVO::getCoachId, Comparator.nullsLast(Comparator.naturalOrder())));

        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        boolean hasKeyword = !kw.isEmpty();
        List<ClassHistoryVO> filtered = new ArrayList<>();
        for (ClassHistoryVO item : all) {
            boolean coachMatched = hasKeyword && matches(kw, item.getCoachName(), item.getCoachUsername());
            int matchedStudents = 0;
            for (ClassHistoryStudentVO stu : item.getStudents()) {
                boolean m = hasKeyword && matches(kw, stu.getStudentName(), stu.getUsername());
                stu.setMatched(m);
                if (m) {
                    matchedStudents++;
                }
            }
            item.setCoachMatched(coachMatched);
            item.setMatchedStudentCount(matchedStudents);
            boolean keep;
            if (!hasKeyword) {
                keep = true;
            } else if ("student".equals(type)) {
                keep = matchedStudents > 0;
            } else if ("coach".equals(type)) {
                keep = coachMatched;
            } else {
                keep = coachMatched || matchedStudents > 0;
            }
            if (keep) {
                filtered.add(item);
            }
        }

        int total = filtered.size();
        long fromLong = (long) (safePageNum - 1) * safePageSize;
        int from = (int) Math.min(fromLong, (long) total);
        int to = Math.min(from + safePageSize, total);
        List<ClassHistoryVO> pageList = from >= to
                ? Collections.emptyList() : new ArrayList<>(filtered.subList(from, to));
        return new PageHelper<>(safePageNum, safePageSize, (long) total, pageList);
    }

    private static ClassHistoryVO buildVO(ClassAgg agg, Map<Long, SysUser> userMap, Map<Long, Venue> venueMap) {
        Booking first = agg.first;
        SysUser coach = userMap.get(first.getCoachId());
        Venue venue = venueMap.get(first.getVenueId());
        String start = timeText(first.getStartTime());
        String end = timeText(first.getEndTime());
        String timeRange;
        if (!start.isEmpty() && !end.isEmpty()) {
            timeRange = start + "-" + end;
        } else if (!start.isEmpty()) {
            timeRange = start;
        } else if (!end.isEmpty()) {
            timeRange = end;
        } else {
            timeRange = "—";
        }
        String coachName = displayName(coach, first.getCoachId(), "教练#");
        String venueName = venue != null && venue.getName() != null ? venue.getName()
                : "场地#" + first.getVenueId();
        String venueLocation = venue != null && venue.getLocation() != null ? venue.getLocation() : "";
        return ClassHistoryVO.builder()
                .classKey(agg.key)
                .scheduleDate(first.getScheduleDate())
                .weekday(weekdayText(first.getScheduleDate()))
                .startTime(start)
                .endTime(end)
                .timeRange(timeRange)
                .venueId(first.getVenueId())
                .venueName(venueName)
                .venueLocation(venueLocation)
                .coachId(first.getCoachId())
                .coachName(coachName)
                .coachUsername(coach == null ? null : coach.getUsername())
                .studentCount(agg.students.size())
                .durationMinutes(durationMinutes(first.getStartTime(), first.getEndTime()))
                .matchedStudentCount(0)
                .coachMatched(false)
                .students(new ArrayList<>(agg.students.values()))
                .build();
    }

    private static String normalizeSearchType(String searchType) {
        if (searchType == null || searchType.trim().isEmpty()) {
            return "all";
        }
        String t = searchType.trim().toLowerCase(Locale.ROOT);
        if (!SEARCH_TYPES.contains(t)) {
            throw new BusinessException(400, "searchType 只能为 all、student、coach");
        }
        return t;
    }

    private static boolean matches(String keywordLower, String... fields) {
        for (String field : fields) {
            if (field != null && field.toLowerCase(Locale.ROOT).contains(keywordLower)) {
                return true;
            }
        }
        return false;
    }

    private static String timeText(LocalTime t) {
        return t == null ? "" : t.format(TIME_FMT);
    }

    private static String weekdayText(LocalDate date) {
        if (date == null) {
            return "";
        }
        DayOfWeek dow = date.getDayOfWeek();
        return WEEKDAYS[dow.getValue() - 1];
    }

    private static String displayName(SysUser user, Long id, String fallback) {
        if (user != null) {
            if (user.getNickname() != null && !user.getNickname().trim().isEmpty()) {
                return user.getNickname();
            }
            if (user.getUsername() != null && !user.getUsername().trim().isEmpty()) {
                return user.getUsername();
            }
        }
        return id == null ? fallback : fallback + id;
    }

    private static int durationMinutes(LocalTime start, LocalTime end) {
        if (start == null || end == null) {
            return 0;
        }
        return (int) Math.max(Duration.between(start, end).toMinutes(), 0L);
    }

    /** 一个班课的聚合中间态 */
    private static final class ClassAgg {
        private final String key;
        private final Booking first;
        private final Map<Long, ClassHistoryStudentVO> students = new LinkedHashMap<>();

        ClassAgg(String key, Booking first) {
            this.key = key;
            this.first = first;
        }

        void addStudent(Booking b, Map<Long, SysUser> userMap) {
            if (b.getStudentId() == null || students.containsKey(b.getStudentId())) {
                return;
            }
            SysUser stu = userMap.get(b.getStudentId());
            students.put(b.getStudentId(), ClassHistoryStudentVO.builder()
                    .studentId(b.getStudentId())
                    .studentName(displayName(stu, b.getStudentId(), "学生#"))
                    .username(stu == null ? null : stu.getUsername())
                    .matched(false)
                    .build());
        }
    }
}
