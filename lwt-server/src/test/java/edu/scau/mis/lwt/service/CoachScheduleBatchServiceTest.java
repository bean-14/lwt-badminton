package edu.scau.mis.lwt.service;

import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.mapper.BookingMapper;
import edu.scau.mis.lwt.mapper.CoachScheduleMapper;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.mapper.VenueMapper;
import edu.scau.mis.lwt.pojo.dto.ScheduleBatchDTO;
import edu.scau.mis.lwt.pojo.entity.CoachSchedule;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.pojo.entity.Venue;
import edu.scau.mis.lwt.pojo.vo.ScheduleBatchResultVO;
import edu.scau.mis.lwt.service.impl.CoachScheduleServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 教练端“重复添加时段”单元测试（Mockito + ReflectionTestUtils，不依赖数据库）。
 * 覆盖：day/week/month 天数与日期范围、每天 insert、冲突日期部分跳过、参数校验。
 */
class CoachScheduleBatchServiceTest {

    private static final long COACH_ID = 2L;
    private static final long VENUE_ID = 6L;

    private CoachScheduleMapper coachScheduleMapper;
    private SysUserMapper sysUserMapper;
    private VenueMapper venueMapper;
    private CoachScheduleServiceImpl service;

    @BeforeEach
    void setUp() {
        coachScheduleMapper = mock(CoachScheduleMapper.class);
        BookingMapper bookingMapper = mock(BookingMapper.class);
        sysUserMapper = mock(SysUserMapper.class);
        venueMapper = mock(VenueMapper.class);

        service = new CoachScheduleServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", coachScheduleMapper);
        ReflectionTestUtils.setField(service, "bookingMapper", bookingMapper);
        ReflectionTestUtils.setField(service, "sysUserMapper", sysUserMapper);
        ReflectionTestUtils.setField(service, "venueMapper", venueMapper);

        SysUser coach = new SysUser();
        coach.setId(COACH_ID);
        coach.setUsername("coach1");
        coach.setNickname("Coach Wang");
        coach.setUserType("coach");
        coach.setStatus(1);
        when(sysUserMapper.selectById(COACH_ID)).thenReturn(coach);

        Venue venue = new Venue();
        venue.setId(VENUE_ID);
        venue.setName("演示馆");
        venue.setStatus(1);
        when(venueMapper.selectById(VENUE_ID)).thenReturn(venue);

        when(coachScheduleMapper.insert(any(CoachSchedule.class))).thenReturn(1);
        when(coachScheduleMapper.selectCount(any())).thenReturn(0L);
    }

    private ScheduleBatchDTO dto(String range, String startDate) {
        ScheduleBatchDTO dto = new ScheduleBatchDTO();
        dto.setVenueId(VENUE_ID);
        dto.setStartDate(LocalDate.parse(startDate));
        dto.setStartTime(LocalTime.parse("20:00"));
        dto.setEndTime(LocalTime.parse("22:00"));
        dto.setRange(range);
        return dto;
    }

    private static String futureDate(int plusDays) {
        return LocalDate.now().plusDays(plusDays).toString();
    }

    @Test
    void dayRangeCreatesExactlyOneSchedule() {
        String start = futureDate(10);
        ScheduleBatchResultVO result = service.addSchedulesBatch(dto("day", start), COACH_ID);

        assertEquals("day", result.getRange());
        assertEquals(1, result.getDays());
        assertEquals(start, result.getStartDate().toString());
        assertEquals(start, result.getEndDate().toString());
        assertEquals(1, result.getRequested());
        assertEquals(1, result.getCreated());
        assertEquals(0, result.getSkipped());
        assertEquals(List.of(LocalDate.parse(start)), result.getCreatedDates());
        assertTrue(result.getSkippedDetails().isEmpty());
        assertEquals("演示馆", result.getVenueName());
        assertEquals(LocalTime.parse("20:00"), result.getStartTime());
        assertEquals(LocalTime.parse("22:00"), result.getEndTime());
        verify(coachScheduleMapper, times(1)).insert(any(CoachSchedule.class));
    }

    @Test
    void weekRangeCreatesSevenConsecutiveDays() {
        String start = futureDate(20);
        ScheduleBatchResultVO result = service.addSchedulesBatch(dto("week", start), COACH_ID);

        assertEquals("week", result.getRange());
        assertEquals(7, result.getDays());
        assertEquals(start, result.getStartDate().toString());
        assertEquals(LocalDate.parse(start).plusDays(6).toString(), result.getEndDate().toString());
        assertEquals(7, result.getRequested());
        assertEquals(7, result.getCreated());
        assertEquals(0, result.getSkipped());
        assertEquals(7, result.getCreatedDates().size());
        assertEquals(LocalDate.parse(start), result.getCreatedDates().get(0));
        assertEquals(LocalDate.parse(start).plusDays(6), result.getCreatedDates().get(6));
        verify(coachScheduleMapper, times(7)).insert(any(CoachSchedule.class));
    }

    @Test
    void monthRangeCreatesThirtyConsecutiveDays() {
        String start = futureDate(40);
        ScheduleBatchResultVO result = service.addSchedulesBatch(dto("month", start), COACH_ID);

        assertEquals("month", result.getRange());
        assertEquals(30, result.getDays());
        assertEquals(start, result.getStartDate().toString());
        assertEquals(LocalDate.parse(start).plusDays(29).toString(), result.getEndDate().toString());
        assertEquals(30, result.getRequested());
        assertEquals(30, result.getCreated());
        assertEquals(0, result.getSkipped());
        assertEquals(30, result.getCreatedDates().size());
        assertEquals(LocalDate.parse(start).plusDays(29), result.getCreatedDates().get(29));
        verify(coachScheduleMapper, times(30)).insert(any(CoachSchedule.class));
    }

    @Test
    void conflictOnSomeDaysIsSkippedWhileOtherDaysAreCreated() {
        // 第一次 selectCount=1（第一天与已有排课冲突），之后均为 0 → 第一天的教练冲突校验直接抛错；
        // 后续日期教练校验 0、场地校验 0，全部创建成功。
        when(coachScheduleMapper.selectCount(any())).thenReturn(1L, 0L);
        String start = futureDate(30);
        ScheduleBatchResultVO result = service.addSchedulesBatch(dto("week", start), COACH_ID);

        assertEquals(7, result.getRequested());
        assertEquals(6, result.getCreated());
        assertEquals(1, result.getSkipped());
        assertEquals(List.of(LocalDate.parse(start).plusDays(1), LocalDate.parse(start).plusDays(6)),
                List.of(result.getCreatedDates().get(0), result.getCreatedDates().get(5)));
        assertNotNull(result.getSkippedDetails());
        assertEquals(1, result.getSkippedDetails().size());
        assertEquals(LocalDate.parse(start), result.getSkippedDetails().get(0).getDate());
        assertTrue(result.getSkippedDetails().get(0).getReason().contains("排课冲突"));
        verify(coachScheduleMapper, times(6)).insert(any(CoachSchedule.class));
    }

    @Test
    void invalidRangeIsRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.addSchedulesBatch(dto("year", futureDate(3)), COACH_ID));
        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("day / week / month"));
        verify(coachScheduleMapper, never()).insert(any(CoachSchedule.class));
    }

    @Test
    void startDateBeforeTodayIsRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.addSchedulesBatch(dto("week", LocalDate.now().minusDays(1).toString()), COACH_ID));
        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("起始日期不能早于今天"));
        verify(coachScheduleMapper, never()).insert(any(CoachSchedule.class));
    }

    @Test
    void endTimeNotAfterStartTimeIsRejected() {
        ScheduleBatchDTO dto = dto("week", futureDate(3));
        dto.setStartTime(LocalTime.parse("22:00"));
        dto.setEndTime(LocalTime.parse("20:00"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.addSchedulesBatch(dto, COACH_ID));
        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("结束时间必须晚于开始时间"));
        verify(coachScheduleMapper, never()).insert(any(CoachSchedule.class));
    }

    @Test
    void disabledVenueIsRejected() {
        Venue disabled = new Venue();
        disabled.setId(VENUE_ID);
        disabled.setName("演示馆");
        disabled.setStatus(0);
        when(venueMapper.selectById(VENUE_ID)).thenReturn(disabled);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.addSchedulesBatch(dto("day", futureDate(3)), COACH_ID));
        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("场地不存在或已被禁用"));
        verify(coachScheduleMapper, never()).insert(any(CoachSchedule.class));
    }
}
