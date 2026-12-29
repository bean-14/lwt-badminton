package edu.scau.mis.lwt.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 管理端“上课历史”班课视图：把同一日期/时间段/场地/教练的已上课（completed）预约合并为一个班课。
 * <p>
 * 字段：classKey 分组键；weekday 周一~周日；startTime/endTime 为 HH:mm；timeRange 如 01:00-03:00；
 * durationMinutes 为该节课时长（分钟）；studentCount 为班课名单人数；students 为完整名单（含 matched 标记）；
 * coachMatched/matchedStudentCount 为当前关键词搜索命中情况（未搜索时 false/0）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClassHistoryVO implements Serializable {

    private String classKey;
    private LocalDate scheduleDate;
    private String weekday;
    private String startTime;
    private String endTime;
    private String timeRange;
    private Long venueId;
    private String venueName;
    private String venueLocation;
    private Long coachId;
    private String coachName;
    private String coachUsername;
    private Integer studentCount;
    private Integer durationMinutes;
    private Integer matchedStudentCount;
    private Boolean coachMatched;

    @Builder.Default
    private List<ClassHistoryStudentVO> students = new ArrayList<>();
}
