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
}
