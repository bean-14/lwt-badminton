package edu.scau.mis.lwt.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.mapper.BookingMapper;
import edu.scau.mis.lwt.mapper.CoachScheduleMapper;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.mapper.VenueMapper;
import edu.scau.mis.lwt.pojo.dto.ScheduleDTO;
import edu.scau.mis.lwt.pojo.entity.Booking;
import edu.scau.mis.lwt.pojo.entity.CoachSchedule;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.pojo.entity.Venue;
import edu.scau.mis.lwt.pojo.vo.ScheduleVO;
import edu.scau.mis.lwt.service.CoachScheduleService;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 教练排课服务实现
 * <p>
 * 业务模型：一个教练可以在同一时段对 N 个学生授课（同一排课可被多人预约），
 * 因此排课冲突按“同一教练任意场地时间重叠”与“同一场地任意教练时间重叠”两个维度校验。
 * 预约冲突（学生同一时间只能有一节有效课程）在 BookingServiceImpl 中校验。
 */
@Service
public class CoachScheduleServiceImpl extends ServiceImpl<CoachScheduleMapper, CoachSchedule> implements CoachScheduleService {

    @Autowired
    private BookingMapper bookingMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private VenueMapper venueMapper;

    /**
     * 添加排课表
     */
    @Override
    public void addSchedule(ScheduleDTO scheduleDTO) {
        validateScheduleDTO(scheduleDTO);

        // 校验教练与场地有效性
        SysUser coach = sysUserMapper.selectById(scheduleDTO.getCoachId());
        if (coach == null || coach.getStatus() == null || coach.getStatus() != 1) {
            throw new BusinessException(400, "教练不存在或已被禁用");
        }
        Venue venue = venueMapper.selectById(scheduleDTO.getVenueId());
        if (venue == null || venue.getStatus() == null || venue.getStatus() != 1) {
            throw new BusinessException(400, "场地不存在或已被禁用");
        }

        checkScheduleConflict(scheduleDTO.getCoachId(), scheduleDTO.getVenueId(),
                scheduleDTO.getScheduleDate(), scheduleDTO.getStartTime(), scheduleDTO.getEndTime(), null);

        CoachSchedule schedule = new CoachSchedule();
        BeanUtils.copyProperties(scheduleDTO, schedule);
        schedule.setStatus(1);
        save(schedule);
    }

    private void validateScheduleDTO(ScheduleDTO dto) {
        if (dto == null || dto.getCoachId() == null || dto.getVenueId() == null
                || dto.getScheduleDate() == null || dto.getStartTime() == null || dto.getEndTime() == null) {
            throw new BusinessException(400, "排课信息不完整");
        }
        if (!dto.getStartTime().isBefore(dto.getEndTime())) {
            throw new BusinessException(400, "结束时间必须晚于开始时间");
        }
        LocalDate today = LocalDate.now();
        if (dto.getScheduleDate().isBefore(today)
                || (dto.getScheduleDate().equals(today) && !dto.getEndTime().isAfter(LocalTime.now()))) {
            throw new BusinessException(400, "不能设置已过去的排课时间");
        }
    }

    /**
     * 排课冲突校验
     * <ul>
     *   <li>同一教练：任意场地，时间重叠即冲突（一个教练不能同时出现在两个场地）</li>
     *   <li>同一场地：任意教练，时间重叠即冲突（一个场地同一时间只能有一节课）</li>
     * </ul>
     *
     * @param excludeId 编辑/启用时排除自身 ID，新增时传 null
     */
    private void checkScheduleConflict(Long coachId, Long venueId, LocalDate date,
                                       LocalTime startTime, LocalTime endTime, Long excludeId) {
        LambdaQueryWrapper<CoachSchedule> coachWrapper = new LambdaQueryWrapper<>();
        coachWrapper.eq(CoachSchedule::getCoachId, coachId)
                .eq(CoachSchedule::getScheduleDate, date)
                .eq(CoachSchedule::getStatus, 1)
                .lt(CoachSchedule::getStartTime, endTime)
                .gt(CoachSchedule::getEndTime, startTime);
        if (excludeId != null) {
            coachWrapper.ne(CoachSchedule::getId, excludeId);
        }
        if (count(coachWrapper) > 0) {
            throw new BusinessException(400, "该时段与您已有的排课冲突");
        }

        LambdaQueryWrapper<CoachSchedule> venueWrapper = new LambdaQueryWrapper<>();
        venueWrapper.eq(CoachSchedule::getVenueId, venueId)
                .eq(CoachSchedule::getScheduleDate, date)
                .eq(CoachSchedule::getStatus, 1)
                .lt(CoachSchedule::getStartTime, endTime)
                .gt(CoachSchedule::getEndTime, startTime);
        if (excludeId != null) {
            venueWrapper.ne(CoachSchedule::getId, excludeId);
        }
        if (count(venueWrapper) > 0) {
            throw new BusinessException(400, "该场地在该时段已被占用");
        }
    }

    /** 读取所有可用排课（仅启用、未过期、教练与场地均启用；分页） */
    @Override
    public PageHelper<ScheduleVO> getAvailableSchedules(LocalDate date, Long coachId, Integer pageNum, Integer pageSize) {
        LambdaQueryWrapper<CoachSchedule> wrapper = buildAvailableWrapper(date, coachId);
        Page<CoachSchedule> page = page(new Page<>(pageNum, pageSize), wrapper);
        return new PageHelper<>(pageNum, pageSize, page.getTotal(), buildScheduleVOs(page.getRecords()));
    }

    private LambdaQueryWrapper<CoachSchedule> buildAvailableWrapper(LocalDate date, Long coachId) {
        LocalDate today = LocalDate.now();
        LocalTime now = LocalTime.now();

        LambdaQueryWrapper<CoachSchedule> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CoachSchedule::getStatus, 1);
        // 过滤掉已过期的排课：日期在今天之前，或日期在今天且结束时间已过
        wrapper.apply("(schedule_date > {0} OR (schedule_date = {0} AND end_time > {1}))", today, now);
        // 只展示教练与场地均处于启用状态的排课
        wrapper.apply("coach_id IN (SELECT id FROM sys_user WHERE user_type = 'coach' AND status = 1 AND deleted = 0)");
        wrapper.apply("venue_id IN (SELECT id FROM venue WHERE status = 1)");
        if (coachId != null) {
            wrapper.eq(CoachSchedule::getCoachId, coachId);
        }
        if (date != null) {
            wrapper.eq(CoachSchedule::getScheduleDate, date);
        }
        wrapper.orderByAsc(CoachSchedule::getScheduleDate)
               .orderByAsc(CoachSchedule::getStartTime);
        return wrapper;
    }

    /** 读取单个教练排课表（分页） */
    @Override
    public PageHelper<ScheduleVO> getCoachSchedules(Long coachId, LocalDate date, Integer pageNum, Integer pageSize) {
        LambdaQueryWrapper<CoachSchedule> wrapper = buildCoachWrapper(coachId, date);
        Page<CoachSchedule> page = page(new Page<>(pageNum, pageSize), wrapper);
        return new PageHelper<>(pageNum, pageSize, page.getTotal(), buildScheduleVOs(page.getRecords()));
    }

    private LambdaQueryWrapper<CoachSchedule> buildCoachWrapper(Long coachId, LocalDate date) {
        LambdaQueryWrapper<CoachSchedule> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CoachSchedule::getCoachId, coachId);
        if (date != null) {
            wrapper.eq(CoachSchedule::getScheduleDate, date);
        }
        wrapper.orderByAsc(CoachSchedule::getScheduleDate)
               .orderByAsc(CoachSchedule::getStartTime);
        return wrapper;
    }

    /**
     * 删除排课表：校验归属，并拦截仍存在有效预约（待确认 / 已确认 / 请假待审批）的时段
     */
    @Override
    public void deleteSchedule(Long scheduleId, Long coachId) {
        CoachSchedule schedule = getById(scheduleId);
        if (schedule == null) {
            throw new BusinessException(404, "排课不存在");
        }
        if (coachId == null || !schedule.getCoachId().equals(coachId)) {
            throw new BusinessException(403, "无权操作");
        }

        LambdaQueryWrapper<Booking> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Booking::getCoachId, schedule.getCoachId())
               .eq(Booking::getScheduleDate, schedule.getScheduleDate())
               .eq(Booking::getStartTime, schedule.getStartTime())
               .eq(Booking::getEndTime, schedule.getEndTime())
               .in(Booking::getStatus, "pending", "confirmed", "leave_pending");
        if (bookingMapper.selectCount(wrapper) > 0) {
            throw new BusinessException(400, "该时段已有预约，无法删除");
        }

        removeById(scheduleId);
    }

    /**
     * 启用/禁用排课；启用时同时校验教练与场地冲突
     */
    @Override
    public void toggleSchedule(Long scheduleId, Long coachId, boolean enable) {
        CoachSchedule schedule = getById(scheduleId);
        if (schedule == null) {
            throw new BusinessException(404, "排课不存在");
        }
        if (!schedule.getCoachId().equals(coachId)) {
            throw new BusinessException(403, "无权操作");
        }

        if (enable) {
            LocalDate today = LocalDate.now();
            if (schedule.getScheduleDate().isBefore(today)
                    || (schedule.getScheduleDate().equals(today)
                        && (schedule.getEndTime() == null || !schedule.getEndTime().isAfter(LocalTime.now())))) {
                throw new BusinessException(400, "不能启用已过去的排课");
            }
            checkScheduleConflict(schedule.getCoachId(), schedule.getVenueId(),
                    schedule.getScheduleDate(), schedule.getStartTime(), schedule.getEndTime(), scheduleId);
        }

        schedule.setStatus(enable ? 1 : 0);
        updateById(schedule);
    }

    /**
     * 建立VO
     */
    private List<ScheduleVO> buildScheduleVOs(List<CoachSchedule> schedules) {
        if (schedules == null || schedules.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        // 批量加载教练/场地名称与有效预约计数，避免每条排课多次查询（N+1）
        List<Long> coachIds = schedules.stream().map(CoachSchedule::getCoachId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, SysUser> coachMap = coachIds.isEmpty() ? new HashMap<>()
                : sysUserMapper.selectBatchIds(coachIds).stream()
                .collect(Collectors.toMap(SysUser::getId, u -> u));
        List<Long> venueIds = schedules.stream().map(CoachSchedule::getVenueId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, Venue> venueMap = venueIds.isEmpty() ? new HashMap<>()
                : venueMapper.selectBatchIds(venueIds).stream()
                .collect(Collectors.toMap(Venue::getId, v -> v));
        List<LocalDate> dates = schedules.stream().map(CoachSchedule::getScheduleDate)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<String, Integer> bookedCounts = new HashMap<>();
        if (!coachIds.isEmpty() && !dates.isEmpty()) {
            List<Booking> activeBookings = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                    .in(Booking::getCoachId, coachIds)
                    .in(Booking::getScheduleDate, dates)
                    .in(Booking::getStatus, "pending", "confirmed", "leave_pending"));
            for (Booking b : activeBookings) {
                bookedCounts.merge(scheduleKey(b.getCoachId(), b.getScheduleDate(), b.getStartTime(), b.getEndTime()), 1, Integer::sum);
            }
        }
        return schedules.stream().map(schedule -> {
            ScheduleVO vo = new ScheduleVO();
            BeanUtils.copyProperties(schedule, vo);

            SysUser coach = coachMap.get(schedule.getCoachId());
            if (coach != null) {
                vo.setCoachName(coach.getNickname());
            }

            Venue venue = venueMap.get(schedule.getVenueId());
            if (venue != null) {
                vo.setVenueName(venue.getName());
            }

            String key = scheduleKey(schedule.getCoachId(), schedule.getScheduleDate(),
                    schedule.getStartTime(), schedule.getEndTime());
            vo.setBookedCount(bookedCounts.getOrDefault(key, 0));

            return vo;
        }).collect(Collectors.toList());
    }

    private String scheduleKey(Long coachId, LocalDate date, LocalTime start, LocalTime end) {
        return coachId + "|" + date + "|" + start + "|" + end;
    }
}
