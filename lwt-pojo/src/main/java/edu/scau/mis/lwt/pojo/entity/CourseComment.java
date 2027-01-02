package edu.scau.mis.lwt.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 教练课后评语实体（对应 course_comment 表）。
 * <p>
 * 一条“已完成预约”（booking.status = completed，即一节课 · 一位学生）最多一条评语；
 * booking_id 唯一。rating 可空（1~5 星课堂表现）；tags 为英文逗号分隔的标签字符串。
 * </p>
 */
@Data
@TableName("course_comment")
public class CourseComment implements Serializable {

    /** 评语ID（自增主键） */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 预约ID（一课一人一条，唯一） */
    private Long bookingId;

    /** 教练ID（冗余快照，便于查询/鉴权） */
    private Long coachId;

    /** 学生ID（冗余快照，便于查询） */
    private Long studentId;

    /** 课堂表现评分 1~5，可空 */
    private Integer rating;

    /** 评语正文（1~500 字） */
    private String content;

    /** 标签，英文逗号分隔（如：技术动作,进步明显,课堂专注） */
    private String tags;

    /** 首次撰写时间 */
    private LocalDateTime createTime;

    /** 最近修改时间 */
    private LocalDateTime updateTime;
}
