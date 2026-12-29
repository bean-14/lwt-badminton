package edu.scau.mis.lwt.controller;

import edu.scau.mis.lwt.common.annotation.RequirePermission;
import edu.scau.mis.lwt.common.annotation.RequireRole;
import edu.scau.mis.lwt.common.result.Result;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.pojo.vo.ClassHistoryVO;
import edu.scau.mis.lwt.service.ClassHistoryService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 管理员上课历史（按班课查看 + 按学生/教练搜索）。
 * <p>
 * 只读取 completed 已上课预约；同一日期/起止时间/场地/教练合并为一个班课。
 * 分页以“班课”为单位；搜索 keyword 匹配学生或教练的昵称/用户名，searchType 可限定 all/student/coach。
 * 复用 admin:dashboard:view 只读权限（管理员角色）。
 */
@RestController
@RequestMapping("/admin/class-history")
@RequireRole("admin")
@Validated
public class AdminClassHistoryController {

    private final ClassHistoryService classHistoryService;

    public AdminClassHistoryController(ClassHistoryService classHistoryService) {
        this.classHistoryService = classHistoryService;
    }

    /**
     * 上课历史列表（按班课排列，最新在前）。
     *
     * @param keyword    可选，搜索学生/教练昵称或用户名（包含匹配，不区分大小写；忽略首尾空格）
     * @param searchType 可选：all（默认，学生或教练）/ student（仅学生）/ coach（仅教练）
     * @param startDate  可选，开始日期（yyyy-MM-dd，按 booking.schedule_date）
     * @param endDate    可选，结束日期（yyyy-MM-dd）
     * @param pageNum    页码，默认 1
     * @param pageSize   每页班课数，默认 10，最大 100
     */
    @GetMapping
    @RequirePermission("admin:dashboard:view")
    public Result<PageHelper<ClassHistoryVO>> list(
            @RequestParam(required = false) @Size(max = 50, message = "keyword 不能超过 50 个字") String keyword,
            @RequestParam(required = false, defaultValue = "all") String searchType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false, defaultValue = "1") @Min(value = 1, message = "pageNum 必须大于等于 1") Integer pageNum,
            @RequestParam(required = false, defaultValue = "10") @Min(value = 1, message = "pageSize 必须大于等于 1")
            @Max(value = 100, message = "pageSize 不能超过 100") Integer pageSize) {
        return Result.ok(classHistoryService.list(keyword, searchType, startDate, endDate, pageNum, pageSize));
    }
}
