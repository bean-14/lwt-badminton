package edu.scau.mis.lwt.report;

import edu.scau.mis.lwt.common.exception.BusinessException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 上课统计 Excel 报表生成器单元测试（不依赖数据库 / HTTP）。
 */
class ClassReportExcelWriterTest {

    private final ClassReportExcelWriter writer = new ClassReportExcelWriter();

    private ClassReportData sampleData() {
        return ClassReportData.builder()
                .title("羽毛球课程上课统计报表")
                .startDate(LocalDate.of(2026, 12, 1))
                .endDate(LocalDate.of(2026, 12, 28))
                .generatedAt(LocalDateTime.of(2026, 12, 28, 21, 30, 0))
                .generatedBy("管理员（admin）")
                .totalClasses(4)
                .totalVenues(8)
                .totalCoaches(7)
                .totalStudents(13)
                .activeVenues(2)
                .activeCoaches(2)
                .activeStudents(2)
                .venues(List.of(
                        ClassReportData.VenueRow.builder().venueName("演示馆").location("体育馆一楼").usageCount(3).share(75.0).build(),
                        ClassReportData.VenueRow.builder().venueName("练习场B").location("2号馆东侧").usageCount(1).share(25.0).build()
                ))
                .coaches(List.of(
                        ClassReportData.CoachRow.builder().coachId(3L).coachName("黄教练").username("coach4").phone("13800000004").classCount(3).share(75.0).build(),
                        ClassReportData.CoachRow.builder().coachId(4L).coachName("林教练").username("coach5").phone("13800000005").classCount(1).share(25.0).build()
                ))
                .students(List.of(
                        ClassReportData.StudentRow.builder().studentId(5L).studentName("王小明").username("student3").phone("13800000001").groupName("初级组").remainingHours(8).classCount(3).share(75.0).build(),
                        ClassReportData.StudentRow.builder().studentId(7L).studentName("李小红").username("student4").phone("13800000002").groupName("未分组").remainingHours(null).classCount(1).share(25.0).build()
                ))
                .details(List.of(
                        detail(101L, "2026-12-10", "09:00", "10:00", "演示馆", "体育馆一楼", "黄教练", "王小明"),
                        detail(102L, "2026-12-11", "10:00", "11:00", "演示馆", "体育馆一楼", "黄教练", "李小红"),
                        detail(103L, "2026-12-12", "14:00", "15:00", "练习场B", "2号馆东侧", "林教练", "王小明"),
                        detail(104L, "2026-12-20", "16:00", "17:00", "演示馆", "体育馆一楼", "黄教练", "王小明")
                ))
                .build();
    }

    private ClassReportData.ClassDetailRow detail(Long id, String date, String start, String end,
                                                  String venue, String location, String coach, String student) {
        return ClassReportData.ClassDetailRow.builder()
                .bookingId(id)
                .scheduleDate(LocalDate.parse(date))
                .startTime(LocalTime.parse(start))
                .endTime(LocalTime.parse(end))
                .venueName(venue)
                .location(location)
                .coachName(coach)
                .studentName(student)
                .status("已完成")
                .build();
    }

    private XSSFWorkbook open(byte[] bytes) throws Exception {
        assertNotNull(bytes);
        assertTrue(bytes.length > 1000, "xlsx 大小应大于 1000 字节，实际=" + bytes.length);
        // xlsx 为 zip：以 PK 开头
        assertEquals('P', (char) bytes[0]);
        assertEquals('K', (char) bytes[1]);
        return new XSSFWorkbook(new ByteArrayInputStream(bytes));
    }

    private String text(Sheet sheet, int row, int col) {
        Row r = sheet.getRow(row);
        if (r == null) {
            return null;
        }
        Cell c = r.getCell(col);
        return c == null ? null : c.getStringCellValue();
    }

    private double num(Sheet sheet, int row, int col) {
        return sheet.getRow(row).getCell(col).getNumericCellValue();
    }

    private int rowOf(Sheet sheet, String firstCellText) {
        for (int i = 0; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) {
                continue;
            }
            Cell cell = row.getCell(0);
            if (cell != null && cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING
                    && firstCellText.equals(cell.getStringCellValue())) {
                return i;
            }
        }
        return -1;
    }

    @Test
    void writesFiveSheetsWithOverviewAndStats() throws Exception {
        byte[] bytes = writer.write(sampleData());
        try (XSSFWorkbook wb = open(bytes)) {
            assertEquals(5, wb.getNumberOfSheets());
            assertEquals(ClassReportExcelWriter.SHEET_OVERVIEW, wb.getSheetName(0));
            assertEquals(ClassReportExcelWriter.SHEET_VENUE, wb.getSheetName(1));
            assertEquals(ClassReportExcelWriter.SHEET_COACH, wb.getSheetName(2));
            assertEquals(ClassReportExcelWriter.SHEET_STUDENT, wb.getSheetName(3));
            assertEquals(ClassReportExcelWriter.SHEET_DETAIL, wb.getSheetName(4));

            // ---- 报表概览 ----
            Sheet overview = wb.getSheetAt(0);
            assertEquals("羽毛球课程上课统计报表", text(overview, 0, 0));
            assertEquals("2026-12-01 至 2026-12-28", text(overview, rowOf(overview, "统计区间"), 1));
            assertEquals("2026-12-28 21:30:00", text(overview, rowOf(overview, "导出时间"), 1));
            assertEquals("管理员（admin）", text(overview, rowOf(overview, "导出人"), 1));
            assertTrue(text(overview, rowOf(overview, "统计口径"), 1).contains("completed"));

            int totalRow = rowOf(overview, "已上课总次数（completed）");
            assertTrue(totalRow > 0);
            assertEquals(4, (long) num(overview, totalRow, 1));
            assertEquals(2, (long) num(overview, rowOf(overview, "有上课记录的场地数"), 1));
            assertEquals(2, (long) num(overview, rowOf(overview, "有上课记录的教练数"), 1));
            assertEquals(2, (long) num(overview, rowOf(overview, "有上课记录的学生数"), 1));
            assertEquals(8, (long) num(overview, rowOf(overview, "场地总数（全量原始总数）"), 1));
            assertEquals(7, (long) num(overview, rowOf(overview, "教练总数（启用账号）"), 1));
            assertEquals(13, (long) num(overview, rowOf(overview, "学生总数（启用账号）"), 1));
            assertTrue(rowOf(overview, "二、工作表说明") > 0);
            assertTrue(rowOf(overview, "报表概览") < 0); // 概览本身不列在说明里
            assertTrue(rowOf(overview, "场地使用统计") > 0);

            // ---- 场地使用统计 ----
            Sheet venue = wb.getSheetAt(1);
            assertEquals("场地使用统计", text(venue, 0, 0));
            assertTrue(text(venue, 1, 0).contains("共 2 个场地"));
            assertEquals("序号", text(venue, 3, 0));
            assertEquals("场地名称", text(venue, 3, 1));
            assertEquals("已上课次数", text(venue, 3, 3));
            assertEquals("占已上课比例", text(venue, 3, 4));
            assertEquals("演示馆", text(venue, 4, 1));
            assertEquals("体育馆一楼", text(venue, 4, 2));
            assertEquals(3, (long) num(venue, 4, 3));
            assertEquals(75.0, num(venue, 4, 4), 0.001);
            assertEquals("练习场B", text(venue, 5, 1));
            assertEquals(1, (long) num(venue, 5, 3));
            // 合计行：A=合计，D=总次数，E=100%
            int venueTotal = 4 + 2;
            assertEquals("合计", text(venue, venueTotal, 0));
            assertEquals(4, (long) num(venue, venueTotal, 3));
            assertEquals(100.0, num(venue, venueTotal, 4), 0.001);

            // ---- 教练上课统计 ----
            Sheet coach = wb.getSheetAt(2);
            assertEquals("教练上课统计", text(coach, 0, 0));
            assertEquals("教练姓名", text(coach, 3, 1));
            assertEquals("用户名", text(coach, 3, 2));
            assertEquals("手机号", text(coach, 3, 3));
            assertEquals("黄教练", text(coach, 4, 1));
            assertEquals("coach4", text(coach, 4, 2));
            assertEquals("13800000004", text(coach, 4, 3));
            assertEquals(3, (long) num(coach, 4, 4));
            assertEquals(75.0, num(coach, 4, 5), 0.001);
            int coachTotal = 4 + 2;
            assertEquals("合计", text(coach, coachTotal, 0));
            assertEquals(4, (long) num(coach, coachTotal, 4));
            assertEquals(100.0, num(coach, coachTotal, 5), 0.001);

            // ---- 学生上课统计 ----
            Sheet student = wb.getSheetAt(3);
            assertEquals("学生上课统计", text(student, 0, 0));
            assertEquals("学员分组", text(student, 3, 4));
            assertEquals("剩余课时", text(student, 3, 5));
            assertEquals("已上课次数", text(student, 3, 6));
            assertEquals("占已上课比例", text(student, 3, 7));
            assertEquals("王小明", text(student, 4, 1));
            assertEquals("student3", text(student, 4, 2));
            assertEquals("13800000001", text(student, 4, 3));
            assertEquals("初级组", text(student, 4, 4));
            assertEquals(8, (long) num(student, 4, 5));
            assertEquals(3, (long) num(student, 4, 6));
            assertEquals(75.0, num(student, 4, 7), 0.001);
            // 剩余课时为 null 时显示 “—”
            assertEquals("—", text(student, 5, 5));
            assertEquals("未分组", text(student, 5, 4));
            int studentTotal = 4 + 2;
            assertEquals("合计", text(student, studentTotal, 0));
            assertEquals(4, (long) num(student, studentTotal, 6));
            assertEquals(100.0, num(student, studentTotal, 7), 0.001);

            // ---- 已上课明细 ----
            Sheet detail = wb.getSheetAt(4);
            assertEquals("已上课明细", text(detail, 0, 0));
            assertTrue(text(detail, 1, 0).contains("共 4 条"));
            assertEquals("上课日期", text(detail, 3, 1));
            assertEquals("开始时间", text(detail, 3, 2));
            assertEquals("结束时间", text(detail, 3, 3));
            assertEquals("场地", text(detail, 3, 4));
            assertEquals("教练", text(detail, 3, 6));
            assertEquals("学生", text(detail, 3, 7));
            assertEquals("状态", text(detail, 3, 8));
            assertEquals("预约ID", text(detail, 3, 9));
            assertEquals("2026-12-10", text(detail, 4, 1));
            assertEquals("09:00", text(detail, 4, 2));
            assertEquals("10:00", text(detail, 4, 3));
            assertEquals("演示馆", text(detail, 4, 4));
            assertEquals("黄教练", text(detail, 4, 6));
            assertEquals("王小明", text(detail, 4, 7));
            assertEquals("已完成", text(detail, 4, 8));
            assertEquals(101, (long) num(detail, 4, 9));
            assertEquals("2026-12-20", text(detail, 7, 1));
            assertEquals(104, (long) num(detail, 7, 9));
            assertNull(detail.getRow(8));

            // 冻结窗格 & 自动筛选（表头冻结）
            assertEquals(4, venue.getPaneInformation().getHorizontalSplitPosition());
            assertEquals(4, detail.getPaneInformation().getHorizontalSplitPosition());
            assertTrue(((XSSFSheet) venue).getCTWorksheet().isSetAutoFilter());
            assertTrue(((XSSFSheet) detail).getCTWorksheet().isSetAutoFilter());
        }
    }

    @Test
    void emptyRangeStillProducesReadableWorkbook() throws Exception {
        ClassReportData empty = ClassReportData.builder()
                .title("羽毛球课程上课统计报表")
                .generatedAt(LocalDateTime.of(2026, 12, 28, 21, 30, 0))
                .generatedBy("admin")
                .totalClasses(0)
                .totalVenues(8)
                .totalCoaches(7)
                .totalStudents(13)
                .activeVenues(0)
                .activeCoaches(0)
                .activeStudents(0)
                .venues(List.of())
                .coaches(List.of())
                .students(List.of())
                .details(List.of())
                .build();

        byte[] bytes = writer.write(empty);
        try (XSSFWorkbook wb = open(bytes)) {
            assertEquals(5, wb.getNumberOfSheets());
            assertEquals("全部（不限日期）", text(wb.getSheetAt(0), rowOf(wb.getSheetAt(0), "统计区间"), 1));
            assertEquals(0, (long) num(wb.getSheetAt(0), rowOf(wb.getSheetAt(0), "已上课总次数（completed）"), 1));

            Sheet venue = wb.getSheetAt(1);
            assertEquals("场地使用统计", text(venue, 0, 0));
            assertTrue(text(venue, 1, 0).contains("共 0 个场地"));
            assertEquals("筛选范围内暂无已上课场地记录", text(venue, 4, 0));
            assertNull(venue.getRow(5));

            Sheet coach = wb.getSheetAt(2);
            assertEquals("筛选范围内暂无已上课教练记录", text(coach, 4, 0));

            Sheet student = wb.getSheetAt(3);
            assertEquals("筛选范围内暂无已上课学生记录", text(student, 4, 0));

            Sheet detail = wb.getSheetAt(4);
            assertEquals("筛选范围内暂无已上课记录", text(detail, 4, 0));
            assertTrue(text(detail, 1, 0).contains("共 0 条"));
        }
    }

    @Test
    void nullDataIsRejected() {
        BusinessException e = assertThrows(BusinessException.class, () -> writer.write(null));
        assertEquals(400, e.getCode());
    }

    /* ==================== 两个导出表：每节课明细 + 趋势汇总 ==================== */

    private ClassReportData.ClassDetailRow detailWithIds(Long id, Long studentId, Long coachId, Long venueId,
                                                         String date, String start, String end,
                                                         String venue, String location, String coach, String student) {
        return ClassReportData.ClassDetailRow.builder()
                .bookingId(id)
                .studentId(studentId)
                .coachId(coachId)
                .venueId(venueId)
                .scheduleDate(LocalDate.parse(date))
                .startTime(LocalTime.parse(start))
                .endTime(LocalTime.parse(end))
                .venueName(venue)
                .location(location)
                .coachName(coach)
                .studentName(student)
                .status("已完成")
                .build();
    }

    private ClassReportData twoMonthData() {
        return ClassReportData.builder()
                .title("羽毛球课程上课统计报表")
                .startDate(LocalDate.of(2026, 11, 1))
                .endDate(LocalDate.of(2026, 12, 31))
                .generatedAt(LocalDateTime.of(2026, 12, 28, 22, 0, 0))
                .generatedBy("管理员（admin）")
                .totalClasses(5)
                .totalVenues(8)
                .totalCoaches(7)
                .totalStudents(13)
                .activeVenues(2)
                .activeCoaches(2)
                .activeStudents(2)
                .venues(List.of(
                        ClassReportData.VenueRow.builder().venueName("演示馆").location("体育馆一楼").usageCount(4).share(80.0).build(),
                        ClassReportData.VenueRow.builder().venueName("练习场B").location("2号馆东侧").usageCount(1).share(20.0).build()
                ))
                .coaches(List.of(
                        ClassReportData.CoachRow.builder().coachId(3L).coachName("黄教练").username("coach4").phone("13800000004").classCount(3).share(60.0).build(),
                        ClassReportData.CoachRow.builder().coachId(4L).coachName("林教练").username("coach5").phone("13800000005").classCount(2).share(40.0).build()
                ))
                .students(List.of(
                        ClassReportData.StudentRow.builder().studentId(5L).studentName("王小明").username("student3").phone("13800000001").groupName("高级组").remainingHours(7).classCount(3).share(60.0).build(),
                        ClassReportData.StudentRow.builder().studentId(6L).studentName("李小红").username("student4").phone("13800000002").groupName("未分组").remainingHours(3).classCount(2).share(40.0).build()
                ))
                .details(List.of(
                        detailWithIds(201L, 5L, 3L, 1L, "2026-11-20", "09:00", "10:00", "演示馆", "体育馆一楼", "黄教练", "王小明"),
                        detailWithIds(202L, 6L, 4L, 1L, "2026-11-20", "10:00", "11:00", "演示馆", "体育馆一楼", "林教练", "李小红"),
                        detailWithIds(203L, 5L, 3L, 1L, "2026-12-10", "09:00", "10:00", "演示馆", "体育馆一楼", "黄教练", "王小明"),
                        detailWithIds(204L, 5L, 4L, 2L, "2026-12-11", "14:00", "15:30", "练习场B", "2号馆东侧", "林教练", "王小明"),
                        detailWithIds(205L, 6L, 3L, 1L, "2026-12-11", "16:00", "17:00", "演示馆", "体育馆一楼", "黄教练", "李小红")
                ))
                .build();
    }

    @Test
    void detailExportHasExactlyRequestedColumns() throws Exception {
        byte[] bytes = writer.writeDetail(sampleData());
        try (XSSFWorkbook wb = open(bytes)) {
            assertEquals(1, wb.getNumberOfSheets());
            assertEquals("上课明细", wb.getSheetName(0));
            Sheet sheet = wb.getSheetAt(0);
            assertEquals("每节课上课明细", text(sheet, 0, 0));
            assertTrue(text(sheet, 1, 0).contains("共 4 条"));
            assertEquals("序号", text(sheet, 3, 0));
            assertEquals("上课日期", text(sheet, 3, 1));
            assertEquals("场地", text(sheet, 3, 2));
            assertEquals("上课时间", text(sheet, 3, 3));
            assertEquals("学生", text(sheet, 3, 4));
            assertEquals("教练", text(sheet, 3, 5));
            assertNull(sheet.getRow(3).getCell(6));
            // 每节课一行：日期 / 场地 / 开始-结束时间 / 学生 / 教练
            assertEquals("2026-12-10", text(sheet, 4, 1));
            assertEquals("演示馆", text(sheet, 4, 2));
            assertEquals("09:00-10:00", text(sheet, 4, 3));
            assertEquals("王小明", text(sheet, 4, 4));
            assertEquals("黄教练", text(sheet, 4, 5));
            assertEquals(1, (long) num(sheet, 4, 0)); // 序号从 1 开始（本导出不含预约ID列）
            assertEquals("黄教练", text(sheet, 4, 5));
            assertEquals("2026-12-20", text(sheet, 7, 1));
            assertEquals("16:00-17:00", text(sheet, 7, 3));
            assertEquals("王小明", text(sheet, 7, 4));
            assertEquals(4, (long) num(sheet, 7, 0));
            assertNull(sheet.getRow(8));
            assertEquals(4, sheet.getPaneInformation().getHorizontalSplitPosition());
            assertTrue(((XSSFSheet) sheet).getCTWorksheet().isSetAutoFilter());
        }
    }

    @Test
    void emptyDetailExportStillHasHeadersAndNote() throws Exception {
        ClassReportData empty = ClassReportData.builder()
                .generatedAt(LocalDateTime.of(2026, 12, 28, 22, 0, 0))
                .totalClasses(0)
                .details(List.of())
                .build();
        byte[] bytes = writer.writeDetail(empty);
        try (XSSFWorkbook wb = open(bytes)) {
            Sheet sheet = wb.getSheetAt(0);
            assertEquals("上课时间", text(sheet, 3, 3));
            assertEquals("筛选范围内暂无已上课记录", text(sheet, 4, 0));
            assertNull(sheet.getRow(5));
        }
    }

    @Test
    void trendSummaryHasMonthlyDailyAndCategorySheets() throws Exception {
        byte[] bytes = writer.writeSummary(twoMonthData());
        try (XSSFWorkbook wb = open(bytes)) {
            assertEquals(8, wb.getNumberOfSheets());
            assertEquals(ClassReportExcelWriter.SHEET_TREND_OVERVIEW, wb.getSheetName(0));
            assertEquals(ClassReportExcelWriter.SHEET_WEEK, wb.getSheetName(1));
            assertEquals(ClassReportExcelWriter.SHEET_MONTHLY, wb.getSheetName(2));
            assertEquals(ClassReportExcelWriter.SHEET_QUARTER, wb.getSheetName(3));
            assertEquals(ClassReportExcelWriter.SHEET_DAILY, wb.getSheetName(4));
            assertEquals(ClassReportExcelWriter.SHEET_VENUE, wb.getSheetName(5));
            assertEquals(ClassReportExcelWriter.SHEET_COACH, wb.getSheetName(6));
            assertEquals(ClassReportExcelWriter.SHEET_STUDENT, wb.getSheetName(7));

            // ---- 趋势总览 ----
            Sheet ov = wb.getSheetAt(0);
            assertEquals("上课趋势汇总", text(ov, 0, 0));
            assertEquals("2026-11-01 至 2026-12-31", text(ov, rowOf(ov, "统计区间"), 1));
            assertEquals(5, (long) num(ov, rowOf(ov, "已上课总次数（completed）"), 1));
            assertEquals(2, (long) num(ov, rowOf(ov, "上课学生数（去重）"), 1));
            assertEquals(2, (long) num(ov, rowOf(ov, "上课教练数（去重）"), 1));
            assertEquals(2, (long) num(ov, rowOf(ov, "使用场地数（去重）"), 1));
            assertEquals(3, (long) num(ov, rowOf(ov, "有课天数"), 1));
            assertEquals(2, (long) num(ov, rowOf(ov, "有课月份数"), 1));
            assertEquals(330, (long) num(ov, rowOf(ov, "总上课时长（分钟）"), 1));
            assertEquals("1.7", text(ov, rowOf(ov, "日均上课次数（按有课天数）"), 1));
            assertEquals("2.5", text(ov, rowOf(ov, "月均上课次数（按有课月份）"), 1));
            assertEquals("2026-11-20（2 次）", text(ov, rowOf(ov, "单日最高"), 1));
            assertEquals("2026-12（3 次）", text(ov, rowOf(ov, "单月最高"), 1));
            assertTrue(rowOf(ov, "二、工作表说明") > 0);
            assertTrue(rowOf(ov, "三、看趋势建议") > 0);

            // ---- 按月汇总：11 月 2 次，12 月 3 次，空档月补 0（本例为相邻两月）；12 月环比 +50.0% ----
            Sheet week = wb.getSheetAt(1);
            assertEquals("按周趋势汇总", text(week, 0, 0));
            assertTrue(text(week, 1, 0).contains("共 10 个周（有课 2 个）"));
            assertEquals("周次", text(week, 3, 0));
            assertEquals("起止日期", text(week, 3, 1));
            assertEquals("已上课次数", text(week, 3, 2));
            assertEquals("环比变化", text(week, 3, 8));
            assertEquals("备注", text(week, 3, 9));
            assertTrue(text(week, 4, 0).matches("2025-W\\d\\d|2026-W\\d\\d"));
            assertEquals("2026-10-26 ~ 2026-11-01", text(week, 4, 1)); // 首周从 11-01 所在的周一开始
            int wkNov16 = -1;
            int wkDec7 = -1;
            for (int i = 4; i < 4 + 10; i++) {
                if ("2026-11-16 ~ 2026-11-22".equals(text(week, i, 1))) {
                    wkNov16 = i;
                }
                if ("2026-12-07 ~ 2026-12-13".equals(text(week, i, 1))) {
                    wkDec7 = i;
                }
            }
            assertTrue(wkNov16 > 0);
            assertEquals(2, (long) num(week, wkNov16, 2));
            assertTrue(wkDec7 > 0);
            assertEquals(3, (long) num(week, wkDec7, 2));
            assertEquals("新增", text(week, wkDec7, 8));
            int weekTotal = 4 + 10;
            assertEquals("合计", text(week, weekTotal, 0));
            assertEquals(5, (long) num(week, weekTotal, 2));
            assertEquals(330, (long) num(week, weekTotal, 6));
            assertEquals(4, week.getPaneInformation().getHorizontalSplitPosition());
            assertTrue(((XSSFSheet) week).getCTWorksheet().isSetAutoFilter());

            Sheet quarter = wb.getSheetAt(3);
            assertEquals("按季趋势汇总", text(quarter, 0, 0));
            assertEquals("季度", text(quarter, 3, 0));
            assertEquals("起止日期", text(quarter, 3, 1));
            assertEquals("2026-Q4", text(quarter, 4, 0));
            assertEquals("2026-10-01 ~ 2026-12-31", text(quarter, 4, 1));
            assertEquals(5, (long) num(quarter, 4, 2));
            assertEquals(2, (long) num(quarter, 4, 3));
            assertEquals(2, (long) num(quarter, 4, 4));
            assertEquals(2, (long) num(quarter, 4, 5));
            assertEquals(330, (long) num(quarter, 4, 6));
            assertEquals(5, (long) num(quarter, 4, 7));
            assertEquals("—", text(quarter, 4, 8));
            assertEquals("合计", text(quarter, 5, 0));
            assertEquals(5, (long) num(quarter, 5, 2));

            Sheet month = wb.getSheetAt(2);
            assertEquals("按月趋势汇总", text(month, 0, 0));
            assertEquals("月份", text(month, 3, 0));
            assertEquals("已上课次数", text(month, 3, 1));
            assertEquals("累计已上课次数", text(month, 3, 6));
            assertEquals("环比变化", text(month, 3, 7));
            assertEquals("备注", text(month, 3, 8));
            assertEquals("2026-11", text(month, 4, 0));
            assertEquals(2, (long) num(month, 4, 1));
            assertEquals(2, (long) num(month, 4, 2));
            assertEquals(2, (long) num(month, 4, 3));
            assertEquals(1, (long) num(month, 4, 4));
            assertEquals(120, (long) num(month, 4, 5));
            assertEquals(2, (long) num(month, 4, 6));
            assertEquals("—", text(month, 4, 7));
            assertEquals("2026-12", text(month, 5, 0));
            assertEquals(3, (long) num(month, 5, 1));
            assertEquals(2, (long) num(month, 5, 2));
            assertEquals(2, (long) num(month, 5, 3));
            assertEquals(2, (long) num(month, 5, 4));
            assertEquals(210, (long) num(month, 5, 5));
            assertEquals(5, (long) num(month, 5, 6));
            assertEquals("+50.0%", text(month, 5, 7));
            assertEquals("", text(month, 5, 8));
            // 合计行
            assertEquals("合计", text(month, 6, 0));
            assertEquals(5, (long) num(month, 6, 1));
            assertEquals(330, (long) num(month, 6, 5));
            assertEquals("去重口径", text(month, 6, 8));
            assertEquals(4, month.getPaneInformation().getHorizontalSplitPosition());
            assertTrue(((XSSFSheet) month).getCTWorksheet().isSetAutoFilter());

            // ---- 按日汇总：11-01 ~ 12-31 共 61 天补 0；有课 3 天 ----
            Sheet day = wb.getSheetAt(4);
            assertEquals("按日趋势汇总", text(day, 0, 0));
            assertTrue(text(day, 1, 0).contains("共 61 天（有课 3 天）"));
            assertEquals("日期", text(day, 3, 0));
            assertEquals("星期", text(day, 3, 1));
            assertEquals("已上课次数", text(day, 3, 2));
            assertEquals("累计已上课次数", text(day, 3, 7));
            assertEquals("2026-11-01", text(day, 4, 0));
            assertEquals("周日", text(day, 4, 1));
            assertEquals(0, (long) num(day, 4, 2));
            assertEquals(0, (long) num(day, 4, 7));
            // 2026-11-20 是第 20 行（start row 4 + 19）
            int nov20 = 4 + 19;
            assertEquals("2026-11-20", text(day, nov20, 0));
            assertEquals("周五", text(day, nov20, 1));
            assertEquals(2, (long) num(day, nov20, 2));
            assertEquals(2, (long) num(day, nov20, 3));
            assertEquals(2, (long) num(day, nov20, 4));
            assertEquals(1, (long) num(day, nov20, 5));
            assertEquals(120, (long) num(day, nov20, 6));
            assertEquals(2, (long) num(day, nov20, 7));
            // 2026-12-11（第 41 行）2 次；2026-12-10（第 40 行）1 次；累计 3→5
            int dec10 = 4 + 39;
            int dec11 = 4 + 40;
            assertEquals("2026-12-10", text(day, dec10, 0));
            assertEquals(1, (long) num(day, dec10, 2));
            assertEquals(3, (long) num(day, dec10, 7));
            assertEquals("2026-12-11", text(day, dec11, 0));
            assertEquals(2, (long) num(day, dec11, 2));
            assertEquals(2, (long) num(day, dec11, 3));
            assertEquals(2, (long) num(day, dec11, 4));
            assertEquals(2, (long) num(day, dec11, 5));
            assertEquals(150, (long) num(day, dec11, 6));
            assertEquals(5, (long) num(day, dec11, 7));
            int dayTotal = 4 + 61;
            assertEquals("合计", text(day, dayTotal, 0));
            assertEquals(5, (long) num(day, dayTotal, 2));
            assertEquals(330, (long) num(day, dayTotal, 6));
            assertEquals(4, day.getPaneInformation().getHorizontalSplitPosition());
            assertTrue(((XSSFSheet) day).getCTWorksheet().isSetAutoFilter());

            // ---- 分类汇总 sheet 仍在 ----
            Sheet venue = wb.getSheetAt(5);
            assertEquals("场地使用统计", text(venue, 0, 0));
            assertEquals("演示馆", text(venue, 4, 1));
            assertEquals(4, (long) num(venue, 4, 3));
            assertEquals(80.0, num(venue, 4, 4), 0.001);
            assertEquals("合计", text(venue, 6, 0));
            Sheet coach = wb.getSheetAt(6);
            assertEquals("教练上课统计", text(coach, 0, 0));
            assertEquals(3, (long) num(coach, 4, 4));
            Sheet student = wb.getSheetAt(7);
            assertEquals("学生上课统计", text(student, 0, 0));
            assertEquals(3, (long) num(student, 4, 6));
        }
    }

    @Test
    void emptyTrendSummaryZeroFillsRequestedRange() throws Exception {
        ClassReportData empty = ClassReportData.builder()
                .startDate(LocalDate.of(2026, 12, 1))
                .endDate(LocalDate.of(2026, 12, 31))
                .generatedAt(LocalDateTime.of(2026, 12, 28, 22, 0, 0))
                .generatedBy("admin")
                .totalClasses(0)
                .totalVenues(8)
                .totalCoaches(7)
                .totalStudents(13)
                .venues(List.of())
                .coaches(List.of())
                .students(List.of())
                .details(List.of())
                .build();
        byte[] bytes = writer.writeSummary(empty);
        try (XSSFWorkbook wb = open(bytes)) {
            assertEquals(8, wb.getNumberOfSheets());
            Sheet ov = wb.getSheetAt(0);
            assertEquals(0, (long) num(ov, rowOf(ov, "已上课总次数（completed）"), 1));
            assertEquals("—", text(ov, rowOf(ov, "日均上课次数（按有课天数）"), 1));
            assertEquals("—", text(ov, rowOf(ov, "单日最高"), 1));

            Sheet week = wb.getSheetAt(1);
            assertTrue(text(week, 1, 0).contains("共 5 个周（有课 0 个）"));
            assertTrue(text(week, 4, 0).matches("2026-W\\d\\d"));
            assertEquals("2026-11-30 ~ 2026-12-06", text(week, 4, 1));
            assertEquals(0, (long) num(week, 4, 2));
            assertEquals("—", text(week, 4, 8));
            assertEquals("该周无已上课记录", text(week, 4, 9));
            assertEquals("合计", text(week, 4 + 5, 0));

            Sheet month = wb.getSheetAt(2);
            assertEquals("2026-12", text(month, 4, 0));
            assertEquals(0, (long) num(month, 4, 1));
            assertEquals("—", text(month, 4, 7));
            assertEquals("当月无已上课记录", text(month, 4, 8));
            assertEquals("合计", text(month, 5, 0));

            Sheet quarter = wb.getSheetAt(3);
            assertEquals("2026-Q4", text(quarter, 4, 0));
            assertEquals("2026-10-01 ~ 2026-12-31", text(quarter, 4, 1));
            assertEquals(0, (long) num(quarter, 4, 2));
            assertEquals("该季无已上课记录", text(quarter, 4, 9));
            assertEquals("合计", text(quarter, 5, 0));

            Sheet day = wb.getSheetAt(4);
            assertTrue(text(day, 1, 0).contains("共 31 天（有课 0 天）"));
            assertEquals("2026-12-01", text(day, 4, 0));
            assertEquals(0, (long) num(day, 4, 2));
            assertEquals("2026-12-31", text(day, 4 + 30, 0));
            assertEquals("合计", text(day, 4 + 31, 0));

            assertEquals("筛选范围内暂无已上课场地记录", text(wb.getSheetAt(5), 4, 0));
            assertEquals("筛选范围内暂无已上课教练记录", text(wb.getSheetAt(6), 4, 0));
            assertEquals("筛选范围内暂无已上课学生记录", text(wb.getSheetAt(7), 4, 0));
        }
    }

    @Test
    void monthlyGapIsZeroFilledWithMomText() throws Exception {
        // 1 月 1 次、3 月 2 次；2 月补 0；3 月环比（2 月 0 → 新增）；空档月备注
        ClassReportData data = ClassReportData.builder()
                .startDate(LocalDate.of(2026, 1, 1))
                .endDate(LocalDate.of(2026, 3, 31))
                .generatedAt(LocalDateTime.of(2026, 12, 29, 12, 0, 0))
                .generatedBy("admin")
                .totalClasses(3)
                .activeVenues(1).activeCoaches(1).activeStudents(1)
                .totalVenues(1).totalCoaches(1).totalStudents(1)
                .venues(List.of(ClassReportData.VenueRow.builder().venueName("A馆").location("1楼").usageCount(3).share(100.0).build()))
                .coaches(List.of(ClassReportData.CoachRow.builder().coachId(1L).coachName("教练A").classCount(3).share(100.0).build()))
                .students(List.of(ClassReportData.StudentRow.builder().studentId(1L).studentName("学生A").groupName("未分组").classCount(3).share(100.0).build()))
                .details(List.of(
                        detailWithIds(1L, 1L, 1L, 1L, "2026-01-10", "09:00", "10:00", "A馆", "1楼", "教练A", "学生A"),
                        detailWithIds(2L, 1L, 1L, 1L, "2026-03-05", "09:00", "10:00", "A馆", "1楼", "教练A", "学生A"),
                        detailWithIds(3L, 1L, 1L, 1L, "2026-03-06", "09:00", "10:00", "A馆", "1楼", "教练A", "学生A")
                ))
                .build();
        byte[] bytes = writer.writeSummary(data);
        try (XSSFWorkbook wb = open(bytes)) {
            Sheet month = wb.getSheetAt(2);
            assertEquals("2026-01", text(month, 4, 0));
            assertEquals(1, (long) num(month, 4, 1));
            assertEquals("—", text(month, 4, 7));
            assertEquals("2026-02", text(month, 5, 0));
            assertEquals(0, (long) num(month, 5, 1));
            assertEquals("-100.0%", text(month, 5, 7));
            assertEquals("当月无已上课记录", text(month, 5, 8));
            assertEquals(1, (long) num(month, 5, 6));
            assertEquals("2026-03", text(month, 6, 0));
            assertEquals(2, (long) num(month, 6, 1));
            assertEquals("新增", text(month, 6, 7));
            assertEquals(3, (long) num(month, 6, 6));

            // 1-1 ~ 3-31 共 90 天，按日补 0
            Sheet quarter = wb.getSheetAt(3);
            assertEquals("2026-Q1", text(quarter, 4, 0));
            assertEquals("2026-01-01 ~ 2026-03-31", text(quarter, 4, 1));
            assertEquals(3, (long) num(quarter, 4, 2));
            assertEquals("合计", text(quarter, 5, 0));

            Sheet day = wb.getSheetAt(4);
            assertTrue(text(day, 1, 0).contains("共 90 天（有课 3 天）"));
            assertEquals(0, (long) num(day, 4 + 1, 2)); // 1 月 2 日
            assertEquals(1, (long) num(day, 4 + 9, 2)); // 1 月 10 日
            assertEquals(0, (long) num(day, 4 + 31 + 10, 2)); // 2 月 11 日
            assertEquals(1, (long) num(day, 4 + 59 + 4, 2)); // 3 月 5 日
            assertEquals(1, (long) num(day, 4 + 59 + 5, 2)); // 3 月 6 日
        }
    }

    @Test
    void isoWeekYearBoundaryAndNaturalQuarters() throws Exception {
        // 2025-12-31（周三）与 2026-01-01（周四）同属 ISO 2026-W01（周一 2025-12-29 起）；
        // 2026-04-01 在 Q2；验证周跨年、自然季度与季度环比/累计。
        ClassReportData data = ClassReportData.builder()
                .startDate(LocalDate.of(2025, 12, 1))
                .endDate(LocalDate.of(2026, 4, 30))
                .generatedAt(LocalDateTime.of(2026, 4, 30, 12, 0, 0))
                .generatedBy("admin")
                .totalClasses(3)
                .totalVenues(1).totalCoaches(1).totalStudents(1)
                .activeVenues(1).activeCoaches(1).activeStudents(1)
                .venues(List.of(ClassReportData.VenueRow.builder().venueName("A馆").location("1楼").usageCount(3).share(100.0).build()))
                .coaches(List.of(ClassReportData.CoachRow.builder().coachId(1L).coachName("教练A").username("c1").classCount(3).share(100.0).build()))
                .students(List.of(ClassReportData.StudentRow.builder().studentId(1L).studentName("学生A").username("s1").groupName("未分组").remainingHours(5).classCount(3).share(100.0).build()))
                .details(List.of(
                        detailWithIds(1L, 1L, 1L, 1L, "2025-12-31", "09:00", "10:00", "A馆", "1楼", "教练A", "学生A"),
                        detailWithIds(2L, 1L, 1L, 1L, "2026-01-01", "09:00", "10:00", "A馆", "1楼", "教练A", "学生A"),
                        detailWithIds(3L, 1L, 1L, 1L, "2026-04-01", "09:00", "10:00", "A馆", "1楼", "教练A", "学生A")
                ))
                .build();
        byte[] bytes = writer.writeSummary(data);
        try (XSSFWorkbook wb = open(bytes)) {
            assertEquals(8, wb.getNumberOfSheets());
            Sheet week = wb.getSheetAt(1);
            // 2025-12-31 与 2026-01-01 属同一 ISO 周（2026-W01），所以 3 节课分布在 2 个有课周
            assertEquals("共 22 个周（有课 2 个）", text(week, 1, 0).replaceAll("^.*?共 ", "共 ").replaceAll("　.*$", ""));
            assertEquals("2025-W49", text(week, 4, 0));
            assertEquals("2025-12-01 ~ 2025-12-07", text(week, 4, 1));
            int wkBoundary = -1;
            int wkApr = -1;
            for (int i = 4; i < 4 + 22; i++) {
                if ("2025-12-29 ~ 2026-01-04".equals(text(week, i, 1))) {
                    wkBoundary = i;
                }
                if ("2026-03-30 ~ 2026-04-05".equals(text(week, i, 1))) {
                    wkApr = i;
                }
            }
            assertTrue(wkBoundary > 0);
            assertEquals("2026-W01", text(week, wkBoundary, 0));
            assertEquals(2, (long) num(week, wkBoundary, 2)); // 2025-12-31 + 2026-01-01 同一 ISO 周
            assertEquals("新增", text(week, wkBoundary, 8));
            assertTrue(wkApr > 0);
            assertEquals("2026-W14", text(week, wkApr, 0));
            assertEquals(1, (long) num(week, wkApr, 2));
            assertEquals("合计", text(week, 4 + 22, 0));
            assertEquals(3, (long) num(week, 4 + 22, 2));

            Sheet quarter = wb.getSheetAt(3);
            assertTrue(text(quarter, 1, 0).contains("共 3 个季（有课 3 个）"));
            assertEquals("2025-Q4", text(quarter, 4, 0));
            assertEquals("2025-10-01 ~ 2025-12-31", text(quarter, 4, 1));
            assertEquals(1, (long) num(quarter, 4, 2));
            assertEquals("—", text(quarter, 4, 8));
            assertEquals("2026-Q1", text(quarter, 5, 0));
            assertEquals("2026-01-01 ~ 2026-03-31", text(quarter, 5, 1));
            assertEquals(1, (long) num(quarter, 5, 2));
            assertEquals("0.0%", text(quarter, 5, 8));
            assertEquals(2, (long) num(quarter, 5, 7));
            assertEquals("2026-Q2", text(quarter, 6, 0));
            assertEquals("2026-04-01 ~ 2026-06-30", text(quarter, 6, 1));
            assertEquals(1, (long) num(quarter, 6, 2));
            assertEquals(3, (long) num(quarter, 6, 7));
            assertEquals("合计", text(quarter, 7, 0));
            assertEquals(3, (long) num(quarter, 7, 2));
            assertEquals(180, (long) num(quarter, 7, 6));
        }
    }
}
