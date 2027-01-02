package edu.scau.mis.lwt.service;

import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.mapper.BookingMapper;
import edu.scau.mis.lwt.mapper.CourseCommentMapper;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.mapper.VenueMapper;
import edu.scau.mis.lwt.pojo.dto.CourseCommentDTO;
import edu.scau.mis.lwt.pojo.entity.Booking;
import edu.scau.mis.lwt.pojo.entity.CourseComment;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.pojo.entity.Venue;
import edu.scau.mis.lwt.pojo.vo.CoachCommentSummaryVO;
import edu.scau.mis.lwt.pojo.vo.CoachCommentTaskVO;
import edu.scau.mis.lwt.pojo.vo.CourseCommentVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 教练课后评语单元测试（Mockito，不依赖数据库/Spring）。
 * 覆盖：撰写（create）/ 修改（update）、仅已完成可写、教练归属 403、404、
 * 评语/评分/标签校验、任务列表筛选/搜索/分页、汇总统计、学生端只返回自己的已完成评语、撤回与归属校验。
 */
class CourseCommentServiceTest {

    private static final long COACH_ID = 2L;
    private static final long OTHER_COACH_ID = 7L;
    private static final long STUDENT_ID = 9L;
    private static final long OTHER_STUDENT_ID = 10L;
    private static final long BOOKING_ID = 57L;
    private static final long VENUE_ID = 6L;

    private BookingMapper bookingMapper;
    private CourseCommentMapper courseCommentMapper;
    private SysUserMapper sysUserMapper;
    private VenueMapper venueMapper;
    private CourseCommentService service;
    private List<SysUser> allUsers;

    @BeforeEach
    void setUp() {
        bookingMapper = mock(BookingMapper.class);
        courseCommentMapper = mock(CourseCommentMapper.class);
        sysUserMapper = mock(SysUserMapper.class);
        venueMapper = mock(VenueMapper.class);
        service = new CourseCommentService(bookingMapper, courseCommentMapper, sysUserMapper, venueMapper);

        allUsers = List.of(
                user(2L, "coach1", "Coach Wang"),
                user(7L, "coach4", "黄教练"),
                user(8L, "coach5", "林教练"),
                user(9L, "student3", "王小明"),
                user(10L, "student4", "李小红"),
                user(12L, "student6", "刘小芳"),
                user(18L, "student12", "郑小天"),
                user(4L, "student1", "Student Zhang")
        );
        when(sysUserMapper.selectBatchIds(anyCollection())).thenReturn(allUsers);
        when(venueMapper.selectBatchIds(anyCollection())).thenReturn(List.of(
                venue(6L, "演示馆"), venue(7L, "练习场B"), venue(8L, "流星雨")
        ));
    }

    // ==================== 构造辅助 ====================

    private SysUser user(long id, String username, String nickname) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername(username);
        u.setNickname(nickname);
        u.setUserType(id == 2L || id == 7L || id == 8L ? "coach" : "student");
        u.setStatus(1);
        return u;
    }

    private Venue venue(long id, String name) {
        Venue v = new Venue();
        v.setId(id);
        v.setName(name);
        v.setStatus(1);
        return v;
    }

    private Booking booking(long id, long coachId, long studentId, String status,
                            String date, String start, String end) {
        Booking b = new Booking();
        b.setId(id);
        b.setCoachId(coachId);
        b.setStudentId(studentId);
        b.setVenueId(VENUE_ID);
        b.setScheduleDate(LocalDate.parse(date));
        b.setStartTime(LocalTime.parse(start));
        b.setEndTime(LocalTime.parse(end));
        b.setStatus(status);
        return b;
    }

    private CourseComment comment(long id, long bookingId, long coachId, long studentId,
                                  Integer rating, String content, String tags) {
        CourseComment c = new CourseComment();
        c.setId(id);
        c.setBookingId(bookingId);
        c.setCoachId(coachId);
        c.setStudentId(studentId);
        c.setRating(rating);
        c.setContent(content);
        c.setTags(tags);
        c.setCreateTime(LocalDateTime.of(2026, 12, 26, 17, 25));
        c.setUpdateTime(LocalDateTime.of(2026, 12, 26, 17, 25));
        return c;
    }

    private CourseCommentDTO dto(Long bookingId, String content, Integer rating, List<String> tags) {
        CourseCommentDTO dto = new CourseCommentDTO();
        dto.setBookingId(bookingId);
        dto.setContent(content);
        dto.setRating(rating);
        dto.setTags(tags);
        return dto;
    }

    private CoachCommentTaskVO pendingTaskByStudent(PageHelper<CoachCommentTaskVO> page, String name) {
        return page.getList().stream().filter(t -> name.equals(t.getStudentName())).findFirst().orElse(null);
    }

    // ==================== 撰写 / 修改 ====================

    @Test
    void saveCommentCreatesNewCommentForOwnCompletedBooking() {
        Booking booking = booking(BOOKING_ID, COACH_ID, STUDENT_ID, "completed", "2026-12-26", "15:00", "17:00");
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(booking);
        when(courseCommentMapper.selectOne(any())).thenReturn(null);
        when(courseCommentMapper.insert(any(CourseComment.class))).thenAnswer(inv -> {
            CourseComment c = inv.getArgument(0);
            c.setId(101L);
            return 1;
        });

        CourseCommentVO vo = service.saveComment(COACH_ID,
                dto(BOOKING_ID, "  小明今天反手高远球进步明显！  ", 5, List.of("技术动作", " 进步明显 ", "技术动作")));

        assertEquals(101L, vo.getId());
        assertEquals(BOOKING_ID, vo.getBookingId());
        assertEquals("小明今天反手高远球进步明显！", vo.getContent());
        assertEquals(5, vo.getRating());
        assertEquals(List.of("技术动作", "进步明显"), vo.getTags());
        assertEquals("Coach Wang", vo.getCoachName());
        assertEquals("王小明", vo.getStudentName());
        assertEquals("演示馆", vo.getVenueName());
        assertEquals(LocalDate.parse("2026-12-26"), vo.getScheduleDate());
        assertNotNull(vo.getUpdateTime());
        verify(courseCommentMapper, times(1)).insert(any(CourseComment.class));
        verify(courseCommentMapper, never()).updateById(any(CourseComment.class));
    }

    @Test
    void saveCommentUpdatesExistingCommentAndKeepsCreateTime() {
        Booking booking = booking(BOOKING_ID, COACH_ID, STUDENT_ID, "completed", "2026-12-26", "15:00", "17:00");
        CourseComment existing = comment(77L, BOOKING_ID, COACH_ID, STUDENT_ID, 4, "旧评语", "技术动作");
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(booking);
        when(courseCommentMapper.selectOne(any())).thenReturn(existing);
        when(courseCommentMapper.update(any(), any())).thenReturn(1);

        CourseCommentVO vo = service.saveComment(COACH_ID,
                dto(BOOKING_ID, "修改后的评语：继续保持！", 5, List.of("进步明显", "课堂专注")));

        assertEquals(77L, vo.getId());
        assertEquals("修改后的评语：继续保持！", vo.getContent());
        assertEquals(5, vo.getRating());
        assertEquals(List.of("进步明显", "课堂专注"), vo.getTags());
        assertEquals(LocalDateTime.of(2026, 12, 26, 17, 25), vo.getCreateTime());
        assertTrue(vo.getUpdateTime().isAfter(LocalDateTime.of(2026, 12, 26, 17, 25)));
        verify(courseCommentMapper, times(1)).update(any(), any());
        verify(courseCommentMapper, never()).insert(any(CourseComment.class));
    }

    @Test
    void saveCommentRejectsBookingThatIsNotCompleted() {
        Booking pending = booking(BOOKING_ID, COACH_ID, STUDENT_ID, "pending", "2027-01-04", "09:00", "11:00");
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(pending);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.saveComment(COACH_ID, dto(BOOKING_ID, "还没有上课", 5, null)));
        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("仅已完成课程可撰写评语"));
        verify(courseCommentMapper, never()).insert(any(CourseComment.class));
        verify(courseCommentMapper, never()).update(any(), any());
    }

    @Test
    void saveCommentRejectsOtherCoachsBooking() {
        Booking other = booking(BOOKING_ID, OTHER_COACH_ID, 4L, "completed", "2026-12-21", "18:00", "19:30");
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(other);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.saveComment(COACH_ID, dto(BOOKING_ID, "越权写评语", 5, null)));
        assertEquals(403, ex.getCode());
        assertTrue(ex.getMessage().contains("无权评价该课程"));
        verify(courseCommentMapper, never()).insert(any(CourseComment.class));
    }

    @Test
    void saveCommentRejectsMissingBooking() {
        when(bookingMapper.selectById(999999L)).thenReturn(null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.saveComment(COACH_ID, dto(999999L, "预约不存在", 5, null)));
        assertEquals(404, ex.getCode());
        assertTrue(ex.getMessage().contains("预约不存在"));
    }

    @Test
    void saveCommentValidatesContentRatingAndTags() {
        // 空/纯空白内容
        BusinessException blank = assertThrows(BusinessException.class,
                () -> service.saveComment(COACH_ID, dto(BOOKING_ID, "   ", 5, null)));
        assertEquals(400, blank.getCode());
        assertTrue(blank.getMessage().contains("评语内容不能为空"));

        // 超过 500 字
        String tooLong = "好".repeat(501);
        BusinessException longEx = assertThrows(BusinessException.class,
                () -> service.saveComment(COACH_ID, dto(BOOKING_ID, tooLong, 5, null)));
        assertEquals(400, longEx.getCode());
        assertTrue(longEx.getMessage().contains("不能超过 500 字"));

        // 评分越界
        BusinessException badRating = assertThrows(BusinessException.class,
                () -> service.saveComment(COACH_ID, dto(BOOKING_ID, "正常评语", 6, null)));
        assertEquals(400, badRating.getCode());
        assertTrue(badRating.getMessage().contains("1~5"));

        // 标签超过 5 个
        BusinessException tooManyTags = assertThrows(BusinessException.class,
                () -> service.saveComment(COACH_ID, dto(BOOKING_ID, "正常评语", 5,
                        List.of("a", "b", "c", "d", "e", "f"))));
        assertEquals(400, tooManyTags.getCode());
        assertTrue(tooManyTags.getMessage().contains("最多选择 5 个标签"));

        // 单个标签超过 12 字
        BusinessException longTag = assertThrows(BusinessException.class,
                () -> service.saveComment(COACH_ID, dto(BOOKING_ID, "正常评语", 5,
                        List.of("这是一个超过十二个字的标签内容"))));
        assertEquals(400, longTag.getCode());
        assertTrue(longTag.getMessage().contains("单个标签不能超过 12 个字"));

        // 缺少 bookingId
        BusinessException noBooking = assertThrows(BusinessException.class,
                () -> service.saveComment(COACH_ID, dto(null, "正常评语", 5, null)));
        assertEquals(400, noBooking.getCode());

        verify(courseCommentMapper, never()).insert(any(CourseComment.class));
        verify(courseCommentMapper, never()).update(any(), any());
    }

    // ==================== 教练任务列表 / 汇总 ====================

    private void stubCoachTasks() {
        List<Booking> bookings = List.of(
                booking(57L, COACH_ID, 9L, "completed", "2026-12-26", "15:00", "17:00"),   // 王小明（已写）
                booking(56L, COACH_ID, 12L, "completed", "2026-12-26", "15:00", "17:00"),  // 刘小芳（已写）
                booking(55L, COACH_ID, 18L, "completed", "2026-12-26", "15:00", "17:00"),  // 郑小天（待写）
                booking(29L, COACH_ID, 18L, "completed", "2026-10-18", "14:00", "15:30"),  // 郑小天（待写）
                booking(28L, COACH_ID, 18L, "completed", "2026-10-18", "14:00", "15:30")   // 郑小天（待写）
        );
        when(bookingMapper.selectList(any())).thenReturn(bookings);
        when(courseCommentMapper.selectList(any())).thenReturn(new ArrayList<>(List.of(
                comment(1L, 57L, COACH_ID, 9L, 5, "王小明评语", "技术动作,进步明显,课堂专注"),
                comment(2L, 56L, COACH_ID, 12L, 4, "刘小芳评语", "体能耐力,课堂态度,需加强")
        )));
    }

    @Test
    void coachTasksReturnsPendingFirstThenDoneWithCommentPayload() {
        stubCoachTasks();
        PageHelper<CoachCommentTaskVO> page = service.getCoachTasks(COACH_ID, "all", null, 1, 10);

        assertEquals(5L, page.getTotal());
        assertEquals(5, page.getList().size());
        // 待写在前：3 条（55 12-26、29 10-18、28 10-18）
        for (int i = 0; i < 3; i++) {
            assertNull(page.getList().get(i).getComment());
        }
        // 已写组同日期同开始时间：按 bookingId 升序 → 56 刘小芳、57 王小明
        assertEquals("刘小芳", page.getList().get(3).getStudentName());
        assertEquals("王小明", page.getList().get(4).getStudentName());
        CoachCommentTaskVO wang = pendingTaskByStudent(page, "王小明");
        assertNotNull(wang);
        assertEquals("王小明评语", wang.getComment().getContent());
        assertEquals(5, wang.getComment().getRating());
        assertEquals(List.of("技术动作", "进步明显", "课堂专注"), wang.getComment().getTags());
        assertEquals("演示馆", wang.getVenueName());
        assertEquals("student3", wang.getStudentUsername());
    }

    @Test
    void coachTasksFilterByPendingDoneKeywordAndPagination() {
        stubCoachTasks();
        PageHelper<CoachCommentTaskVO> pending = service.getCoachTasks(COACH_ID, "pending", null, 1, 10);
        assertEquals(3L, pending.getTotal());
        assertTrue(pending.getList().stream().allMatch(t -> t.getComment() == null));

        PageHelper<CoachCommentTaskVO> done = service.getCoachTasks(COACH_ID, "done", null, 1, 10);
        assertEquals(2L, done.getTotal());
        assertTrue(done.getList().stream().allMatch(t -> t.getComment() != null));

        PageHelper<CoachCommentTaskVO> byName = service.getCoachTasks(COACH_ID, "all", "王小明", 1, 10);
        assertEquals(1L, byName.getTotal());
        assertEquals(57L, byName.getList().get(0).getBookingId());

        PageHelper<CoachCommentTaskVO> byUsername = service.getCoachTasks(COACH_ID, "all", "student12", 1, 10);
        assertEquals(3L, byUsername.getTotal());
        assertEquals("郑小天", byUsername.getList().get(0).getStudentName());

        PageHelper<CoachCommentTaskVO> paged = service.getCoachTasks(COACH_ID, "all", null, 2, 2);
        assertEquals(5L, paged.getTotal());
        assertEquals(2, paged.getList().size());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getCoachTasks(COACH_ID, "unknown", null, 1, 10));
        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("all / pending / done"));
    }

    @Test
    void coachSummaryCountsCompletedWrittenPendingAndAverageRating() {
        stubCoachTasks();
        CoachCommentSummaryVO summary = service.getCoachSummary(COACH_ID);
        assertEquals(5, summary.getTotal());
        assertEquals(2, summary.getCommented());
        assertEquals(3, summary.getPending());
        assertEquals(2, summary.getRatedCount());
        assertEquals(4.5, summary.getAverageRating());
    }

    @Test
    void coachSummaryWithoutRatingsHasNullAverage() {
        Booking b = booking(57L, COACH_ID, 9L, "completed", "2026-12-26", "15:00", "17:00");
        when(bookingMapper.selectList(any())).thenReturn(List.of(b));
        when(courseCommentMapper.selectList(any())).thenReturn(List.of(
                comment(1L, 57L, COACH_ID, 9L, null, "只写文字没评分", null)
        ));
        CoachCommentSummaryVO summary = service.getCoachSummary(COACH_ID);
        assertEquals(1, summary.getTotal());
        assertEquals(1, summary.getCommented());
        assertEquals(0, summary.getPending());
        assertEquals(0, summary.getRatedCount());
        assertNull(summary.getAverageRating());
    }

    // ==================== 学生端 ====================

    @Test
    void studentCommentsOnlyReturnOwnCompletedCommentsWithLessonInfo() {
        Booking ownOld = booking(73L, 8L, 4L, "completed", "2026-12-27", "10:00", "11:00");
        ownOld.setVenueId(7L); // 练习场B
        Booking ownPending = booking(81L, 7L, 4L, "confirmed", "2027-01-07", "09:00", "11:00");
        Booking otherStudent = booking(57L, COACH_ID, STUDENT_ID, "completed", "2026-12-26", "15:00", "17:00");
        when(courseCommentMapper.selectList(any())).thenReturn(List.of(
                comment(4L, 73L, 8L, 4L, 5, "林教练评语", "技术动作,体能耐力,进步明显"),
                comment(9L, 81L, 7L, 4L, 3, "未完成不应出现", null),
                comment(1L, 57L, COACH_ID, STUDENT_ID, 5, "别人的评语", "技术动作")
        ));
        when(bookingMapper.selectBatchIds(anyCollection())).thenReturn(List.of(ownOld, ownPending, otherStudent));

        PageHelper<CourseCommentVO> page = service.getStudentComments(4L, 1, 10);

        assertEquals(1L, page.getTotal());
        CourseCommentVO vo = page.getList().get(0);
        assertEquals(73L, vo.getBookingId());
        assertEquals("林教练评语", vo.getContent());
        assertEquals(5, vo.getRating());
        assertEquals("林教练", vo.getCoachName());
        assertEquals("Student Zhang", vo.getStudentName());
        assertEquals("练习场B", vo.getVenueName());
        assertEquals(LocalDate.parse("2026-12-27"), vo.getScheduleDate());
        assertEquals(List.of("技术动作", "体能耐力", "进步明显"), vo.getTags());
    }

    @Test
    void studentCommentsReturnEmptyPageWhenNoComments() {
        when(courseCommentMapper.selectList(any())).thenReturn(new ArrayList<>());
        PageHelper<CourseCommentVO> page = service.getStudentComments(OTHER_STUDENT_ID, 1, 10);
        assertEquals(0L, page.getTotal());
        assertTrue(page.getList().isEmpty());
    }

    // ==================== 撤回 ====================

    @Test
    void deleteCommentChecksOwnershipAndIsIdempotent() {
        Booking own = booking(55L, COACH_ID, 18L, "completed", "2026-12-26", "15:00", "17:00");
        when(bookingMapper.selectById(55L)).thenReturn(own);
        when(courseCommentMapper.delete(any())).thenReturn(1);

        service.deleteComment(COACH_ID, 55L);
        verify(courseCommentMapper, times(1)).delete(any());

        // 即使数据库里已没有评语（delete 返回 0），也视为成功（幂等）
        when(courseCommentMapper.delete(any())).thenReturn(0);
        service.deleteComment(COACH_ID, 55L);

        Booking other = booking(56L, OTHER_COACH_ID, 12L, "completed", "2026-12-26", "15:00", "17:00");
        when(bookingMapper.selectById(56L)).thenReturn(other);
        BusinessException forbidden = assertThrows(BusinessException.class,
                () -> service.deleteComment(COACH_ID, 56L));
        assertEquals(403, forbidden.getCode());
        assertTrue(forbidden.getMessage().contains("无权撤回该评语"));

        when(bookingMapper.selectById(999999L)).thenReturn(null);
        BusinessException missing = assertThrows(BusinessException.class,
                () -> service.deleteComment(COACH_ID, 999999L));
        assertEquals(404, missing.getCode());
    }

    @Test
    void splitTagsTrimsDeduplicatesAndKeepsOrder() {
        assertEquals(List.of("技术动作", "进步明显"), CourseCommentService.splitTags(" 技术动作, 进步明显 ,技术动作, "));
        assertTrue(CourseCommentService.splitTags(null).isEmpty());
        assertTrue(CourseCommentService.splitTags("  ").isEmpty());
    }
}
