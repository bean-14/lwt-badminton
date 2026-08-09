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
import java.util.List;
import java.util.stream.Collectors;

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
     * @param scheduleDTO 排课信息（教练ID、场地ID、日期、时间等）
     */
    @Override
    public void addSchedule(ScheduleDTO scheduleDTO) {
        LambdaQueryWrapper<CoachSchedule> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CoachSchedule::getCoachId, scheduleDTO.getCoachId())
               .eq(CoachSchedule::getScheduleDate, scheduleDTO.getScheduleDate())
               .eq(CoachSchedule::getVenueId, scheduleDTO.getVenueId())
               .eq(CoachSchedule::getStatus, 1)
               .and(w -> w
                   .between(CoachSchedule::getStartTime, scheduleDTO.getStartTime(), scheduleDTO.getEndTime())
                   .or()
                   .between(CoachSchedule::getEndTime, scheduleDTO.getStartTime(), scheduleDTO.getEndTime())
                   .or()
                   .le(CoachSchedule::getStartTime, scheduleDTO.getStartTime())
                   .ge(CoachSchedule::getEndTime, scheduleDTO.getEndTime()));

        if (count(wrapper) > 0) {
            throw new BusinessException(400, "该时段与已有排课冲突");
        }

        CoachSchedule schedule = new CoachSchedule();
        BeanUtils.copyProperties(scheduleDTO, schedule);
        schedule.setStatus(1);
        save(schedule);
    }

    /**
     * 读取所有排课表
     * @param date 可选，按日期筛选
     * @param coachId 可选，按教练筛选
     * @return
     */
    @Override
    public List<ScheduleVO> getAvailableSchedules(LocalDate date, Long coachId) {
        LocalDate today = LocalDate.now();
        LocalTime now = LocalTime.now();

        LambdaQueryWrapper<CoachSchedule> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CoachSchedule::getStatus, 1);
        // 过滤掉已过期的排课：日期在今天之前，或日期在今天且结束时间已过
        wrapper.apply("(schedule_date > {0} OR (schedule_date = {0} AND end_time > {1}))", today, now);
        if (coachId != null) {
            wrapper.eq(CoachSchedule::getCoachId, coachId);
        }
        if (date != null) {
            wrapper.eq(CoachSchedule::getScheduleDate, date);
        }
        wrapper.orderByAsc(CoachSchedule::getStartTime);

        List<CoachSchedule> schedules = list(wrapper);
        return buildScheduleVOs(schedules);
    }

    /**
     * 读取单个教练排课表
     * @param coachId 教练ID
     * @param date 可选，按日期筛选
     * @return
     */
    @Override
    public List<ScheduleVO> getCoachSchedules(Long coachId, LocalDate date) {
        LambdaQueryWrapper<CoachSchedule> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CoachSchedule::getCoachId, coachId);
        if (date != null) {
            wrapper.eq(CoachSchedule::getScheduleDate, date);
        }
        wrapper.orderByAsc(CoachSchedule::getScheduleDate)
               .orderByAsc(CoachSchedule::getStartTime);

        return buildScheduleVOs(list(wrapper));
    }

    @Override
    public PageHelper<ScheduleVO> getAvailableSchedules(LocalDate date, Long coachId, Integer pageNum, Integer pageSize) {
        LocalDate today = LocalDate.now();
        LocalTime now = LocalTime.now();

        LambdaQueryWrapper<CoachSchedule> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CoachSchedule::getStatus, 1);
        wrapper.apply("(schedule_date > {0} OR (schedule_date = {0} AND end_time > {1}))", today, now);
        if (coachId != null) {
            wrapper.eq(CoachSchedule::getCoachId, coachId);
        }
        if (date != null) {
            wrapper.eq(CoachSchedule::getScheduleDate, date);
        }
        wrapper.orderByAsc(CoachSchedule::getStartTime);

        Page<CoachSchedule> page = page(new Page<>(pageNum, pageSize), wrapper);
        return new PageHelper<>(pageNum, pageSize, page.getTotal(), buildScheduleVOs(page.getRecords()));
    }

    @Override
    public PageHelper<ScheduleVO> getCoachSchedules(Long coachId, LocalDate date, Integer pageNum, Integer pageSize) {
        LambdaQueryWrapper<CoachSchedule> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CoachSchedule::getCoachId, coachId);
        if (date != null) {
            wrapper.eq(CoachSchedule::getScheduleDate, date);
        }
        wrapper.orderByAsc(CoachSchedule::getScheduleDate)
               .orderByAsc(CoachSchedule::getStartTime);

        Page<CoachSchedule> page = page(new Page<>(pageNum, pageSize), wrapper);
        return new PageHelper<>(pageNum, pageSize, page.getTotal(), buildScheduleVOs(page.getRecords()));
    }

    /**
     * 删除排课表
     * @param scheduleId 排课ID
     */
    @Override
    public void deleteSchedule(Long scheduleId) {
        CoachSchedule schedule = getById(scheduleId);
        if (schedule == null) {
            throw new BusinessException(404, "排课不存在");
        }

        LambdaQueryWrapper<Booking> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Booking::getCoachId, schedule.getCoachId())
               .eq(Booking::getScheduleDate, schedule.getScheduleDate())
               .eq(Booking::getStatus, "pending");
        if (bookingMapper.selectCount(wrapper) > 0) {
            throw new BusinessException(400, "该时段已有学生预约，无法删除");
        }

        removeById(scheduleId);
    }

    /**
     * 启用/禁用排课
     * 启用时检测该教练该时段是否有其他已启用的排课冲突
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
            LambdaQueryWrapper<CoachSchedule> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(CoachSchedule::getCoachId, schedule.getCoachId())
                   .eq(CoachSchedule::getScheduleDate, schedule.getScheduleDate())
                   .eq(CoachSchedule::getStatus, 1)
                   .ne(CoachSchedule::getId, scheduleId)
                   .and(w -> w
                       .between(CoachSchedule::getStartTime, schedule.getStartTime(), schedule.getEndTime())
                       .or()
                       .between(CoachSchedule::getEndTime, schedule.getStartTime(), schedule.getEndTime())
                       .or()
                       .le(CoachSchedule::getStartTime, schedule.getStartTime())
                       .ge(CoachSchedule::getEndTime, schedule.getEndTime()));
            if (count(wrapper) > 0) {
                throw new BusinessException(400, "该时段与已有排课冲突，无法启用");
            }
        }

        schedule.setStatus(enable ? 1 : 0);
        updateById(schedule);
    }

    /**
     * 建立VO
     * @param schedules
     * @return
     */
    private List<ScheduleVO> buildScheduleVOs(List<CoachSchedule> schedules) {
        return schedules.stream().map(schedule -> {
            ScheduleVO vo = new ScheduleVO();
            BeanUtils.copyProperties(schedule, vo);

            SysUser coach = sysUserMapper.selectById(schedule.getCoachId());
            if (coach != null) {
                vo.setCoachName(coach.getNickname());
            }

            Venue venue = venueMapper.selectById(schedule.getVenueId());
            if (venue != null) {
                vo.setVenueName(venue.getName());
            }

            LambdaQueryWrapper<Booking> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(Booking::getCoachId, schedule.getCoachId())
                   .eq(Booking::getScheduleDate, schedule.getScheduleDate())
                   .eq(Booking::getStartTime, schedule.getStartTime())
                   .eq(Booking::getEndTime, schedule.getEndTime())
                   .in(Booking::getStatus, "pending", "confirmed");
            vo.setBookedCount(Math.toIntExact(bookingMapper.selectCount(wrapper)));

            return vo;
        }).collect(Collectors.toList());
    }
}
