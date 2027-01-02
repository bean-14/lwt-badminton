package edu.scau.mis.lwt.pojo.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 预约视图对象
 * 用于返回给前端展示预约详细信息
 * 包含预约信息以及关联的学生、教练、场地的名称
 */
@Data
public class BookingVO implements Serializable {

    /**
     * 预约ID
     */
    private Long id;

    /**
     * 学生ID
     */
    private Long studentId;

    /**
     * 学生昵称（用于前端显示）
     */
    private String studentName;

    /**
     * 教练ID
     */
    private Long coachId;

    /**
     * 教练昵称（用于前端显示）
     */
    private String coachName;

    /**
     * 场地ID
     */
    private Long venueId;

    /**
     * 场地名称（用于前端显示）
     */
    private String venueName;

    /**
     * 预约日期
     */
    private LocalDate scheduleDate;

    /**
     * 开始时间
     */
    private LocalTime startTime;

    /**
     * 结束时间
     */
    private LocalTime endTime;

    /**
     * 预约状态：pending-待确认，confirmed-已确认，cancelled-已取消
     */
    private String status;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 确认时间（教练确认预约时设置）
     */
    private LocalDateTime confirmTime;

    /**
     * 请假原因
     */
    private String leaveReason;

    /**
     * 请假时间
     */
    private LocalDateTime leaveTime;

    // ==================== 课后评语（2027-01-02；仅 completed 且已有评语时非空） ====================

    /** 评语ID；未写评语时为 null */
    private Long commentId;

    /** 课堂表现评分 1~5（可空） */
    private Integer commentRating;

    /** 评语正文 */
    private String commentContent;

    /** 评语标签列表 */
    private List<String> commentTags;

    /** 评语最近更新时间（无评语时为 null） */
    private LocalDateTime commentTime;
}
