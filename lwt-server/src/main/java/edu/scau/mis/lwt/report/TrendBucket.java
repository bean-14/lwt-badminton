package edu.scau.mis.lwt.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 趋势汇总的一个周期桶（周/月/季/日）。
 * <p>
 * period：周期标识（周 `2026-W36`、月 `2026-09`、季 `2026-Q3`、日 `2026-09-06`）；
 * startDate/endDate：该周期自然起止日期（yyyy-MM-dd，周为周一~周日、季为自然季度）；
 * classCount：已上课次数；studentCount/coachCount/venueCount：去重人数/场地数；
 * totalMinutes：总上课时长（分钟）；cumulativeCount：累计已上课次数；
 * change：相对上一周期已上课次数的变化（首期 `—`、上月 0→`新增`、由有到无 `-100.0%`、其余 `±x.x%`）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrendBucket implements Serializable {

    private String period;
    private String startDate;
    private String endDate;
    private long classCount;
    private int studentCount;
    private int coachCount;
    private int venueCount;
    private long totalMinutes;
    private long cumulativeCount;
    private String change;
}
