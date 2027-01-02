package edu.scau.mis.lwt.pojo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 教练撰写/修改课后评语请求体（PUT /coach/comments）。
 * 按 bookingId 幂等 upsert：同一预约已有评语则修改，否则新建。
 */
@Data
public class CourseCommentDTO implements Serializable {

    /** 预约ID（必须是当前教练名下、状态为 completed 的预约） */
    @NotNull(message = "预约ID不能为空")
    private Long bookingId;

    /** 评语正文（去除首尾空白后 1~500 字） */
    @NotBlank(message = "评语内容不能为空")
    @Size(max = 500, message = "评语内容不能超过 500 字")
    private String content;

    /** 课堂表现评分 1~5，可空（不评分） */
    @Min(value = 1, message = "课堂表现评分需在 1~5 之间")
    @Max(value = 5, message = "课堂表现评分需在 1~5 之间")
    private Integer rating;

    /** 评语标签（最多 5 个，每个 1~12 字；可空） */
    @Size(max = 5, message = "最多选择 5 个标签")
    private List<@NotBlank(message = "标签不能为空") @Size(max = 12, message = "单个标签不能超过 12 个字") String> tags;
}
