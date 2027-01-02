package edu.scau.mis.lwt.pojo.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 教练端“课堂评语”头部统计：
 * 已完成课次（一节课·一位学生 = 一条已完成预约）、已写评语、待写评语、评分人数与平均分。
 */
@Data
public class CoachCommentSummaryVO implements Serializable {

    /** 已完成课次总数（= 可写评语的任务总数） */
    private Integer total;

    /** 已写评语数 */
    private Integer commented;

    /** 待写评语数 */
    private Integer pending;

    /** 有评分的评语数（rating 非空） */
    private Integer ratedCount;

    /** 平均评分（1~5，保留 1 位小数；无评分时为 null） */
    private Double averageRating;
}
