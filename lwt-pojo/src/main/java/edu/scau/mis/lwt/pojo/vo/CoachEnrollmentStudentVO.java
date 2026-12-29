package edu.scau.mis.lwt.pojo.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 教练端“课程报名学生”列表项（某节排课下的一个报名学生）。
 * <p>只包含教练管理课堂所需的学生信息，不包含密码等敏感字段。</p>
 */
@Data
public class CoachEnrollmentStudentVO implements Serializable {

    /** 预约（报名）记录 ID */
    private Long bookingId;

    /** 学生用户 ID */
    private Long studentId;

    /** 学生账号（用户名） */
    private String username;

    /** 学生昵称（优先展示） */
    private String nickname;

    /** 手机号 */
    private String phone;

    /** 头像 URL（可空） */
    private String avatarUrl;

    /** 学员分组 ID（可空） */
    private Long groupId;

    /** 学员分组名称（可空） */
    private String groupName;

    /** 当前剩余课时 */
    private Integer remainingHours;

    /** 报名 / 上课状态：pending / confirmed / leave_pending / completed */
    private String status;

    /** 报名时间（用于按报名先后排序；越小越早） */
    private LocalDateTime createTime;

    /** 教练确认时间 */
    private LocalDateTime confirmTime;

    /** 请假原因（可空） */
    private String leaveReason;

    /** 请假申请时间（可空） */
    private LocalDateTime leaveTime;
}
