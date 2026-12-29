package edu.scau.mis.lwt.controller;

import edu.scau.mis.lwt.common.annotation.RequirePermission;
import edu.scau.mis.lwt.common.annotation.RequireRole;
import edu.scau.mis.lwt.common.result.Result;
import edu.scau.mis.lwt.report.ClassReportService;
import edu.scau.mis.lwt.report.TrendGranularity;
import edu.scau.mis.lwt.report.TrendSummary;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 管理员数据看板：上课趋势汇总（按周 / 按月 / 按季，Web 端选项按钮直接查看）。
 * <p>
 * 与导出（type=summary）共用 {@link edu.scau.mis.lwt.report.ClassTrendCalculator}，数字一致。
 * 统计口径与看板/导出一致：仅 completed 预约、按 booking.schedule_date 过滤；空档周期补 0。
 */
@RestController
@RequestMapping("/admin/stats")
@RequireRole("admin")
public class AdminTrendController {

    private final ClassReportService classReportService;

    public AdminTrendController(ClassReportService classReportService) {
        this.classReportService = classReportService;
    }

    /**
     * 上课趋势汇总。
     *
     * @param granularity 聚合粒度：week（自然周，周一~周日）/ month（自然月）/ quarter（自然季）/ day（自然日；导出兼容）
     * @param startDate   可选，开始日期（ISO yyyy-MM-dd）
     * @param endDate     可选，结束日期（ISO yyyy-MM-dd）
     */
    @GetMapping("/trend")
    @RequirePermission("admin:dashboard:view")
    public Result<TrendSummary> getTrend(
            @RequestParam(required = false, defaultValue = "month") String granularity,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        TrendGranularity g = TrendGranularity.fromCode(granularity);
        return Result.ok(classReportService.buildTrend(startDate, endDate, g));
    }
}
