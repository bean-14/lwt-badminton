package edu.scau.mis.lwt.pojo.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 教练端“查看课程报名学生”聚合结果：
 * 课程（排课）摘要 + 报名学生完整名单（按报名先后排序，前端取前 5 做悬浮预览，全部用于详情页）。
 */
@Data
public class CoachScheduleStudentsVO implements Serializable {

    /** 课程（排课）摘要，bookedCount = 当前有效报名人数（待确认 + 已确认 + 请假待审批） */
    private ScheduleVO schedule;

    /** 报名学生总数（去重学生；含已完成，不含已取消/已拒绝/教练未确认） */
    private Integer total;

    /** 当前有效报名人数（待确认 + 已确认 + 请假待审批，与 schedule.bookedCount 一致） */
    private Integer activeCount;

    /** 各状态人数（去重学生口径） */
    private Integer pendingCount;
    private Integer confirmedCount;
    private Integer leavePendingCount;
    private Integer completedCount;

    /** 报名学生完整名单：按报名时间升序（最早报名在前），同时间按预约 ID 升序 */
    private List<CoachEnrollmentStudentVO> students;
}
