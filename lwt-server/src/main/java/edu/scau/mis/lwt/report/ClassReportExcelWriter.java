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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;

/**
 * 上课统计 Excel 报表生成器（Apache POI，.xlsx 多工作表）。
 * <p>
 * 输出 5 个工作表：报表概览、场地使用统计、教练上课统计、学生上课统计、已上课明细。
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

    public static final String CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private static final String FONT_NAME = "Microsoft YaHei";
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter D_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter T_FMT = DateTimeFormatter.ofPattern("HH:mm");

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

    /* ==================== 报表概览 ==================== */

    private void writeOverviewSheet(Sheet sheet, Styles st, ClassReportData data, String title, LocalDateTime generatedAt) {
        sheet.setDisplayGridlines(false);
        sheet.setColumnWidth(0, 22 * 256 + 512);
        sheet.setColumnWidth(1, 100 * 256 + 512);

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
        caliberRow.setHeightInPoints(48);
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
            descRow.setHeightInPoints(24);
            String name = desc.substring(0, desc.indexOf('：'));
            String body = desc.substring(desc.indexOf('：') + 1);
            textCell(descRow, 0, name, st.label);
            Cell cell = descRow.createCell(1);
            cell.setCellValue(body);
            cell.setCellStyle(st.textWrap);
        }

        sheet.createRow(row++).setHeightInPoints(8);
        Row noteRow = sheet.createRow(row);
        noteRow.setHeightInPoints(46);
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
