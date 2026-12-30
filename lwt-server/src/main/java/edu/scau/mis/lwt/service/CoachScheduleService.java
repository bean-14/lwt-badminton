package edu.scau.mis.lwt.service;

import com.baomidou.mybatisplus.extension.service.IService;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.pojo.dto.ScheduleBatchDTO;
import edu.scau.mis.lwt.pojo.dto.ScheduleDTO;
import edu.scau.mis.lwt.pojo.entity.CoachSchedule;
import edu.scau.mis.lwt.pojo.vo.ScheduleBatchResultVO;
import edu.scau.mis.lwt.pojo.vo.ScheduleVO;

import java.time.LocalDate;
import java.util.List;

/**
 * 教练排课服务接口
 * 定义教练排课相关的业务逻辑方法
 * 继承MyBatis-Plus的IService，获得基础CRUD能力
 */
public interface CoachScheduleService extends IService<CoachSchedule> {

    /**
     * 添加排课时间段
     * @param scheduleDTO 排课信息（教练ID、场地ID、日期、时间等）
     */
    void addSchedule(ScheduleDTO scheduleDTO);

    /**
     * 重复添加时段：按“场地 + 开始/结束时间”模板，从起始日期起连续添加一天 / 一周 / 一个月。
     * 逐日按单条排课规则校验，冲突/已过期的日期跳过并返回原因；返回新增与跳过明细。
     *
     * @param dto     重复添加参数（场地、模板时间、起始日期、range=day|week|month）
     * @param coachId 当前登录教练ID
     * @return 新增/跳过明细
     */
    ScheduleBatchResultVO addSchedulesBatch(ScheduleBatchDTO dto, Long coachId);

    /** 获取可用的排课列表（学生查看可预约的课程，分页） */
    PageHelper<ScheduleVO> getAvailableSchedules(LocalDate date, Long coachId, Integer pageNum, Integer pageSize);

    /** 获取教练自己的排课列表（分页） */
    PageHelper<ScheduleVO> getCoachSchedules(Long coachId, LocalDate date, Integer pageNum, Integer pageSize);

    /**
     * 删除排课时间段
     * @param scheduleId 排课ID
     * @param coachId 当前登录教练ID（归属校验）
     */
    void deleteSchedule(Long scheduleId, Long coachId);

    /**
     * 启用/禁用排课
     * 启用时会检测该教练该时段是否有其他已启用的排课冲突
     * @param scheduleId 排课ID
     * @param coachId 教练ID（权限校验）
     * @param enable true=启用，false=禁用
     */
    void toggleSchedule(Long scheduleId, Long coachId, boolean enable);
}
