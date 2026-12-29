package edu.scau.mis.lwt.controller;

import edu.scau.mis.lwt.common.annotation.RequirePermission;
import edu.scau.mis.lwt.common.annotation.RequireRole;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.security.PermissionCatalog;
import edu.scau.mis.lwt.report.ClassReportData;
import edu.scau.mis.lwt.report.ClassReportExcelWriter;
import edu.scau.mis.lwt.report.ClassReportService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * 管理员数据导出：上课统计 Excel 报表。
 * <p>
 * GET /admin/report/export?type=all|detail|summary&startDate=&endDate= 返回 .xlsx；
 * 统计筛选条件与数据看板一致；需要 admin:report:export 权限（仅管理员）。
 * <ul>
 *   <li>type=detail：每节课明细（日期、场地、上课时间、学生、教练）；</li>
 *   <li>type=summary：趋势汇总（趋势总览、按月汇总、按日汇总 + 场地/教练/学生统计）；</li>
 *   <li>type=all（默认，兼容）：完整报表（5 个工作表）。</li>
 * </ul>
 */
@RestController
@RequestMapping("/admin/report")
@RequireRole("admin")
public class AdminReportController {

    private static final DateTimeFormatter FILE_TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final ClassReportService classReportService;
    private final ClassReportExcelWriter excelWriter;

    public AdminReportController(ClassReportService classReportService,
                                 ClassReportExcelWriter excelWriter) {
        this.classReportService = classReportService;
        this.excelWriter = excelWriter;
    }

    /**
     * 导出上课统计 Excel（type=detail 每节课明细 / type=summary 趋势汇总 / type=all 完整报表）。
     *
     * @param type      导出类型：all（默认，完整报表）、detail（每节课明细）、summary（趋势汇总）
     * @param startDate 可选，统计开始日期（ISO yyyy-MM-dd）
     * @param endDate   可选，统计结束日期（ISO yyyy-MM-dd）
     */
    @GetMapping("/export")
    @RequirePermission(PermissionCatalog.ADMIN_REPORT_EXPORT)
    public ResponseEntity<byte[]> exportClassReport(
            @RequestParam(required = false, defaultValue = "all") String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestAttribute("userId") Long operatorId,
            @RequestAttribute(value = "username", required = false) String operatorUsername) {

        String mode = type == null ? "all" : type.trim().toLowerCase(Locale.ROOT);
        if (!mode.equals("all") && !mode.equals("detail") && !mode.equals("summary")) {
            throw new BusinessException(400, "type 只能为 all、detail、summary");
        }

        ClassReportData data = classReportService.buildReport(startDate, endDate, operatorId, operatorUsername);
        byte[] excel;
        String filenamePrefix;
        switch (mode) {
            case "detail" -> {
                excel = excelWriter.writeDetail(data);
                filenamePrefix = "LWT-上课明细-";
            }
            case "summary" -> {
                excel = excelWriter.writeSummary(data);
                filenamePrefix = "LWT-上课趋势汇总-";
            }
            default -> {
                excel = excelWriter.write(data);
                filenamePrefix = "LWT-上课统计报表-";
            }
        }

        String filename = filenamePrefix + data.fileRangeLabel() + "-"
                + data.getGeneratedAt().format(FILE_TIME_FMT) + ".xlsx";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(ClassReportExcelWriter.CONTENT_TYPE));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(filename, StandardCharsets.UTF_8).build());
        headers.setCacheControl("no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setContentLength(excel.length);
        return new ResponseEntity<>(excel, headers, HttpStatus.OK);
    }
}
