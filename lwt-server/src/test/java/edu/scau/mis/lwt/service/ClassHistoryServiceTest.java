package edu.scau.mis.lwt.service;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 管理端上课历史（按班课聚合 + 学生/教练搜索）单元测试；不依赖数据库。
 */
class ClassHistoryServiceTest {

    private BookingMapper bookingMapper;
    private SysUserMapper sysUserMapper;
    private VenueMapper venueMapper;
    private ClassHistoryService service;

    private List<Booking> completed;
    private List<SysUser> users;
    private List<Venue> venues;

    @BeforeEach
    void setUp() {
        bookingMapper = mock(BookingMapper.class);
        sysUserMapper = mock(SysUserMapper.class);
        venueMapper = mock(VenueMapper.class);
        completed = new ArrayList<>(List.of(
                booking(1L, 10L, 2L, 1L, "2026-09-06", "01:00", "03:00"),
                booking(2L, 11L, 2L, 1L, "2026-09-06", "01:00", "03:00"),
                booking(3L, 12L, 3L, 1L, "2026-09-07", "01:00", "03:00"),
                booking(4L, 13L, 4L, 2L, "2026-12-28", "00:00", "23:59")
        ));
        users = List.of(
                user(10L, "wangxm", "王小明"), user(11L, "lixh", "李小红"),
                user(12L, "zhaodb", "赵大宝"), user(13L, "teststudent", "teststudent"),
                user(2L, "huang", "黄教练"), user(3L, "lin", "林教练"), user(4L, "testcoach", "testcoach")
        );
        venues = List.of(
                venue(1L, "演示馆", "A栋1楼"), venue(2L, "流星雨", "B栋2楼")
        );
        when(bookingMapper.selectList(any())).thenReturn(completed);
        when(sysUserMapper.selectBatchIds(any())).thenReturn(users);
        when(venueMapper.selectBatchIds(any())).thenReturn(venues);
        service = new ClassHistoryService(bookingMapper, sysUserMapper, venueMapper);
    }

    private static Booking booking(long id, long studentId, long coachId, long venueId,
                                   String date, String start, String end) {
        Booking b = new Booking();
        b.setId(id);
        b.setStudentId(studentId);
        b.setCoachId(coachId);
        b.setVenueId(venueId);
        b.setScheduleDate(LocalDate.parse(date));
        b.setStartTime(LocalTime.parse(start));
        b.setEndTime(LocalTime.parse(end));
        b.setStatus("completed");
        return b;
    }

    private static SysUser user(long id, String username, String nickname) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername(username);
        u.setNickname(nickname);
        u.setStatus(1);
        return u;
    }

    private static Venue venue(long id, String name, String location) {
        Venue v = new Venue();
        v.setId(id);
        v.setName(name);
        v.setLocation(location);
        v.setStatus(1);
        return v;
    }

    @Test
    void groupsByClassNewestFirstAndKeepsFullRoster() {
        PageHelper<ClassHistoryVO> page = service.list(null, null, null, null, 1, 10);
        assertEquals(3, page.getTotal());
        assertEquals(3, page.getList().size());
        assertEquals(1, page.getPages()); // 3 个班课，每页 10 条 → 1 页

        ClassHistoryVO latest = page.getList().get(0);
        assertEquals(LocalDate.of(2026, 12, 28), latest.getScheduleDate());
        assertEquals("周一", latest.getWeekday());
        assertEquals("00:00-23:59", latest.getTimeRange());
        assertEquals(1439, latest.getDurationMinutes());
        assertEquals("流星雨", latest.getVenueName());
        assertEquals("B栋2楼", latest.getVenueLocation());
        assertEquals("testcoach", latest.getCoachName());
        assertEquals(1, latest.getStudentCount());
        assertEquals("teststudent", latest.getStudents().get(0).getStudentName());

        ClassHistoryVO sep7 = page.getList().get(1);
        assertEquals(LocalDate.of(2026, 9, 7), sep7.getScheduleDate());
        assertEquals("林教练", sep7.getCoachName());
        assertEquals(1, sep7.getStudentCount());

        ClassHistoryVO sep6 = page.getList().get(2);
        assertEquals(LocalDate.of(2026, 9, 6), sep6.getScheduleDate());
        assertEquals("周日", sep6.getWeekday());
        assertEquals("01:00-03:00", sep6.getTimeRange());
        assertEquals(120, sep6.getDurationMinutes());
        assertEquals("演示馆", sep6.getVenueName());
        assertEquals("黄教练", sep6.getCoachName());
        assertEquals(2, sep6.getStudentCount());
        assertEquals(List.of("王小明", "李小红"), sep6.getStudents().stream().map(ClassHistoryStudentVO::getStudentName).toList());
        assertFalse(sep6.getCoachMatched());
        assertEquals(0, sep6.getMatchedStudentCount());
        assertTrue(sep6.getStudents().stream().noneMatch(ClassHistoryStudentVO::getMatched));
    }

    @Test
    void studentSearchMatchesClassesButKeepsFullRosterAndFlagsMatchedStudents() {
        PageHelper<ClassHistoryVO> page = service.list(" 王小明 ", "all", null, null, 1, 10);
        assertEquals(1, page.getTotal());
        ClassHistoryVO item = page.getList().get(0);
        assertEquals(LocalDate.of(2026, 9, 6), item.getScheduleDate());
        assertEquals(2, item.getStudentCount(), "按学生搜索仍展示整班名单");
        assertEquals(1, item.getMatchedStudentCount());
        assertFalse(item.getCoachMatched());
        Map<String, Boolean> matched = item.getStudents().stream()
                .collect(Collectors.toMap(ClassHistoryStudentVO::getStudentName, ClassHistoryStudentVO::getMatched));
        assertTrue(matched.get("王小明"));
        assertFalse(matched.get("李小红"));

        // 限定只搜学生时，教练关键词不应命中
        assertEquals(0L, service.list("黄教练", "student", null, null, 1, 10).getTotal());
    }

    @Test
    void coachSearchSupportsScopeAndUsernameCaseInsensitive() {
        PageHelper<ClassHistoryVO> byName = service.list("林教练", "coach", null, null, 1, 10);
        assertEquals(1, byName.getTotal());
        assertEquals("林教练", byName.getList().get(0).getCoachName());
        assertTrue(byName.getList().get(0).getCoachMatched());
        assertEquals(0, byName.getList().get(0).getMatchedStudentCount());
        assertEquals("赵大宝", byName.getList().get(0).getStudents().get(0).getStudentName());

        // 按用户名（不区分大小写）搜索教练
        PageHelper<ClassHistoryVO> byUsername = service.list("HUANG", "coach", null, null, 1, 10);
        assertEquals(1, byUsername.getTotal());
        assertEquals("黄教练", byUsername.getList().get(0).getCoachName());
        assertTrue(byUsername.getList().get(0).getCoachMatched());

        // 限定只搜教练时，学生关键词不应命中；all 模式则任一命中即可
        assertEquals(0L, service.list("王小明", "coach", null, null, 1, 10).getTotal());
        assertEquals(1L, service.list("王小明", "all", null, null, 1, 10).getTotal());
    }

    @Test
    void paginatesByClassNotByBookingAndOutOfRangeIsEmpty() {
        PageHelper<ClassHistoryVO> p1 = service.list(null, "all", null, null, 1, 1);
        assertEquals(3, p1.getTotal());
        assertEquals(1, p1.getList().size());
        assertEquals(LocalDate.of(2026, 12, 28), p1.getList().get(0).getScheduleDate());

        PageHelper<ClassHistoryVO> p2 = service.list(null, "all", null, null, 2, 1);
        assertEquals(3, p2.getTotal());
        assertEquals(1, p2.getList().size());
        assertEquals(LocalDate.of(2026, 9, 7), p2.getList().get(0).getScheduleDate());

        PageHelper<ClassHistoryVO> p4 = service.list(null, "all", null, null, 4, 1);
        assertEquals(3, p4.getTotal());
        assertTrue(p4.getList().isEmpty());
    }

    @Test
    void dateRangeFiltersByScheduleDate() {
        // mapper 被 mock，不会真正执行 wrapper 的日期条件；这里按 SQL 预期返回过滤后的记录
        when(bookingMapper.selectList(any())).thenReturn(completed.stream()
                .filter(b -> !b.getScheduleDate().isBefore(LocalDate.of(2026, 9, 1))
                        && !b.getScheduleDate().isAfter(LocalDate.of(2026, 9, 30)))
                .toList());
        PageHelper<ClassHistoryVO> sep = service.list(null, "all",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30), 1, 10);
        assertEquals(2, sep.getTotal());
        assertEquals(LocalDate.of(2026, 9, 7), sep.getList().get(0).getScheduleDate());
        assertEquals(LocalDate.of(2026, 9, 6), sep.getList().get(1).getScheduleDate());

        when(bookingMapper.selectList(any())).thenReturn(completed.stream()
                .filter(b -> !b.getScheduleDate().isBefore(LocalDate.of(2026, 12, 1)))
                .toList());
        PageHelper<ClassHistoryVO> dec = service.list(null, "all",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), 1, 10);
        assertEquals(1, dec.getTotal());
        assertEquals("流星雨", dec.getList().get(0).getVenueName());
    }

    @Test
    void rejectsInvalidSearchTypeAndDateRange() {
        BusinessException badType = assertThrows(BusinessException.class,
                () -> service.list(null, "year", null, null, 1, 10));
        assertEquals(400, badType.getCode());
        assertTrue(badType.getMessage().contains("searchType"));

        BusinessException badRange = assertThrows(BusinessException.class,
                () -> service.list(null, "all", LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 1), 1, 10));
        assertEquals(400, badRange.getCode());
        assertEquals("开始日期不能晚于结束日期", badRange.getMessage());
    }

    @Test
    void noCompletedBookingsReturnsEmptyPage() {
        when(bookingMapper.selectList(any())).thenReturn(List.of());
        PageHelper<ClassHistoryVO> page = service.list("王小明", "all", null, null, 1, 10);
        assertNotNull(page.getList());
        assertTrue(page.getList().isEmpty());
        assertEquals(0L, page.getTotal());
    }
}
