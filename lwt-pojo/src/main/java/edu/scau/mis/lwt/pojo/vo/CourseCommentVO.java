package edu.scau.mis.lwt.pojo.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 课后评语视图对象：教练端保存返回 / 教练任务内嵌 / 学生端“课堂评语”列表共用。
 * 附带课程与学生/教练/场地信息，前端无需二次查询。
 */
@Data
public class CourseCommentVO implements Serializable {

    /** 评语ID */
    private Long id;

    /** 预约ID（一课一人一条） */
    private Long bookingId;

    /** 教练ID / 教练昵称 */
    private Long coachId;
    private String coachName;

    /** 学生ID / 学生昵称 */
    private Long studentId;
    private String studentName;

    /** 场地名称 */
    private String venueName;

    /** 课程日期与起止时间（来自 booking 快照） */
    private LocalDate scheduleDate;
    private LocalTime startTime;
    private LocalTime endTime;

    /** 课堂表现评分 1~5，可空 */
    private Integer rating;

    /** 评语正文 */
    private String content;

    /** 标签列表（由 course_comment.tags 按逗号拆分） */
    private List<String> tags;

    /** 首次撰写时间 */
    private LocalDateTime createTime;

    /** 最近修改时间（前端显示“最近更新”） */
    private LocalDateTime updateTime;
}
