package edu.scau.mis.lwt.pojo.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 教练端“课堂评语”任务行：一条已完成预约（一节课 · 一位学生）+ 已有评语（可为空）。
 * “待写”= comment 为 null；“已写”= comment 非空（可修改）。
 */
@Data
public class CoachCommentTaskVO implements Serializable {

    /** 预约ID（写评语时的 bookingId） */
    private Long bookingId;

    /** 学生ID / 昵称 / 用户名（搜索用） */
    private Long studentId;
    private String studentName;
    private String studentUsername;

    /** 课程日期与起止时间 */
    private LocalDate scheduleDate;
    private LocalTime startTime;
    private LocalTime endTime;

    /** 场地 */
    private Long venueId;
    private String venueName;

    /** 已写评语；未写为 null */
    private CourseCommentVO comment;
}
