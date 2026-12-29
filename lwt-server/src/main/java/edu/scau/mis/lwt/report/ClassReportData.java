package edu.scau.mis.lwt.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 上课统计 Excel 报表数据（管理员数据看板导出）。
 * <p>
 * 与看板统计口径保持一致：所有“已上课次数/占比/明细”仅统计 status = completed 的预约，
 * 日期按 booking.schedule_date 过滤；场地/教练/学生总数为全量原始总数（教练/学生仅启用账号），
 * 不受日期筛选影响。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClassReportData implements Serializable {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /** 报表标题 */
    private String title;

    /** 统计开始日期（null = 不限） */
    private LocalDate startDate;

    /** 统计结束日期（null = 不限） */
    private LocalDate endDate;

    /** 导出时间 */
    private LocalDateTime generatedAt;

    /** 导出人（昵称（用户名）） */
    private String generatedBy;

    /** 筛选范围内已上课（completed）总次数 */
    private long totalClasses;

    /** 全量场地总数（原始总数，不受日期影响） */
    private long totalVenues;

    /** 启用教练总数（原始总数，不受日期影响） */
    private long totalCoaches;

    /** 启用学生总数（原始总数，不受日期影响） */
    private long totalStudents;

    /** 筛选范围内有上课记录的场地数 */
    private int activeVenues;

    /** 筛选范围内有上课记录的教练数 */
    private int activeCoaches;

    /** 筛选范围内有上课记录的学生数 */
    private int activeStudents;

    @Builder.Default
    private List<VenueRow> venues = new ArrayList<>();

    @Builder.Default
    private List<CoachRow> coaches = new ArrayList<>();

    @Builder.Default
    private List<StudentRow> students = new ArrayList<>();

    @Builder.Default
    private List<ClassDetailRow> details = new ArrayList<>();

    /** 报表中的统计区间文字（概览/表头使用） */
    public String rangeLabel() {
        if (startDate == null && endDate == null) {
            return "全部（不限日期）";
        }
        if (startDate != null && endDate != null) {
            return startDate.format(DATE_FMT) + " 至 " + endDate.format(DATE_FMT);
        }
        if (startDate != null) {
            return startDate.format(DATE_FMT) + " 起";
        }
        return "截至 " + endDate.format(DATE_FMT);
    }

    /** 文件名中的统计区间片段（不含空格/斜杠/冒号） */
    public String fileRangeLabel() {
        if (startDate == null && endDate == null) {
            return "全部";
        }
        if (startDate != null && endDate != null) {
            return startDate.format(DATE_FMT) + "至" + endDate.format(DATE_FMT);
        }
        if (startDate != null) {
            return startDate.format(DATE_FMT) + "起";
        }
        return "至" + endDate.format(DATE_FMT);
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class VenueRow implements Serializable {
        private String venueName;
        private String location;
        private long usageCount;
        /** 占已上课总次数百分比（0-100，保留 1 位小数） */
        private double share;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CoachRow implements Serializable {
        private Long coachId;
        private String coachName;
        private String username;
        private String phone;
        private long classCount;
        private double share;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StudentRow implements Serializable {
        private Long studentId;
        private String studentName;
        private String username;
        private String phone;
        /** 学员分组名称；未分组时为“未分组” */
        private String groupName;
        /** 剩余课时；未知时为 null（报表显示 “—”） */
        private Integer remainingHours;
        private long classCount;
        private double share;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ClassDetailRow implements Serializable {
        private Long bookingId;
        private Long studentId;
        private Long coachId;
        private Long venueId;
        private LocalDate scheduleDate;
        private LocalTime startTime;
        private LocalTime endTime;
        private String venueName;
        private String location;
        private String coachName;
        private String studentName;
        private String status;
    }
}
