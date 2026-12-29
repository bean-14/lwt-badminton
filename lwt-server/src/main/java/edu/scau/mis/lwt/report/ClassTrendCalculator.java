package edu.scau.mis.lwt.report;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 趋势汇总计算器：按自然周（周一~周日）/自然月/自然季/自然日聚合已上课明细。
 * <p>
 * 供管理员看板趋势接口（按周/按月/按季）与 Excel 趋势汇总导出（周/月/季/日）共用，保证 Web 与 Excel 数字一致。
 * <ul>
 *   <li>范围：给定 startDate/endDate 优先；只给一边时延伸到有记录的最晚/最早日期；都不给取记录最小~最大日期。</li>
 *   <li>补 0：日 ≤366、周 ≤104、月 ≤120、季 ≤40 个周期；超出则仅列有上课记录的周期（note 说明）。</li>
 *   <li>change：输出首期无上期基线 → “—”；上期 0 且本期 &gt;0 → “新增”；上期 &gt;0 且本期 0 → “-100.0%”；其余 ±x.x%。</li>
 * </ul>
 */
public final class ClassTrendCalculator {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    private ClassTrendCalculator() {
    }

    public static TrendSummary summarize(ClassReportData data, TrendGranularity granularity) {
        if (data == null) {
            throw new IllegalArgumentException("data is required");
        }
        if (granularity == null) {
            throw new IllegalArgumentException("granularity is required");
        }
        List<ClassReportData.ClassDetailRow> details = data.getDetails() == null
                ? Collections.emptyList() : data.getDetails();

        LocalDate minDate = null;
        LocalDate maxDate = null;
        TreeMap<LocalDate, Agg> aggByBucket = new TreeMap<>();
        long totalMinutes = 0L;

        for (ClassReportData.ClassDetailRow d : details) {
            LocalDate date = d.getScheduleDate();
            if (date == null) {
                continue;
            }
            if (minDate == null || date.isBefore(minDate)) {
                minDate = date;
            }
            if (maxDate == null || date.isAfter(maxDate)) {
                maxDate = date;
            }
            long mins = durationMinutes(d.getStartTime(), d.getEndTime());
            totalMinutes += mins;
            String studentKey = d.getStudentId() != null ? "id:" + d.getStudentId() : "name:" + d.getStudentName();
            String coachKey = d.getCoachId() != null ? "id:" + d.getCoachId() : "name:" + d.getCoachName();
            String venueKey = d.getVenueId() != null ? "id:" + d.getVenueId() : "name:" + d.getVenueName();
            aggByBucket.computeIfAbsent(bucketStart(date, granularity), k -> new Agg())
                    .add(studentKey, coachKey, venueKey, mins);
        }

        // 有效日期范围（与 Excel 趋势汇总口径一致）
        LocalDate rangeStart = data.getStartDate();
        LocalDate rangeEnd = data.getEndDate();
        if (rangeStart != null && rangeEnd != null) {
            // use provided range as-is
        } else if (rangeStart != null) {
            rangeEnd = maxDate != null && maxDate.isAfter(rangeStart) ? maxDate : rangeStart;
        } else if (rangeEnd != null) {
            rangeStart = minDate != null && minDate.isBefore(rangeEnd) ? minDate : rangeEnd;
        } else if (minDate != null && maxDate != null) {
            rangeStart = minDate;
            rangeEnd = maxDate;
        }

        List<LocalDate> keys = new ArrayList<>();
        String note = "";
        if (rangeStart != null && rangeEnd != null && !rangeEnd.isBefore(rangeStart)) {
            LocalDate first = bucketStart(rangeStart, granularity);
            LocalDate last = bucketStart(rangeEnd, granularity);
            long maxBuckets = maxBuckets(granularity);
            List<LocalDate> filled = new ArrayList<>();
            for (LocalDate k = first; !k.isAfter(last); k = nextBucketStart(k, granularity)) {
                filled.add(k);
                if (filled.size() > maxBuckets) {
                    break;
                }
            }
            if (filled.size() <= maxBuckets) {
                keys.addAll(filled);
            } else {
                keys.addAll(aggByBucket.keySet());
                if (keys.isEmpty()) {
                    note = "暂无已上课记录";
                } else {
                    note = "区间超过 " + maxBuckets + " 个" + granularity.getUnit()
                            + "，仅列有上课记录的" + granularity.getUnit();
                }
            }
        } else {
            note = "暂无已上课记录";
        }

        List<TrendBucket> buckets = new ArrayList<>();
        long cumulative = 0L;
        int activeBuckets = 0;
        TrendBucket peak = null;
        boolean first = true;
        for (LocalDate key : keys) {
            Agg a = aggByBucket.get(key);
            long classes = a == null ? 0L : a.classes;
            TrendBucket bucket = TrendBucket.builder()
                    .period(periodLabel(key, granularity))
                    .startDate(key.format(DATE_FMT))
                    .endDate(bucketEnd(key, granularity).format(DATE_FMT))
                    .classCount(classes)
                    .studentCount(a == null ? 0 : a.students.size())
                    .coachCount(a == null ? 0 : a.coaches.size())
                    .venueCount(a == null ? 0 : a.venues.size())
                    .totalMinutes(a == null ? 0L : a.minutes)
                    .build();
            cumulative += classes;
            bucket.setCumulativeCount(cumulative);
            if (first) {
                bucket.setChange("—");
            } else {
                Agg previous = aggByBucket.get(previousBucketStart(key, granularity));
                bucket.setChange(changeText(previous == null ? 0L : previous.classes, classes));
            }
            first = false;
            if (classes > 0) {
                activeBuckets++;
                if (peak == null || classes > peak.getClassCount()) {
                    peak = bucket;
                }
            }
            buckets.add(bucket);
        }

        return TrendSummary.builder()
                .granularity(granularity.getCode())
                .granularityLabel(granularity.getLabel())
                .note(note)
                .buckets(buckets)
                .totalClasses(details.size())
                .totalStudents(data.getActiveStudents())
                .totalCoaches(data.getActiveCoaches())
                .totalVenues(data.getActiveVenues())
                .totalMinutes(totalMinutes)
                .activeBuckets(activeBuckets)
                .peakBucket(peak)
                .build();
    }

    private static LocalDate bucketStart(LocalDate date, TrendGranularity g) {
        return switch (g) {
            case DAY -> date;
            case WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTH -> date.withDayOfMonth(1);
            case QUARTER -> {
                int month = ((date.getMonthValue() - 1) / 3) * 3 + 1;
                yield LocalDate.of(date.getYear(), month, 1);
            }
        };
    }

    private static LocalDate bucketEnd(LocalDate start, TrendGranularity g) {
        return switch (g) {
            case DAY -> start;
            case WEEK -> start.plusDays(6);
            case MONTH -> start.withDayOfMonth(start.lengthOfMonth());
            case QUARTER -> start.plusMonths(3).minusDays(1);
        };
    }

    private static LocalDate nextBucketStart(LocalDate start, TrendGranularity g) {
        return switch (g) {
            case DAY -> start.plusDays(1);
            case WEEK -> start.plusWeeks(1);
            case MONTH -> start.plusMonths(1);
            case QUARTER -> start.plusMonths(3);
        };
    }

    private static LocalDate previousBucketStart(LocalDate start, TrendGranularity g) {
        return switch (g) {
            case DAY -> start.minusDays(1);
            case WEEK -> start.minusWeeks(1);
            case MONTH -> start.minusMonths(1);
            case QUARTER -> start.minusMonths(3);
        };
    }

    private static long maxBuckets(TrendGranularity g) {
        return switch (g) {
            case DAY -> 366L;
            case WEEK -> 104L;
            case MONTH -> 120L;
            case QUARTER -> 40L;
        };
    }

    private static String periodLabel(LocalDate bucketStart, TrendGranularity g) {
        return switch (g) {
            case DAY -> bucketStart.format(DATE_FMT);
            case WEEK -> String.format("%d-W%02d",
                    bucketStart.get(IsoFields.WEEK_BASED_YEAR),
                    bucketStart.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
            case MONTH -> bucketStart.format(MONTH_FMT);
            case QUARTER -> bucketStart.getYear() + "-Q" + (((bucketStart.getMonthValue() - 1) / 3) + 1);
        };
    }

    private static long durationMinutes(LocalTime start, LocalTime end) {
        if (start == null || end == null) {
            return 0L;
        }
        return Math.max(Duration.between(start, end).toMinutes(), 0L);
    }

    private static String changeText(long previous, long current) {
        if (previous <= 0) {
            return current > 0 ? "新增" : "—";
        }
        double pct = (current - previous) * 100.0 / previous;
        double rounded = Math.round(pct * 10.0) / 10.0;
        if (rounded == 0.0) {
            return "0.0%";
        }
        return (rounded > 0 ? "+" : "") + String.format(Locale.ROOT, "%.1f", rounded) + "%";
    }

    private static final class Agg {
        long classes;
        long minutes;
        final Set<String> students = new HashSet<>();
        final Set<String> coaches = new HashSet<>();
        final Set<String> venues = new HashSet<>();

        void add(String studentKey, String coachKey, String venueKey, long mins) {
            classes++;
            minutes += mins;
            students.add(studentKey);
            coaches.add(coachKey);
            venues.add(venueKey);
        }
    }
}
