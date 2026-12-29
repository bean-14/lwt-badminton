package edu.scau.mis.lwt.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 上课趋势汇总（数据看板“按周/按月/按季”切换 + 趋势汇总导出共用）。
 * <p>
 * 统计口径与看板一致（仅 completed、按 booking.schedule_date）；空档周期补 0（区间过大时仅列有记录周期，见 note）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrendSummary implements Serializable {

    /** week / month / quarter / day */
    private String granularity;

    /** 按周 / 按月 / 按季 / 按日 */
    private String granularityLabel;

    /** 空档补 0 超限 / 暂无数据等说明；正常为空字符串 */
    private String note;

    @Builder.Default
    private List<TrendBucket> buckets = new ArrayList<>();

    private long totalClasses;
    private int totalStudents;
    private int totalCoaches;
    private int totalVenues;
    private long totalMinutes;

    /** 有 ≥1 节已上课的周期数（buckets.size() 为输出周期总数，含补 0 周期） */
    private int activeBuckets;

    /** 已上课次数最高的周期（并列取最早）；无数据为 null */
    private TrendBucket peakBucket;
}
