package edu.scau.mis.lwt.service;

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
import edu.scau.mis.lwt.slotclass.StudentGroup;
import edu.scau.mis.lwt.slotclass.StudentGroupMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 教练端“查看课程报名学生”单元测试（Mockito，不依赖数据库）。
 * 覆盖：报名先后排序 + 前五预览数据、状态口径、分组/手机号/课时信息、学生去重、归属校验、404。
 */
class CoachEnrollmentServiceTest {

    private static final long SCHEDULE_ID = 141L;
    private static final long COACH_ID = 2L;
    private static final long VENUE_ID = 6L;

    private CoachScheduleMapper coachScheduleMapper;
    private BookingMapper bookingMapper;
    private SysUserMapper sysUserMapper;
    private VenueMapper venueMapper;
    private StudentGroupMapper studentGroupMapper;
    private CoachEnrollmentService service;

    @BeforeEach
    void setUp() {
        coachScheduleMapper = mock(CoachScheduleMapper.class);
        bookingMapper = mock(BookingMapper.class);
        sysUserMapper = mock(SysUserMapper.class);
        venueMapper = mock(VenueMapper.class);
        studentGroupMapper = mock(StudentGroupMapper.class);
        service = new CoachEnrollmentService(coachScheduleMapper, bookingMapper,
                sysUserMapper, venueMapper, studentGroupMapper);

        CoachSchedule schedule = new CoachSchedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setCoachId(COACH_ID);
        schedule.setVenueId(VENUE_ID);
        schedule.setScheduleDate(LocalDate.parse("2027-01-04"));
        schedule.setStartTime(LocalTime.parse("09:00"));
        schedule.setEndTime(LocalTime.parse("11:00"));
        schedule.setStatus(1);
        when(coachScheduleMapper.selectById(SCHEDULE_ID)).thenReturn(schedule);

        SysUser coach = user(2L, "coach1", "Coach Wang", null, 0);
        Venue venue = new Venue();
        venue.setId(VENUE_ID);
        venue.setName("演示馆");
        when(sysUserMapper.selectById(COACH_ID)).thenReturn(coach);
        when(venueMapper.selectById(VENUE_ID)).thenReturn(venue);
        when(sysUserMapper.selectBatchIds(any())).thenReturn(List.of(
                user(10L, "student7", "赵大宝", null, 5),
                user(11L, "student8", "钱二宝", null, 5),
                user(12L, "student9", "孙三宝", null, 20),
                user(13L, "student3", "王小明", 3L, 7),
                user(14L, "student4", "李小红", 1L, 3),
                user(15L, "student5", "张小强", 2L, 3),
                user(16L, "student6", "刘小芳", 1L, 5),
                user(17L, "student10", "周小杰", null, 3),
                user(18L, "student11", "吴小丽", null, 2)
        ));
        StudentGroup g1 = group(1L, "初级组");
        StudentGroup g2 = group(2L, "中级组");
        StudentGroup g3 = group(3L, "高级组");
        when(studentGroupMapper.selectBatchIds(any())).thenReturn(List.of(g1, g2, g3));
    }

    private static SysUser user(long id, String username, String nickname, Long groupId, int hours) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername(username);
        u.setNickname(nickname);
        u.setPhone("1380000" + String.format("%04d", id));
        u.setGroupId(groupId);
        u.setRemainingHours(hours);
        u.setUserType("student");
        return u;
    }

    private static StudentGroup group(long id, String name) {
        StudentGroup g = new StudentGroup();
        g.setId(id);
        g.setName(name);
        return g;
    }

    private static Booking booking(long id, long studentId, String status, String createTime) {
        Booking b = new Booking();
        b.setId(id);
        b.setStudentId(studentId);
        b.setCoachId(COACH_ID);
        b.setVenueId(VENUE_ID);
        b.setScheduleDate(LocalDate.parse("2027-01-04"));
        b.setStartTime(LocalTime.parse("09:00"));
        b.setEndTime(LocalTime.parse("11:00"));
        b.setStatus(status);
        b.setCreateTime(createTime == null ? null : LocalDateTime.parse(createTime));
        return b;
    }

    @Test
    void rosterIsOrderedBySignupTimeAndExposesFirstFivePreviewData() {
        List<Booking> rows = new ArrayList<>(List.of(
                booking(101L, 10L, "pending", "2026-12-28T09:05:00"),
                booking(102L, 11L, "confirmed", "2026-12-28T09:01:00"),
                booking(103L, 12L, "pending", "2026-12-28T09:02:00"),
                booking(104L, 13L, "pending", "2026-12-28T09:00:00"),
                // 赵大宝（14）请假待审批：最早 09:03 报名，进入前五
                booking(105L, 14L, "leave_pending", "2026-12-28T09:03:00"),
                booking(106L, 15L, "completed", "2026-12-28T09:04:00"),
                // 不进入名单：已取消 / 已拒绝 / 教练未确认
                booking(107L, 16L, "cancelled", "2026-12-28T08:00:00"),
                booking(108L, 17L, "rejected", "2026-12-28T08:01:00"),
                booking(109L, 18L, "no_confirm", "2026-12-28T08:02:00")
        ));
        rows.get(4).setLeaveReason("发烧就医");
        rows.get(4).setLeaveTime(LocalDateTime.parse("2026-12-28T20:00:00"));
        when(bookingMapper.selectList(any())).thenReturn(rows);

        CoachScheduleStudentsVO result = service.getScheduleStudents(SCHEDULE_ID, COACH_ID);

        assertNotNull(result);
        assertEquals(6, result.getTotal());
        assertEquals(5, result.getActiveCount());
        assertEquals(3, result.getPendingCount());
        assertEquals(1, result.getConfirmedCount());
        assertEquals(1, result.getLeavePendingCount());
        assertEquals(1, result.getCompletedCount());
        assertEquals(6, result.getStudents().size());

        // 按报名时间升序：王小明(13) -> 钱二宝(11) -> 孙三宝(12) -> 李小红(14) -> 张小强(15) -> 赵大宝(10)
        // 前 5 条即 hover 预览；第 6 条（赵大宝）只在详情页展示（省略号提示后有更多人）
        List<Long> order = result.getStudents().stream().map(CoachEnrollmentStudentVO::getStudentId).toList();
        assertEquals(List.of(13L, 11L, 12L, 14L, 15L, 10L), order);
        assertEquals(List.of(13L, 11L, 12L, 14L, 15L),
                result.getStudents().stream().limit(5).map(CoachEnrollmentStudentVO::getStudentId).toList());
        assertEquals(List.of("王小明", "钱二宝", "孙三宝", "李小红", "张小强"),
                result.getStudents().stream().limit(5).map(CoachEnrollmentStudentVO::getNickname).toList());

        CoachEnrollmentStudentVO first = result.getStudents().get(0);
        assertEquals(104L, first.getBookingId());
        assertEquals("student3", first.getUsername());
        assertEquals("王小明", first.getNickname());
        assertEquals("13800000013", first.getPhone());
        assertEquals(3L, first.getGroupId());
        assertEquals("高级组", first.getGroupName());
        assertEquals(7, first.getRemainingHours());
        assertEquals("pending", first.getStatus());
        assertEquals(LocalDateTime.parse("2026-12-28T09:00:00"), first.getCreateTime());

        CoachEnrollmentStudentVO leave = result.getStudents().get(3);
        assertEquals("leave_pending", leave.getStatus());
        assertEquals("发烧就医", leave.getLeaveReason());
        assertEquals("初级组", leave.getGroupName());

        CoachEnrollmentStudentVO noGroup = result.getStudents().get(1);
        assertEquals("钱二宝", noGroup.getNickname());
        assertEquals(null, noGroup.getGroupName());
        assertEquals(null, noGroup.getGroupId());

        // 课程摘要与“已约 N 人”口径一致（当前有效报名人数，不含已完成）
        assertNotNull(result.getSchedule());
        assertEquals(SCHEDULE_ID, result.getSchedule().getId());
        assertEquals("Coach Wang", result.getSchedule().getCoachName());
        assertEquals("演示馆", result.getSchedule().getVenueName());
        assertEquals(5, result.getSchedule().getBookedCount());
        assertEquals(LocalDate.parse("2027-01-04"), result.getSchedule().getScheduleDate());
    }

    @Test
    void sameStudentWithMultipleRosterBookingsIsDeduplicatedKeepingEarliest() {
        List<Booking> rows = new ArrayList<>(List.of(
                booking(201L, 13L, "pending", "2026-12-28T09:00:00"),
                booking(202L, 13L, "completed", "2026-12-28T09:10:00"),
                booking(203L, 14L, "confirmed", "2026-12-28T09:05:00")
        ));
        when(bookingMapper.selectList(any())).thenReturn(rows);

        CoachScheduleStudentsVO result = service.getScheduleStudents(SCHEDULE_ID, COACH_ID);

        assertEquals(2, result.getTotal());
        assertEquals(2, result.getActiveCount());
        assertEquals(2, result.getStudents().size());
        CoachEnrollmentStudentVO first = result.getStudents().get(0);
        assertEquals(13L, first.getStudentId());
        assertEquals(201L, first.getBookingId());
        assertEquals("pending", first.getStatus());
        assertEquals(0, result.getCompletedCount());
    }

    @Test
    void emptyRosterReturnsZeroCountsAndEmptyList() {
        when(bookingMapper.selectList(any())).thenReturn(List.of());

        CoachScheduleStudentsVO result = service.getScheduleStudents(SCHEDULE_ID, COACH_ID);

        assertEquals(0, result.getTotal());
        assertEquals(0, result.getActiveCount());
        assertEquals(0, result.getSchedule().getBookedCount());
        assertNotNull(result.getStudents());
        assertTrue(result.getStudents().isEmpty());
    }

    @Test
    void otherCoachCannotViewScheduleStudents() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getScheduleStudents(SCHEDULE_ID, 7L));
        assertEquals(403, ex.getCode());
        assertTrue(ex.getMessage().contains("无权"));
    }

    @Test
    void missingScheduleReturns404() {
        when(coachScheduleMapper.selectById(99999L)).thenReturn(null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getScheduleStudents(99999L, COACH_ID));
        assertEquals(404, ex.getCode());
        assertTrue(ex.getMessage().contains("排课不存在"));
    }
}
