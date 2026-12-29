package edu.scau.mis.lwt.report;

import edu.scau.mis.lwt.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 上课统计 Excel 报表生成器（Apache POI，.xlsx 多工作表）。
 * <p>
 * 三种输出（同一统计口径：仅 completed、按 schedule_date 过滤）：
 * <ul>
 *   <li>{@link #write(ClassReportData)}：完整报表（5 个工作表：报表概览、场地/教练/学生统计、已上课明细）；</li>
 *   <li>{@link #writeDetail(ClassReportData)}：每节课明细（单表：日期、场地、上课时间、学生、教练）；</li>
 *   <li>{@link #writeSummary(ClassReportData)}：趋势汇总（趋势总览、按月汇总、按日汇总 + 场地/教练/学生统计）。</li>
 * </ul>
 * 纯数据构建，便于单元测试；不依赖数据库/HTTP。
 */
@Slf4j
@Component
public class ClassReportExcelWriter {

    public static final String SHEET_OVERVIEW = "报表概览";
    public static final String SHEET_VENUE = "场地使用统计";
    public static final String SHEET_COACH = "教练上课统计";
    public static final String SHEET_STUDENT = "学生上课统计";
    public static final String SHEET_DETAIL = "已上课明细";
    public static final String SHEET_DETAIL_ONLY = "上课明细";
    public static final String SHEET_TREND_OVERVIEW = "趋势总览";
    public static final String SHEET_WEEK = "按周汇总";
    public static final String SHEET_MONTHLY = "按月汇总";
    public static final String SHEET_QUARTER = "按季汇总";
    public static final String SHEET_DAILY = "按日汇总";

    public static final String CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private static final String FONT_NAME = "Microsoft YaHei";
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter D_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter T_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    /** 按日补零的最大跨度（天）与按月补零的最大跨度（月），避免极端长区间导出过大 */
    private static final long MAX_DAILY_FILL_DAYS = 366;
    private static final long MAX_MONTHLY_FILL_MONTHS = 120;

    private static final String TITLE = "羽毛球课程上课统计报表";
    private static final String SUBTITLE = "LWT 羽毛球课程预约系统 · 管理员数据看板导出";
    private static final String CALIBER =
            "仅统计状态为 completed（已上课）的预约；日期按上课日期 schedule_date 过滤；占比分母为筛选范围内已上课总次数。"
                    + "场地/教练/学生总数为全量原始总数（教练/学生仅启用账号），不受日期筛选影响。";

    private static final String[] SHEET_DESCRIPTIONS = {
            SHEET_VENUE + "：各场地在统计区间内的已上课次数、占已上课总次数比例（按次数降序）；含位置。",
            SHEET_COACH + "：各教练在统计区间内的已上课次数及占比；含用户名、手机号。",
            SHEET_STUDENT + "：各学生在统计区间内的已上课次数及占比；含用户名、手机号、学员分组、当前剩余课时。",
            SHEET_DETAIL + "：统计区间内状态为 completed 的预约逐条明细（按上课日期、开始时间、预约 ID 升序）。"
    };

    public byte[] write(ClassReportData data) {
        if (data == null) {
            throw new BusinessException(400, "报表数据为空");
        }
        String title = hasText(data.getTitle()) ? data.getTitle() : TITLE;
        LocalDateTime generatedAt = data.getGeneratedAt() == null ? LocalDateTime.now() : data.getGeneratedAt();
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            wb.getProperties().getCoreProperties().setTitle(title);
            wb.getProperties().getCoreProperties().setCreator("LWT Badminton Course Booking");
            wb.getProperties().getCoreProperties().setDescription("统计口径：仅 completed 预约；由系统自动生成。");
            Styles st = new Styles(wb);
            writeOverviewSheet(wb.createSheet(SHEET_OVERVIEW), st, data, title, generatedAt);
            writeVenueSheet(wb.createSheet(SHEET_VENUE), st, data);
            writeCoachSheet(wb.createSheet(SHEET_COACH), st, data);
            writeStudentSheet(wb.createSheet(SHEET_STUDENT), st, data);
            writeDetailSheet(wb.createSheet(SHEET_DETAIL), st, data);
            wb.setActiveSheet(0);
            wb.write(out);
            return out.toByteArray();
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("生成上课统计 Excel 报表失败", e);
            throw new BusinessException(500, "生成 Excel 报表失败，请稍后重试");
        }
    }

    /**
     * 导出“每节课明细”单表：序号、上课日期、场地、上课时间、学生、教练。
     * 仅统计 completed，按上课日期、开始时间、预约 ID 升序。
     */
    public byte[] writeDetail(ClassReportData data) {
        if (data == null) {
            throw new BusinessException(400, "报表数据为空");
        }
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            wb.getProperties().getCoreProperties().setTitle("每节课上课明细");
            wb.getProperties().getCoreProperties().setCreator("LWT Badminton Course Booking");
            wb.getProperties().getCoreProperties().setDescription("仅统计 completed 预约；每节课每名学生一行。");
            Styles st = new Styles(wb);
            writeDetailOnlySheet(wb.createSheet(SHEET_DETAIL_ONLY), st, data);
            wb.setActiveSheet(0);
            wb.write(out);
            return out.toByteArray();
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("生成每节课明细 Excel 失败", e);
            throw new BusinessException(500, "生成 Excel 报表失败，请稍后重试");
        }
    }

    /**
     * 导出“趋势汇总”工作簿：趋势总览、按月汇总、按日汇总 + 场地/教练/学生统计。
     * 月度/日度按时间升序补 0（区间过大时仅列有记录的时间点），含累计已上课次数与月度环比。
     */
    public byte[] writeSummary(ClassReportData data) {
        if (data == null) {
            throw new BusinessException(400, "报表数据为空");
        }
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            wb.getProperties().getCoreProperties().setTitle("上课趋势汇总");
            wb.getProperties().getCoreProperties().setCreator("LWT Badminton Course Booking");
            wb.getProperties().getCoreProperties().setDescription("仅统计 completed 预约；按日/按月汇总并补 0，用于趋势分析。");
            Styles st = new Styles(wb);
            TrendData trend = buildTrend(data);
            TrendSummary weekTrend = ClassTrendCalculator.summarize(data, TrendGranularity.WEEK);
            TrendSummary quarterTrend = ClassTrendCalculator.summarize(data, TrendGranularity.QUARTER);
            writeTrendOverviewSheet(wb.createSheet(SHEET_TREND_OVERVIEW), st, data, trend);
            writeWeekSheet(wb.createSheet(SHEET_WEEK), st, data, weekTrend);
            writeMonthlySheet(wb.createSheet(SHEET_MONTHLY), st, data, trend);
            writeQuarterSheet(wb.createSheet(SHEET_QUARTER), st, data, quarterTrend);
            writeDailySheet(wb.createSheet(SHEET_DAILY), st, data, trend);
            writeVenueSheet(wb.createSheet(SHEET_VENUE), st, data);
            writeCoachSheet(wb.createSheet(SHEET_COACH), st, data);
            writeStudentSheet(wb.createSheet(SHEET_STUDENT), st, data);
            wb.setActiveSheet(0);
            wb.write(out);
            return out.toByteArray();
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("生成上课趋势汇总 Excel 失败", e);
            throw new BusinessException(500, "生成 Excel 报表失败，请稍后重试");
        }
    }

    /* ==================== 报表概览 ==================== */

    private void writeOverviewSheet(Sheet sheet, Styles st, ClassReportData data, String title, LocalDateTime generatedAt) {
        sheet.setDisplayGridlines(false);
        sheet.setColumnWidth(0, 22 * 256 + 512);
        // 概览/说明列加宽：避免“统计口径/工作表说明”在 Excel/WPS 中被挤成多行或裁切
        sheet.setColumnWidth(1, 140 * 256 + 512);

        Row r0 = sheet.createRow(0);
        r0.setHeightInPoints(36);
        textCell(r0, 0, title, st.title);
        merge(sheet, 0, 0, 0, 1);

        Row r1 = sheet.createRow(1);
        r1.setHeightInPoints(20);
        textCell(r1, 0, SUBTITLE, st.subtitle);
        merge(sheet, 1, 1, 0, 1);

        sheet.createRow(2).setHeightInPoints(6);

        int row = 3;
        row = labelValueRow(sheet, row, "统计区间", data.rangeLabel(), st);
        row = labelValueRow(sheet, row, "导出时间", generatedAt.format(DT_FMT), st);
        row = labelValueRow(sheet, row, "导出人", hasText(data.getGeneratedBy()) ? data.getGeneratedBy() : "—", st);

        Row caliberRow = sheet.createRow(row++);
        caliberRow.setHeightInPoints(64);
        textCell(caliberRow, 0, "统计口径", st.label);
        Cell caliber = caliberRow.createCell(1);
        caliber.setCellValue(CALIBER);
        caliber.setCellStyle(st.textWrap);

        sheet.createRow(row++).setHeightInPoints(8);

        Row section1 = sheet.createRow(row++);
        section1.setHeightInPoints(24);
        textCell(section1, 0, "一、总体概览", st.section);
        merge(sheet, section1.getRowNum(), section1.getRowNum(), 0, 1);

        Row metricHead = sheet.createRow(row++);
        metricHead.setHeightInPoints(24);
        textCell(metricHead, 0, "指标", st.header);
        textCell(metricHead, 1, "数值", st.header);

        row = metricRow(sheet, row, "已上课总次数（completed）", data.getTotalClasses(), st);
        row = metricRow(sheet, row, "有上课记录的场地数", data.getActiveVenues(), st);
        row = metricRow(sheet, row, "有上课记录的教练数", data.getActiveCoaches(), st);
        row = metricRow(sheet, row, "有上课记录的学生数", data.getActiveStudents(), st);
        row = metricRow(sheet, row, "场地总数（全量原始总数）", data.getTotalVenues(), st);
        row = metricRow(sheet, row, "教练总数（启用账号）", data.getTotalCoaches(), st);
        row = metricRow(sheet, row, "学生总数（启用账号）", data.getTotalStudents(), st);

        sheet.createRow(row++).setHeightInPoints(8);

        Row section2 = sheet.createRow(row++);
        section2.setHeightInPoints(24);
        textCell(section2, 0, "二、工作表说明", st.section);
        merge(sheet, section2.getRowNum(), section2.getRowNum(), 0, 1);

        for (String desc : SHEET_DESCRIPTIONS) {
            Row descRow = sheet.createRow(row++);
            descRow.setHeightInPoints(30);
            String name = desc.substring(0, desc.indexOf('：'));
            String body = desc.substring(desc.indexOf('：') + 1);
            textCell(descRow, 0, name, st.label);
            Cell cell = descRow.createCell(1);
            cell.setCellValue(body);
            cell.setCellStyle(st.textWrap);
        }

        sheet.createRow(row++).setHeightInPoints(8);
        Row noteRow = sheet.createRow(row);
        noteRow.setHeightInPoints(50);
        textCell(noteRow, 0,
                "说明：本报表由系统根据当前数据自动生成，统计范围与管理员数据看板当前日期筛选一致。"
                        + "如需按日期统计，请在看板选择“当日/本周/本月/本季”或日期范围后重新导出。"
                        + "已上课明细可用于核对统计数字；若筛选范围内暂无已上课记录，概览数值为 0，明细表为空。",
                st.note);
        merge(sheet, noteRow.getRowNum(), noteRow.getRowNum(), 0, 1);
        sheet.createFreezePane(0, 2);
    }

    private int labelValueRow(Sheet sheet, int rowIdx, String label, String value, Styles st) {
        Row row = sheet.createRow(rowIdx);
        row.setHeightInPoints(22);
        textCell(row, 0, label, st.label);
        Cell cell = row.createCell(1);
        cell.setCellValue(value == null ? "—" : value);
        cell.setCellStyle(st.text);
        return rowIdx + 1;
    }

    private int metricRow(Sheet sheet, int rowIdx, String label, long value, Styles st) {
        Row row = sheet.createRow(rowIdx);
        row.setHeightInPoints(22);
        textCell(row, 0, label, st.label);
        Cell cell = row.createCell(1);
        cell.setCellValue(value);
        cell.setCellStyle(st.number);
        return rowIdx + 1;
    }

    /* ==================== 场地使用统计 ==================== */

    private void writeVenueSheet(Sheet sheet, Styles st, ClassReportData data) {
        sheet.setDisplayGridlines(false);
        setWidths(sheet, 6, 24, 30, 14, 16);
        List<ClassReportData.VenueRow> rows = nullSafe(data.getVenues());
        String subtitle = "统计区间：" + data.rangeLabel() + "　｜　仅统计已上课（completed）　｜　共 "
                + rows.size() + " 个场地、已上课 " + data.getTotalClasses() + " 次";
        int headerIdx = heading(sheet, st, "场地使用统计", subtitle, 4);
        headerRow(sheet, st, headerIdx, "序号", "场地名称", "位置", "已上课次数", "占已上课比例");
        int start = headerIdx + 1;

        if (rows.isEmpty()) {
            emptyRow(sheet, st, start, 4, "筛选范围内暂无已上课场地记录");
            sheet.createFreezePane(0, start);
            return;
        }

        int idx = 1;
        for (ClassReportData.VenueRow v : rows) {
            Row row = sheet.createRow(start + idx - 1);
            row.setHeightInPoints(20);
            numberCell(row, 0, idx, st.number);
            textCell(row, 1, orDash(v.getVenueName()), st.text);
            textCell(row, 2, orDash(v.getLocation()), st.text);
            numberCell(row, 3, v.getUsageCount(), st.number);
            percentCell(row, 4, v.getShare(), st.percent);
            idx++;
        }

        int totalIdx = start + rows.size();
        Row total = sheet.createRow(totalIdx);
        total.setHeightInPoints(22);
        textCell(total, 0, "合计", st.totalText);
        textCell(total, 1, "共 " + rows.size() + " 个场地", st.totalText);
        textCell(total, 2, "", st.totalText);
        numberCell(total, 3, data.getTotalClasses(), st.totalNumber);
        percentCell(total, 4, data.getTotalClasses() > 0 ? 100.0 : 0.0, st.totalPercent);

        sheet.createFreezePane(0, start);
        sheet.setAutoFilter(new CellRangeAddress(headerIdx, start + rows.size() - 1, 0, 4));
    }

    /* ==================== 教练上课统计 ==================== */

    private void writeCoachSheet(Sheet sheet, Styles st, ClassReportData data) {
        sheet.setDisplayGridlines(false);
        setWidths(sheet, 6, 18, 18, 16, 14, 16);
        List<ClassReportData.CoachRow> rows = nullSafe(data.getCoaches());
        String subtitle = "统计区间：" + data.rangeLabel() + "　｜　仅统计已上课（completed）　｜　共 "
                + rows.size() + " 名教练、已上课 " + data.getTotalClasses() + " 次";
        int headerIdx = heading(sheet, st, "教练上课统计", subtitle, 5);
        headerRow(sheet, st, headerIdx, "序号", "教练姓名", "用户名", "手机号", "已上课次数", "占已上课比例");
        int start = headerIdx + 1;

        if (rows.isEmpty()) {
            emptyRow(sheet, st, start, 5, "筛选范围内暂无已上课教练记录");
            sheet.createFreezePane(0, start);
            return;
        }

        int idx = 1;
        for (ClassReportData.CoachRow c : rows) {
            Row row = sheet.createRow(start + idx - 1);
            row.setHeightInPoints(20);
            numberCell(row, 0, idx, st.number);
            textCell(row, 1, orDash(c.getCoachName()), st.text);
            textCell(row, 2, orDash(c.getUsername()), st.text);
            textCell(row, 3, orDash(c.getPhone()), st.textCenter);
            numberCell(row, 4, c.getClassCount(), st.number);
            percentCell(row, 5, c.getShare(), st.percent);
            idx++;
        }

        int totalIdx = start + rows.size();
        Row total = sheet.createRow(totalIdx);
        total.setHeightInPoints(22);
        textCell(total, 0, "合计", st.totalText);
        textCell(total, 1, "共 " + rows.size() + " 名教练", st.totalText);
        textCell(total, 2, "", st.totalText);
        textCell(total, 3, "", st.totalText);
        numberCell(total, 4, data.getTotalClasses(), st.totalNumber);
        percentCell(total, 5, data.getTotalClasses() > 0 ? 100.0 : 0.0, st.totalPercent);

        sheet.createFreezePane(0, start);
        sheet.setAutoFilter(new CellRangeAddress(headerIdx, start + rows.size() - 1, 0, 5));
    }

    /* ==================== 学生上课统计 ==================== */

    private void writeStudentSheet(Sheet sheet, Styles st, ClassReportData data) {
        sheet.setDisplayGridlines(false);
        setWidths(sheet, 6, 18, 18, 16, 14, 12, 14, 16);
        List<ClassReportData.StudentRow> rows = nullSafe(data.getStudents());
        String subtitle = "统计区间：" + data.rangeLabel() + "　｜　仅统计已上课（completed）　｜　共 "
                + rows.size() + " 名学生、已上课 " + data.getTotalClasses() + " 次";
        int headerIdx = heading(sheet, st, "学生上课统计", subtitle, 7);
        headerRow(sheet, st, headerIdx, "序号", "学生姓名", "用户名", "手机号", "学员分组", "剩余课时", "已上课次数", "占已上课比例");
        int start = headerIdx + 1;

        if (rows.isEmpty()) {
            emptyRow(sheet, st, start, 7, "筛选范围内暂无已上课学生记录");
            sheet.createFreezePane(0, start);
            return;
        }

        int idx = 1;
        for (ClassReportData.StudentRow s : rows) {
            Row row = sheet.createRow(start + idx - 1);
            row.setHeightInPoints(20);
            numberCell(row, 0, idx, st.number);
            textCell(row, 1, orDash(s.getStudentName()), st.text);
            textCell(row, 2, orDash(s.getUsername()), st.text);
            textCell(row, 3, orDash(s.getPhone()), st.textCenter);
            textCell(row, 4, orDash(s.getGroupName()), st.textCenter);
            if (s.getRemainingHours() == null) {
                textCell(row, 5, "—", st.textCenter);
            } else {
                numberCell(row, 5, s.getRemainingHours(), st.number);
            }
            numberCell(row, 6, s.getClassCount(), st.number);
            percentCell(row, 7, s.getShare(), st.percent);
            idx++;
        }

        int totalIdx = start + rows.size();
        Row total = sheet.createRow(totalIdx);
        total.setHeightInPoints(22);
        textCell(total, 0, "合计", st.totalText);
        textCell(total, 1, "共 " + rows.size() + " 名学生", st.totalText);
        for (int c = 2; c <= 5; c++) {
            textCell(total, c, "", st.totalText);
        }
        numberCell(total, 6, data.getTotalClasses(), st.totalNumber);
        percentCell(total, 7, data.getTotalClasses() > 0 ? 100.0 : 0.0, st.totalPercent);

        sheet.createFreezePane(0, start);
        sheet.setAutoFilter(new CellRangeAddress(headerIdx, start + rows.size() - 1, 0, 7));
    }

    /* ==================== 已上课明细 ==================== */

    private void writeDetailSheet(Sheet sheet, Styles st, ClassReportData data) {
        sheet.setDisplayGridlines(false);
        setWidths(sheet, 6, 13, 10, 10, 22, 26, 14, 14, 10, 10);
        List<ClassReportData.ClassDetailRow> rows = nullSafe(data.getDetails());
        String subtitle = "统计区间：" + data.rangeLabel()
                + "　｜　仅统计已上课（completed）　｜　按上课日期、开始时间、预约 ID 升序　｜　共 " + rows.size() + " 条";
        int headerIdx = heading(sheet, st, "已上课明细", subtitle, 9);
        headerRow(sheet, st, headerIdx, "序号", "上课日期", "开始时间", "结束时间", "场地", "位置", "教练", "学生", "状态", "预约ID");
        int start = headerIdx + 1;

        if (rows.isEmpty()) {
            emptyRow(sheet, st, start, 9, "筛选范围内暂无已上课记录");
            sheet.createFreezePane(0, start);
            return;
        }

        int idx = 1;
        for (ClassReportData.ClassDetailRow d : rows) {
            Row row = sheet.createRow(start + idx - 1);
            row.setHeightInPoints(20);
            numberCell(row, 0, idx, st.number);
            textCell(row, 1, d.getScheduleDate() == null ? "—" : d.getScheduleDate().format(D_FMT), st.textCenter);
            textCell(row, 2, d.getStartTime() == null ? "—" : d.getStartTime().format(T_FMT), st.textCenter);
            textCell(row, 3, d.getEndTime() == null ? "—" : d.getEndTime().format(T_FMT), st.textCenter);
            textCell(row, 4, orDash(d.getVenueName()), st.text);
            textCell(row, 5, orDash(d.getLocation()), st.text);
            textCell(row, 6, orDash(d.getCoachName()), st.text);
            textCell(row, 7, orDash(d.getStudentName()), st.text);
            textCell(row, 8, orDash(d.getStatus()), st.textCenter);
            if (d.getBookingId() == null) {
                textCell(row, 9, "—", st.textCenter);
            } else {
                numberCell(row, 9, d.getBookingId(), st.number);
            }
            idx++;
        }

        sheet.createFreezePane(0, start);
        sheet.setAutoFilter(new CellRangeAddress(headerIdx, start + rows.size() - 1, 0, 9));
    }

    /* ==================== 每节课明细（单表：日期/场地/上课时间/学生/教练） ==================== */

    private void writeDetailOnlySheet(Sheet sheet, Styles st, ClassReportData data) {
        sheet.setDisplayGridlines(false);
        setWidths(sheet, 6, 13, 26, 18, 16, 16);
        List<ClassReportData.ClassDetailRow> rows = nullSafe(data.getDetails());
        String subtitle = "统计区间：" + data.rangeLabel()
                + "　｜　仅统计已上课（completed）　｜　每节课每名学生一行　｜　按上课日期、开始时间、预约 ID 升序　｜　共 "
                + rows.size() + " 条";
        int headerIdx = heading(sheet, st, "每节课上课明细", subtitle, 5);
        headerRow(sheet, st, headerIdx, "序号", "上课日期", "场地", "上课时间", "学生", "教练");
        int start = headerIdx + 1;

        if (rows.isEmpty()) {
            emptyRow(sheet, st, start, 5, "筛选范围内暂无已上课记录");
            sheet.createFreezePane(0, start);
            return;
        }

        int idx = 1;
        for (ClassReportData.ClassDetailRow d : rows) {
            Row row = sheet.createRow(start + idx - 1);
            row.setHeightInPoints(20);
            numberCell(row, 0, idx, st.number);
            textCell(row, 1, d.getScheduleDate() == null ? "—" : d.getScheduleDate().format(D_FMT), st.textCenter);
            textCell(row, 2, orDash(d.getVenueName()), st.text);
            textCell(row, 3, timeRange(d.getStartTime(), d.getEndTime()), st.textCenter);
            textCell(row, 4, orDash(d.getStudentName()), st.text);
            textCell(row, 5, orDash(d.getCoachName()), st.text);
            idx++;
        }

        sheet.createFreezePane(0, start);
        sheet.setAutoFilter(new CellRangeAddress(headerIdx, start + rows.size() - 1, 0, 5));
    }

    private static String timeRange(LocalTime start, LocalTime end) {
        if (start == null && end == null) {
            return "—";
        }
        if (start == null) {
            return "至 " + end.format(T_FMT);
        }
        if (end == null) {
            return start.format(T_FMT);
        }
        return start.format(T_FMT) + "-" + end.format(T_FMT);
    }

    /* ==================== 趋势汇总 ==================== */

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

    private static final class DailyRow {
        LocalDate date;
        long classes;
        int students;
        int coaches;
        int venues;
        long minutes;
        long cumulative;
    }

    private static final class MonthlyRow {
        YearMonth month;
        long classes;
        int students;
        int coaches;
        int venues;
        long minutes;
        long cumulative;
        String mom;
    }

    private static final class TrendData {
        final List<DailyRow> daily = new ArrayList<>();
        final List<MonthlyRow> monthly = new ArrayList<>();
        long totalMinutes;
        int activeDays;
        int activeMonths;
        DailyRow peakDay;
        MonthlyRow peakMonth;
        String dailyNote = "";
        String monthlyNote = "";
    }

    private TrendData buildTrend(ClassReportData data) {
        TrendData trend = new TrendData();
        List<ClassReportData.ClassDetailRow> details = new ArrayList<>(nullSafe(data.getDetails()));
        details.sort(Comparator
                .comparing(ClassReportData.ClassDetailRow::getScheduleDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(ClassReportData.ClassDetailRow::getStartTime, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(ClassReportData.ClassDetailRow::getBookingId, Comparator.nullsLast(Comparator.naturalOrder())));

        LocalDate minDate = null;
        LocalDate maxDate = null;
        Map<LocalDate, Agg> dailyAgg = new TreeMap<>();
        Map<YearMonth, Agg> monthlyAgg = new TreeMap<>();
        long totalMinutes = 0;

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
            dailyAgg.computeIfAbsent(date, k -> new Agg()).add(studentKey, coachKey, venueKey, mins);
            monthlyAgg.computeIfAbsent(YearMonth.from(date), k -> new Agg()).add(studentKey, coachKey, venueKey, mins);
        }

        trend.totalMinutes = totalMinutes;
        trend.activeDays = dailyAgg.size();
        trend.activeMonths = monthlyAgg.size();

        // ---- 日范围：给定范围优先；只给一边时另一边延伸到有数据的最晚/最早；全空时取数据最小~最大日期 ----
        LocalDate dayStart = null;
        LocalDate dayEnd = null;
        if (data.getStartDate() != null && data.getEndDate() != null) {
            dayStart = data.getStartDate();
            dayEnd = data.getEndDate();
        } else if (data.getStartDate() != null) {
            dayStart = data.getStartDate();
            dayEnd = maxDate != null && maxDate.isAfter(dayStart) ? maxDate : dayStart;
        } else if (data.getEndDate() != null) {
            dayEnd = data.getEndDate();
            dayStart = minDate != null && minDate.isBefore(dayEnd) ? minDate : dayEnd;
        } else if (minDate != null && maxDate != null) {
            dayStart = minDate;
            dayEnd = maxDate;
        }
        if (dayStart != null && dayEnd != null) {
            long spanDays = ChronoUnit.DAYS.between(dayStart, dayEnd) + 1;
            if (spanDays <= MAX_DAILY_FILL_DAYS) {
                for (LocalDate d = dayStart; !d.isAfter(dayEnd); d = d.plusDays(1)) {
                    trend.daily.add(toDailyRow(d, dailyAgg.get(d)));
                }
            } else {
                for (Map.Entry<LocalDate, Agg> e : dailyAgg.entrySet()) {
                    trend.daily.add(toDailyRow(e.getKey(), e.getValue()));
                }
                trend.dailyNote = "区间超过 " + MAX_DAILY_FILL_DAYS + " 天，按日仅列有上课记录的日期";
            }
        } else {
            trend.dailyNote = "暂无已上课记录";
        }
        long cum = 0;
        DailyRow peakDay = null;
        for (DailyRow r : trend.daily) {
            cum += r.classes;
            r.cumulative = cum;
            if (r.classes > 0 && (peakDay == null || r.classes > peakDay.classes)) {
                peakDay = r;
            }
        }
        trend.peakDay = peakDay;

        // ---- 月范围：同规则 ----
        YearMonth monthStart = null;
        YearMonth monthEnd = null;
        if (data.getStartDate() != null && data.getEndDate() != null) {
            monthStart = YearMonth.from(data.getStartDate());
            monthEnd = YearMonth.from(data.getEndDate());
        } else if (data.getStartDate() != null) {
            monthStart = YearMonth.from(data.getStartDate());
            YearMonth dataMax = maxDate == null ? null : YearMonth.from(maxDate);
            monthEnd = dataMax != null && dataMax.isAfter(monthStart) ? dataMax : monthStart;
        } else if (data.getEndDate() != null) {
            monthEnd = YearMonth.from(data.getEndDate());
            YearMonth dataMin = minDate == null ? null : YearMonth.from(minDate);
            monthStart = dataMin != null && dataMin.isBefore(monthEnd) ? dataMin : monthEnd;
        } else if (minDate != null && maxDate != null) {
            monthStart = YearMonth.from(minDate);
            monthEnd = YearMonth.from(maxDate);
        }
        if (monthStart != null && monthEnd != null) {
            long spanMonths = ChronoUnit.MONTHS.between(monthStart, monthEnd) + 1;
            List<YearMonth> months = new ArrayList<>();
            if (spanMonths <= MAX_MONTHLY_FILL_MONTHS) {
                for (YearMonth m = monthStart; !m.isAfter(monthEnd); m = m.plusMonths(1)) {
                    months.add(m);
                }
            } else {
                months.addAll(monthlyAgg.keySet());
                trend.monthlyNote = "区间超过 " + MAX_MONTHLY_FILL_MONTHS + " 个月，按月仅列有上课记录的月份";
            }
            Map<YearMonth, Long> classByMonth = new HashMap<>();
            for (YearMonth m : months) {
                Agg a = monthlyAgg.get(m);
                classByMonth.put(m, a == null ? 0L : a.classes);
            }
            long mCum = 0;
            MonthlyRow peakMonth = null;
            for (YearMonth m : months) {
                Agg a = monthlyAgg.get(m);
                MonthlyRow r = new MonthlyRow();
                r.month = m;
                r.classes = a == null ? 0L : a.classes;
                r.students = a == null ? 0 : a.students.size();
                r.coaches = a == null ? 0 : a.coaches.size();
                r.venues = a == null ? 0 : a.venues.size();
                r.minutes = a == null ? 0L : a.minutes;
                mCum += r.classes;
                r.cumulative = mCum;
                // 输出区间内的第一个月没有同窗口的上月基线，环比记 “—”；之后才做环比（上月 0 → 新增 / -100.0% 等）
                r.mom = m.equals(months.get(0))
                        ? "—"
                        : momText(classByMonth.getOrDefault(m.minusMonths(1), 0L), r.classes);
                if (r.classes > 0 && (peakMonth == null || r.classes > peakMonth.classes)) {
                    peakMonth = r;
                }
                trend.monthly.add(r);
            }
            trend.peakMonth = peakMonth;
        } else {
            trend.monthlyNote = "暂无已上课记录";
        }

        return trend;
    }

    private static DailyRow toDailyRow(LocalDate date, Agg a) {
        DailyRow r = new DailyRow();
        r.date = date;
        r.classes = a == null ? 0L : a.classes;
        r.students = a == null ? 0 : a.students.size();
        r.coaches = a == null ? 0 : a.coaches.size();
        r.venues = a == null ? 0 : a.venues.size();
        r.minutes = a == null ? 0L : a.minutes;
        return r;
    }

    private static long durationMinutes(LocalTime start, LocalTime end) {
        if (start == null || end == null) {
            return 0L;
        }
        long mins = Duration.between(start, end).toMinutes();
        return Math.max(mins, 0L);
    }

    private static String momText(long previous, long current) {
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

    private static String weekdayCn(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        return switch (dow) {
            case MONDAY -> "周一";
            case TUESDAY -> "周二";
            case WEDNESDAY -> "周三";
            case THURSDAY -> "周四";
            case FRIDAY -> "周五";
            case SATURDAY -> "周六";
            case SUNDAY -> "周日";
        };
    }

    private static String avgText(long total, int count) {
        if (count <= 0) {
            return "—";
        }
        return String.format(Locale.ROOT, "%.1f", (double) total / count);
    }

    private static String peakDayText(DailyRow peak) {
        return peak == null ? "—" : peak.date.format(D_FMT) + "（" + peak.classes + " 次）";
    }

    private static String peakMonthText(MonthlyRow peak) {
        return peak == null ? "—" : peak.month.format(MONTH_FMT) + "（" + peak.classes + " 次）";
    }

    private void writeTrendOverviewSheet(Sheet sheet, Styles st, ClassReportData data, TrendData trend) {
        sheet.setDisplayGridlines(false);
        sheet.setColumnWidth(0, 26 * 256 + 512);
        // 趋势总览的“统计口径/工作表说明”说明列加宽，避免窄列多行挤在一起
        sheet.setColumnWidth(1, 160 * 256 + 512);

        Row r0 = sheet.createRow(0);
        r0.setHeightInPoints(36);
        textCell(r0, 0, "上课趋势汇总", st.title);
        merge(sheet, 0, 0, 0, 1);

        Row r1 = sheet.createRow(1);
        r1.setHeightInPoints(20);
        textCell(r1, 0, SUBTITLE + " · 趋势汇总（按周/按月/按季/按日，用于看趋势）", st.subtitle);
        merge(sheet, 1, 1, 0, 1);
        sheet.createRow(2).setHeightInPoints(6);

        int row = 3;
        row = labelValueRow(sheet, row, "统计区间", data.rangeLabel(), st);
        row = labelValueRow(sheet, row, "导出时间", (data.getGeneratedAt() == null ? LocalDateTime.now() : data.getGeneratedAt()).format(DT_FMT), st);
        row = labelValueRow(sheet, row, "导出人", hasText(data.getGeneratedBy()) ? data.getGeneratedBy() : "—", st);

        Row caliberRow = sheet.createRow(row++);
        caliberRow.setHeightInPoints(88);
        textCell(caliberRow, 0, "统计口径", st.label);
        Cell caliber = caliberRow.createCell(1);
        caliber.setCellValue(CALIBER
                + "趋势汇总中：按周/按月/按季/按日归属到 booking.schedule_date 所在自然周（周一~周日）/自然月/自然季/自然日；区间内无课的周期补 0（区间过大时仅列有记录的周期，见各表副标题）；"
                + "环比 = 本周期已上课次数相对上一自然周期（首期无基线记 “—”）；总上课时长按 booking.start_time~end_time 计算；学生/教练/场地数均为去重计数。");
        caliber.setCellStyle(st.textWrap);

        sheet.createRow(row++).setHeightInPoints(8);

        Row section1 = sheet.createRow(row++);
        section1.setHeightInPoints(24);
        textCell(section1, 0, "一、总体概览", st.section);
        merge(sheet, section1.getRowNum(), section1.getRowNum(), 0, 1);

        Row metricHead = sheet.createRow(row++);
        metricHead.setHeightInPoints(24);
        textCell(metricHead, 0, "指标", st.header);
        textCell(metricHead, 1, "数值", st.header);

        row = metricRow(sheet, row, "已上课总次数（completed）", data.getTotalClasses(), st);
        row = metricRow(sheet, row, "上课学生数（去重）", data.getActiveStudents(), st);
        row = metricRow(sheet, row, "上课教练数（去重）", data.getActiveCoaches(), st);
        row = metricRow(sheet, row, "使用场地数（去重）", data.getActiveVenues(), st);
        row = metricRow(sheet, row, "有课天数", trend.activeDays, st);
        row = metricRow(sheet, row, "有课月份数", trend.activeMonths, st);
        row = metricRow(sheet, row, "总上课时长（分钟）", trend.totalMinutes, st);
        row = metricTextRow(sheet, row, "日均上课次数（按有课天数）", avgText(data.getTotalClasses(), trend.activeDays), st);
        row = metricTextRow(sheet, row, "月均上课次数（按有课月份）", avgText(data.getTotalClasses(), trend.activeMonths), st);
        row = metricTextRow(sheet, row, "单日最高", peakDayText(trend.peakDay), st);
        row = metricTextRow(sheet, row, "单月最高", peakMonthText(trend.peakMonth), st);
        row = metricRow(sheet, row, "场地总数（全量原始总数）", data.getTotalVenues(), st);
        row = metricRow(sheet, row, "教练总数（启用账号）", data.getTotalCoaches(), st);
        row = metricRow(sheet, row, "学生总数（启用账号）", data.getTotalStudents(), st);

        sheet.createRow(row++).setHeightInPoints(8);

        Row section2 = sheet.createRow(row++);
        section2.setHeightInPoints(24);
        textCell(section2, 0, "二、工作表说明", st.section);
        merge(sheet, section2.getRowNum(), section2.getRowNum(), 0, 1);

        String[][] descriptions = {
                {"按周汇总", "周次（如 2026-W36）、起止日期（周一~周日）、已上课次数、上课学生数、上课教练数、使用场地数、总上课时长（分钟）、累计已上课次数、环比变化、备注；按自然周升序，空档周补 0（区间过大时仅列有记录周）；首周无上期基线，环比记 “—”。"},
                {"按月汇总", "月份、已上课次数、上课学生数、上课教练数、使用场地数、总上课时长（分钟）、累计已上课次数、环比变化、备注；按自然月升序，空档月补 0（区间过大时仅列有记录月份）；首月无上月基线，环比记 “—”。"},
                {"按季汇总", "季度（如 2026-Q3）、起止日期（自然季度）、已上课次数、上课学生数、上课教练数、使用场地数、总上课时长（分钟）、累计已上课次数、环比变化、备注；按自然季升序，空档季补 0（区间过大时仅列有记录季）；首季无上期基线，环比记 “—”。"},
                {"按日汇总", "日期、星期、已上课次数、上课学生数、上课教练数、使用场地数、总上课时长（分钟）、累计已上课次数；按日期升序，空档日补 0（区间超过 " + MAX_DAILY_FILL_DAYS + " 天时仅列有记录日期）。"},
                {"场地使用统计", "各场地在统计区间内的已上课次数与占比（降序）；明细见“每节课上课明细”导出。"},
                {"教练上课统计", "各教练在统计区间内的已上课次数与占比（降序）；含用户名/手机号。"},
                {"学生上课统计", "各学生在统计区间内的已上课次数与占比（降序）；含用户名/手机号/学员分组/剩余课时。"}
        };
        for (String[] d : descriptions) {
            Row descRow = sheet.createRow(row++);
            descRow.setHeightInPoints(38);
            textCell(descRow, 0, d[0], st.label);
            Cell cell = descRow.createCell(1);
            cell.setCellValue(d[1]);
            cell.setCellStyle(st.textWrap);
        }

        sheet.createRow(row++).setHeightInPoints(8);
        Row section3 = sheet.createRow(row++);
        section3.setHeightInPoints(24);
        textCell(section3, 0, "三、看趋势建议", st.section);
        merge(sheet, section3.getRowNum(), section3.getRowNum(), 0, 1);
        Row tipRow = sheet.createRow(row++);
        tipRow.setHeightInPoints(56);
        textCell(tipRow, 0,
                "在“按周汇总/按月汇总/按季汇总”选中“周期 + 已上课次数/上课学生数/总上课时长”等列，插入折线图或柱状图即可看到周/月/季趋势与环比；"
                        + "“按日汇总”已对区间内日期补 0，适合做日趋势/峰值分析；" 
                        + "如需核对每节课明细，请使用看板的“导出上课明细”。",
                st.note);
        merge(sheet, tipRow.getRowNum(), tipRow.getRowNum(), 0, 1);

        sheet.createRow(row).setHeightInPoints(6);
        sheet.createFreezePane(0, 2);
    }

    private int metricTextRow(Sheet sheet, int rowIdx, String label, String value, Styles st) {
        Row row = sheet.createRow(rowIdx);
        row.setHeightInPoints(22);
        textCell(row, 0, label, st.label);
        Cell cell = row.createCell(1);
        cell.setCellValue(value == null ? "—" : value);
        cell.setCellStyle(st.text);
        return rowIdx + 1;
    }

    /* ---- 按周 / 按季汇总（与 Web 趋势接口共用 ClassTrendCalculator） ---- */

    private void writeWeekSheet(Sheet sheet, Styles st, ClassReportData data, TrendSummary summary) {
        writePeriodBucketSheet(sheet, st, data, summary, "按周趋势汇总", "周次", "周",
                "自然周（周一~周日），空档周补 0",
                new int[]{12, 26, 14, 14, 14, 16, 18, 16, 14, 24});
    }

    private void writeQuarterSheet(Sheet sheet, Styles st, ClassReportData data, TrendSummary summary) {
        writePeriodBucketSheet(sheet, st, data, summary, "按季趋势汇总", "季度", "季",
                "自然季度（Q1 1-3月 / Q2 4-6月 / Q3 7-9月 / Q4 10-12月），空档季补 0",
                new int[]{12, 26, 14, 14, 14, 16, 18, 16, 14, 24});
    }

    private void writePeriodBucketSheet(Sheet sheet, Styles st, ClassReportData data, TrendSummary summary,
                                       String sheetTitle, String periodHeader, String unitCn, String zeroNote,
                                       int[] widths) {
        sheet.setDisplayGridlines(false);
        setWidths(sheet, widths);
        List<TrendBucket> rows = summary == null || summary.getBuckets() == null
                ? Collections.emptyList() : summary.getBuckets();
        String subtitle = "统计区间：" + data.rangeLabel() + "　｜　仅统计已上课（completed）　｜　" + zeroNote
                + "　｜　共 " + rows.size() + " 个" + unitCn + "（有课 " + (summary == null ? 0 : summary.getActiveBuckets()) + " 个）"
                + (summary != null && hasText(summary.getNote()) ? "　｜　" + summary.getNote() : "");
        int headerIdx = heading(sheet, st, sheetTitle, subtitle, 9);
        headerRow(sheet, st, headerIdx, periodHeader, "起止日期", "已上课次数", "上课学生数", "上课教练数",
                "使用场地数", "总上课时长（分钟）", "累计已上课次数", "环比变化", "备注");
        int start = headerIdx + 1;
        if (rows.isEmpty()) {
            emptyRow(sheet, st, start, 9, "筛选范围内暂无已上课记录");
            sheet.createFreezePane(0, start);
            return;
        }
        int idx = 1;
        for (TrendBucket b : rows) {
            Row row = sheet.createRow(start + idx - 1);
            row.setHeightInPoints(20);
            textCell(row, 0, b.getPeriod(), st.textCenter);
            textCell(row, 1, orDash(b.getStartDate()) + " ~ " + orDash(b.getEndDate()), st.textCenter);
            numberCell(row, 2, b.getClassCount(), st.number);
            numberCell(row, 3, b.getStudentCount(), st.number);
            numberCell(row, 4, b.getCoachCount(), st.number);
            numberCell(row, 5, b.getVenueCount(), st.number);
            numberCell(row, 6, b.getTotalMinutes(), st.number);
            numberCell(row, 7, b.getCumulativeCount(), st.number);
            textCell(row, 8, orDash(b.getChange()), st.textCenter);
            textCell(row, 9, b.getClassCount() == 0 ? ("该" + unitCn + "无已上课记录") : "", st.textCenter);
            idx++;
        }
        int totalIdx = start + rows.size();
        Row total = sheet.createRow(totalIdx);
        total.setHeightInPoints(22);
        textCell(total, 0, "合计", st.totalText);
        textCell(total, 1, "", st.totalText);
        numberCell(total, 2, summary.getTotalClasses(), st.totalNumber);
        numberCell(total, 3, summary.getTotalStudents(), st.totalNumber);
        numberCell(total, 4, summary.getTotalCoaches(), st.totalNumber);
        numberCell(total, 5, summary.getTotalVenues(), st.totalNumber);
        numberCell(total, 6, summary.getTotalMinutes(), st.totalNumber);
        textCell(total, 7, "", st.totalText);
        textCell(total, 8, "", st.totalText);
        textCell(total, 9, "去重口径", st.totalText);
        sheet.createFreezePane(0, start);
        sheet.setAutoFilter(new CellRangeAddress(headerIdx, start + rows.size() - 1, 0, 9));
    }

    private void writeMonthlySheet(Sheet sheet, Styles st, ClassReportData data, TrendData trend) {
        sheet.setDisplayGridlines(false);
        // 末列“备注”加宽（“当月无已上课记录”不折行）
        setWidths(sheet, 12, 14, 14, 14, 16, 18, 16, 14, 24);
        List<MonthlyRow> rows = trend.monthly;
        String subtitle = "统计区间：" + data.rangeLabel() + "　｜　仅统计已上课（completed）　｜　空档月份补 0（如有）　｜　共 "
                + rows.size() + " 个月（有课 " + trend.activeMonths + " 个月）"
                + (hasText(trend.monthlyNote) ? "　｜　" + trend.monthlyNote : "");
        int headerIdx = heading(sheet, st, "按月趋势汇总", subtitle, 8);
        headerRow(sheet, st, headerIdx, "月份", "已上课次数", "上课学生数", "上课教练数", "使用场地数", "总上课时长（分钟）", "累计已上课次数", "环比变化", "备注");
        int start = headerIdx + 1;
        if (rows.isEmpty()) {
            emptyRow(sheet, st, start, 8, "筛选范围内暂无已上课记录");
            sheet.createFreezePane(0, start);
            return;
        }
        int idx = 1;
        for (MonthlyRow m : rows) {
            Row row = sheet.createRow(start + idx - 1);
            row.setHeightInPoints(20);
            textCell(row, 0, m.month.format(MONTH_FMT), st.textCenter);
            numberCell(row, 1, m.classes, st.number);
            numberCell(row, 2, m.students, st.number);
            numberCell(row, 3, m.coaches, st.number);
            numberCell(row, 4, m.venues, st.number);
            numberCell(row, 5, m.minutes, st.number);
            numberCell(row, 6, m.cumulative, st.number);
            textCell(row, 7, m.mom, st.textCenter);
            textCell(row, 8, m.classes == 0 ? "当月无已上课记录" : "", st.textCenter);
            idx++;
        }
        int totalIdx = start + rows.size();
        Row total = sheet.createRow(totalIdx);
        total.setHeightInPoints(22);
        textCell(total, 0, "合计", st.totalText);
        numberCell(total, 1, data.getTotalClasses(), st.totalNumber);
        numberCell(total, 2, data.getActiveStudents(), st.totalNumber);
        numberCell(total, 3, data.getActiveCoaches(), st.totalNumber);
        numberCell(total, 4, data.getActiveVenues(), st.totalNumber);
        numberCell(total, 5, trend.totalMinutes, st.totalNumber);
        textCell(total, 6, "", st.totalText);
        textCell(total, 7, "", st.totalText);
        textCell(total, 8, "去重口径", st.totalText);
        sheet.createFreezePane(0, start);
        sheet.setAutoFilter(new CellRangeAddress(headerIdx, start + rows.size() - 1, 0, 8));
    }

    private void writeDailySheet(Sheet sheet, Styles st, ClassReportData data, TrendData trend) {
        sheet.setDisplayGridlines(false);
        setWidths(sheet, 13, 8, 14, 14, 14, 16, 18, 16);
        List<DailyRow> rows = trend.daily;
        String subtitle = "统计区间：" + data.rangeLabel() + "　｜　仅统计已上课（completed）　｜　空档日期补 0（如有）　｜　共 "
                + rows.size() + " 天（有课 " + trend.activeDays + " 天）"
                + (hasText(trend.dailyNote) ? "　｜　" + trend.dailyNote : "");
        int headerIdx = heading(sheet, st, "按日趋势汇总", subtitle, 7);
        headerRow(sheet, st, headerIdx, "日期", "星期", "已上课次数", "上课学生数", "上课教练数", "使用场地数", "总上课时长（分钟）", "累计已上课次数");
        int start = headerIdx + 1;
        if (rows.isEmpty()) {
            emptyRow(sheet, st, start, 7, "筛选范围内暂无已上课记录");
            sheet.createFreezePane(0, start);
            return;
        }
        int idx = 1;
        for (DailyRow d : rows) {
            Row row = sheet.createRow(start + idx - 1);
            row.setHeightInPoints(20);
            textCell(row, 0, d.date.format(D_FMT), st.textCenter);
            textCell(row, 1, weekdayCn(d.date), st.textCenter);
            numberCell(row, 2, d.classes, st.number);
            numberCell(row, 3, d.students, st.number);
            numberCell(row, 4, d.coaches, st.number);
            numberCell(row, 5, d.venues, st.number);
            numberCell(row, 6, d.minutes, st.number);
            numberCell(row, 7, d.cumulative, st.number);
            idx++;
        }
        int totalIdx = start + rows.size();
        Row total = sheet.createRow(totalIdx);
        total.setHeightInPoints(22);
        textCell(total, 0, "合计", st.totalText);
        textCell(total, 1, "", st.totalText);
        numberCell(total, 2, data.getTotalClasses(), st.totalNumber);
        numberCell(total, 3, data.getActiveStudents(), st.totalNumber);
        numberCell(total, 4, data.getActiveCoaches(), st.totalNumber);
        numberCell(total, 5, data.getActiveVenues(), st.totalNumber);
        numberCell(total, 6, trend.totalMinutes, st.totalNumber);
        textCell(total, 7, "", st.totalText);
        sheet.createFreezePane(0, start);
        sheet.setAutoFilter(new CellRangeAddress(headerIdx, start + rows.size() - 1, 0, 7));
    }

    /* ==================== 通用写入辅助 ==================== */

    private int heading(Sheet sheet, Styles st, String title, String subtitle, int lastCol) {
        Row r0 = sheet.createRow(0);
        r0.setHeightInPoints(30);
        textCell(r0, 0, title, st.title);
        merge(sheet, 0, 0, 0, lastCol);

        Row r1 = sheet.createRow(1);
        r1.setHeightInPoints(20);
        textCell(r1, 0, subtitle, st.subtitle);
        merge(sheet, 1, 1, 0, lastCol);

        sheet.createRow(2).setHeightInPoints(6);
        return 3;
    }

    private void headerRow(Sheet sheet, Styles st, int rowIdx, String... headers) {
        Row row = sheet.createRow(rowIdx);
        row.setHeightInPoints(24);
        for (int i = 0; i < headers.length; i++) {
            textCell(row, i, headers[i], st.header);
        }
    }

    private void emptyRow(Sheet sheet, Styles st, int rowIdx, int lastCol, String message) {
        Row row = sheet.createRow(rowIdx);
        row.setHeightInPoints(28);
        textCell(row, 0, message, st.empty);
        merge(sheet, rowIdx, rowIdx, 0, lastCol);
    }

    private void setWidths(Sheet sheet, int... widths) {
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, Math.min(255, widths[i]) * 256 + 512);
        }
    }

    private void merge(Sheet sheet, int firstRow, int lastRow, int firstCol, int lastCol) {
        if (lastCol > firstCol) {
            sheet.addMergedRegion(new CellRangeAddress(firstRow, lastRow, firstCol, lastCol));
        }
    }

    private void textCell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value == null ? "" : value);
        cell.setCellStyle(style);
    }

    private void numberCell(Row row, int col, long value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private void percentCell(Row row, int col, double value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private static boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private static String orDash(String s) {
        return hasText(s) ? s : "—";
    }

    private static <T> List<T> nullSafe(List<T> list) {
        return list == null ? Collections.emptyList() : list;
    }

    /* ==================== 样式 ==================== */

    private static final class Styles {
        final CellStyle title;
        final CellStyle subtitle;
        final CellStyle section;
        final CellStyle label;
        final CellStyle text;
        final CellStyle textWrap;
        final CellStyle textCenter;
        final CellStyle number;
        final CellStyle percent;
        final CellStyle header;
        final CellStyle totalText;
        final CellStyle totalNumber;
        final CellStyle totalPercent;
        final CellStyle empty;
        final CellStyle note;

        Styles(Workbook wb) {
            title = build(wb, 16, true, IndexedColors.WHITE, IndexedColors.DARK_BLUE,
                    HorizontalAlignment.LEFT, false, null, false, false);
            subtitle = build(wb, 10, false, IndexedColors.GREY_50_PERCENT, null,
                    HorizontalAlignment.LEFT, false, null, false, false);
            section = build(wb, 11, true, IndexedColors.DARK_BLUE, IndexedColors.PALE_BLUE,
                    HorizontalAlignment.LEFT, false, null, false, false);
            label = build(wb, 10, true, IndexedColors.BLACK, IndexedColors.PALE_BLUE,
                    HorizontalAlignment.LEFT, false, null, true, false);
            text = build(wb, 10, false, IndexedColors.BLACK, null,
                    HorizontalAlignment.LEFT, true, null, true, false);
            textWrap = build(wb, 10, false, IndexedColors.BLACK, null,
                    HorizontalAlignment.LEFT, true, null, true, false);
            textCenter = build(wb, 10, false, IndexedColors.BLACK, null,
                    HorizontalAlignment.CENTER, true, null, true, false);
            number = build(wb, 10, false, IndexedColors.BLACK, null,
                    HorizontalAlignment.CENTER, false, "0", true, false);
            percent = build(wb, 10, false, IndexedColors.BLACK, null,
                    HorizontalAlignment.CENTER, false, "0.0\"%\"", true, false);
            header = build(wb, 10, true, IndexedColors.WHITE, IndexedColors.ROYAL_BLUE,
                    HorizontalAlignment.CENTER, true, null, true, false);
            totalText = build(wb, 10, true, IndexedColors.BLACK, IndexedColors.LIGHT_GREEN,
                    HorizontalAlignment.CENTER, true, null, true, false);
            totalNumber = build(wb, 10, true, IndexedColors.BLACK, IndexedColors.LIGHT_GREEN,
                    HorizontalAlignment.CENTER, false, "0", true, false);
            totalPercent = build(wb, 10, true, IndexedColors.BLACK, IndexedColors.LIGHT_GREEN,
                    HorizontalAlignment.CENTER, false, "0.0\"%\"", true, false);
            empty = build(wb, 10, false, IndexedColors.GREY_50_PERCENT, null,
                    HorizontalAlignment.CENTER, true, null, false, true);
            note = build(wb, 9, false, IndexedColors.GREY_50_PERCENT, null,
                    HorizontalAlignment.LEFT, true, null, false, false);
        }

        private static CellStyle build(Workbook wb, int size, boolean bold, IndexedColors color,
                                       IndexedColors fill, HorizontalAlignment align, boolean wrap,
                                       String dataFormat, boolean border, boolean italic) {
            Font font = wb.createFont();
            font.setFontName(FONT_NAME);
            font.setFontHeightInPoints((short) size);
            font.setBold(bold);
            font.setItalic(italic);
            font.setColor(color.getIndex());

            CellStyle style = wb.createCellStyle();
            style.setFont(font);
            style.setAlignment(align);
            style.setVerticalAlignment(VerticalAlignment.CENTER);
            style.setWrapText(wrap);
            if (fill != null) {
                style.setFillForegroundColor(fill.getIndex());
                style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            if (border) {
                style.setBorderTop(BorderStyle.THIN);
                style.setBorderBottom(BorderStyle.THIN);
                style.setBorderLeft(BorderStyle.THIN);
                style.setBorderRight(BorderStyle.THIN);
                style.setTopBorderColor(IndexedColors.GREY_40_PERCENT.getIndex());
                style.setBottomBorderColor(IndexedColors.GREY_40_PERCENT.getIndex());
                style.setLeftBorderColor(IndexedColors.GREY_40_PERCENT.getIndex());
                style.setRightBorderColor(IndexedColors.GREY_40_PERCENT.getIndex());
            }
            if (dataFormat != null) {
                style.setDataFormat(wb.createDataFormat().getFormat(dataFormat));
            }
            return style;
        }
    }
}
