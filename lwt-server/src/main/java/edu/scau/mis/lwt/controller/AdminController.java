package edu.scau.mis.lwt.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import edu.scau.mis.lwt.common.annotation.RequireRole;
import edu.scau.mis.lwt.common.annotation.RequirePermission;
import edu.scau.mis.lwt.common.base.BaseController;
import edu.scau.mis.lwt.common.result.Result;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.mapper.BookingMapper;
import edu.scau.mis.lwt.mapper.CoachScheduleMapper;
import edu.scau.mis.lwt.pojo.dto.AdminUserDTO;
import edu.scau.mis.lwt.pojo.dto.RechargeDTO;
import edu.scau.mis.lwt.pojo.dto.ResetPasswordDTO;
import edu.scau.mis.lwt.pojo.dto.VenueDTO;
import edu.scau.mis.lwt.pojo.entity.Booking;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.pojo.entity.Venue;
import edu.scau.mis.lwt.pojo.vo.CoachStatsVO;
import edu.scau.mis.lwt.pojo.vo.StudentStatsVO;
import edu.scau.mis.lwt.pojo.vo.VenueStatsVO;
import edu.scau.mis.lwt.service.BookingService;
import edu.scau.mis.lwt.service.SysUserService;
import edu.scau.mis.lwt.service.VenueService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 管理员控制器
 * 处理管理员相关的所有操作：场地管理、用户管理、课时充值、数据统计等
 * 所有接口都需要JWT认证，且只能由管理员角色访问
 */
@RestController
@RequestMapping("/admin")
@RequireRole("admin")
@Validated
public class AdminController extends BaseController {

    @Autowired
    private VenueService venueService;

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private BookingMapper bookingMapper;

    @Autowired
    private CoachScheduleMapper coachScheduleMapper;

    /**
     * 查看所有场地列表
     * @return 场地列表
     */
    @GetMapping("/venues")
    @RequirePermission("admin:venue:view")
    public Result<PageHelper<Venue>> listVenues(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "pageNum 必须大于等于 1") Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "pageSize 必须大于等于 1")
            @Max(value = 100, message = "pageSize 不能超过 100") Integer pageSize) {
        Page<Venue> page = venueService.page(new Page<Venue>(pageNum, pageSize));
        return Result.ok(new PageHelper<>(pageNum, pageSize, page.getTotal(), page.getRecords()));
    }

    /**
     * 添加新场地
     * @param venue 场地信息（名称、位置等）
     * @return 成功响应
     */
    @PostMapping("/venue")
    @RequirePermission("admin:venue:manage")
    public Result<Void> addVenue(@Valid @RequestBody VenueDTO dto) {
        String name = dto.getName().trim();
        if (venueService.count(new LambdaQueryWrapper<Venue>().eq(Venue::getName, name)) > 0) {
            throw new edu.scau.mis.lwt.common.exception.BusinessException(400, "场地名称已存在");
        }
        Venue venue = new Venue();
        venue.setName(name);
        venue.setLocation(dto.getLocation() == null ? null : dto.getLocation().trim());
        venue.setStatus(1); // 默认状态为可用
        venueService.save(venue);
        return Result.ok();
    }

    /**
     * 更新场地信息
     * @param venue 场地信息（包含ID）
     * @return 成功响应
     */
    @PutMapping("/venue")
    @RequirePermission("admin:venue:manage")
    public Result<Void> updateVenue(@Valid @RequestBody VenueDTO dto) {
        if (dto.getId() == null) {
            throw new edu.scau.mis.lwt.common.exception.BusinessException(400, "场地ID不能为空");
        }
        Venue existing = venueService.getById(dto.getId());
        if (existing == null) {
            throw new edu.scau.mis.lwt.common.exception.BusinessException(400, "场地不存在");
        }
        String name = dto.getName().trim();
        if (venueService.count(new LambdaQueryWrapper<Venue>()
                .eq(Venue::getName, name)
                .ne(Venue::getId, dto.getId())) > 0) {
            throw new edu.scau.mis.lwt.common.exception.BusinessException(400, "场地名称已存在");
        }
        // 只更新允许修改的字段（名称/位置），不允许客户端改 id/createTime/status
        venueService.update(new LambdaUpdateWrapper<Venue>()
                .eq(Venue::getId, dto.getId())
                .set(Venue::getName, name)
                .set(Venue::getLocation, dto.getLocation() == null ? null : dto.getLocation().trim()));
        return Result.ok();
    }

    /**
     * 删除场地
     * @param id 场地ID
     * @return 成功响应
     */
    @DeleteMapping("/venue/{id}")
    @RequirePermission("admin:venue:manage")
    public Result<Void> deleteVenue(@PathVariable Long id) {
        Long bookingCount = bookingMapper.selectCount(new LambdaQueryWrapper<Booking>().eq(Booking::getVenueId, id));
        Long scheduleCount = coachScheduleMapper.selectCount(
                new LambdaQueryWrapper<edu.scau.mis.lwt.pojo.entity.CoachSchedule>()
                        .eq(edu.scau.mis.lwt.pojo.entity.CoachSchedule::getVenueId, id));
        if (bookingCount > 0 || scheduleCount > 0) {
            throw new edu.scau.mis.lwt.common.exception.BusinessException(400, "该场地存在排课或预约记录，无法删除");
        }
        venueService.removeById(id);
        return Result.ok();
    }

    /**
     * 查看所有教练列表
     * @return 教练用户列表
     */
    @GetMapping("/coaches")
    @RequirePermission("admin:user:view")
    public Result<PageHelper<SysUser>> listCoaches(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "pageNum 必须大于等于 1") Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "pageSize 必须大于等于 1")
            @Max(value = 100, message = "pageSize 不能超过 100") Integer pageSize,
            @RequestParam(required = false) @Min(value = 0, message = "status 只能为 0 或 1")
            @Max(value = 1, message = "status 只能为 0 或 1") Integer status) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysUser::getUserType, "coach");
        if (status != null) {
            wrapper.eq(SysUser::getStatus, status);
        }
        wrapper.orderByAsc(SysUser::getId);
        Page<SysUser> page = sysUserService.page(new Page<SysUser>(pageNum, pageSize), wrapper);
        return Result.ok(new PageHelper<>(pageNum, pageSize, page.getTotal(), page.getRecords()));
    }

    /**
     * 查看所有学生列表
     * @return 学生用户列表
     */
    @GetMapping("/students")
    @RequirePermission("admin:user:view")
    public Result<PageHelper<SysUser>> listStudents(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "pageNum 必须大于等于 1") Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "pageSize 必须大于等于 1")
            @Max(value = 100, message = "pageSize 不能超过 100") Integer pageSize,
            @RequestParam(required = false) @Min(value = 0, message = "status 只能为 0 或 1")
            @Max(value = 1, message = "status 只能为 0 或 1") Integer status) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysUser::getUserType, "student");
        if (status != null) {
            wrapper.eq(SysUser::getStatus, status);
        }
        wrapper.orderByAsc(SysUser::getId);
        Page<SysUser> page = sysUserService.page(new Page<SysUser>(pageNum, pageSize), wrapper);
        return Result.ok(new PageHelper<>(pageNum, pageSize, page.getTotal(), page.getRecords()));
    }

    /**
     * 添加新用户（教练或学生）
     * @param user 用户信息（用户名、密码、用户类型等）
     * @return 成功响应
     */
    @PostMapping("/user")
    @RequirePermission("admin:user:manage")
    public Result<Void> addUser(@Valid @RequestBody AdminUserDTO user) {
        sysUserService.createUser(user);
        return Result.ok();
    }

    /**
     * 启用/禁用用户（管理员）
     * 不能禁用当前登录账号或最后一个管理员；禁用后旧 token 立即失效
     */
    @PutMapping("/user/{id}/status")
    @RequirePermission("admin:user:manage")
    public Result<Void> updateUserStatus(@RequestAttribute("userId") Long operatorId,
                                         @PathVariable Long id,
                                         @RequestParam boolean enable) {
        sysUserService.updateUserStatus(operatorId, id, enable);
        return Result.ok();
    }

    /**
     * 修改用户角色（管理员）
     * 不能修改自己或最后一个管理员的角色；修改后旧 token 立即失效
     */
    @PutMapping("/user/{id}/role")
    @RequirePermission("admin:user:manage")
    public Result<Void> updateUserRole(@RequestAttribute("userId") Long operatorId,
                                       @PathVariable Long id,
                                       @RequestParam String userType) {
        sysUserService.updateUserRole(operatorId, id, userType);
        return Result.ok();
    }

    /**
     * 重置用户密码（管理员）
     * 新密码 6-32 位；重置后旧密码与旧 token 立即失效
     */
    @PutMapping("/user/{id}/password")
    @RequirePermission("admin:user:manage")
    public Result<Void> resetUserPassword(@PathVariable Long id,
                                          @Valid @RequestBody ResetPasswordDTO dto) {
        sysUserService.resetPassword(id, dto == null ? null : dto.getPassword());
        return Result.ok();
    }

    /**
     * 为学生充值课时
     * @param rechargeDTO 充值信息（学生ID、充值课时数）
     * @return 成功响应
     */
    @PostMapping("/recharge")
    @RequirePermission("admin:recharge")
    public Result<Void> recharge(@Valid @RequestBody RechargeDTO rechargeDTO) {
        sysUserService.recharge(rechargeDTO);
        return Result.ok();
    }

    /**
     * 获取数据统计面板信息
     * 包含：总预约数、各场地预约统计、各教练预约统计
     * @param startDate 可选，统计开始日期
     * @param endDate 可选，统计结束日期
     * @return 包含统计数据的Map
     */
    @GetMapping("/dashboard")
    @RequirePermission("admin:dashboard:view")
    public Result<Map<String, Object>> getDashboard(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {

        Map<String, Object> dashboard = new HashMap<>();

        // 先做一次过期结算，确保“已上课”统计口径准确
        bookingService.processExpiredBookings();

        // 统计口径（2026-12 决策）：已上课程只统计 completed
        LambdaQueryWrapper<Booking> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Booking::getStatus, "completed");
        if (startDate != null) {
            wrapper.ge(Booking::getScheduleDate, startDate);
        }
        if (endDate != null) {
            wrapper.le(Booking::getScheduleDate, endDate);
        }

        List<Booking> completedBookings = bookingMapper.selectList(wrapper);
        dashboard.put("totalBookings", completedBookings.size());

        // 按 ID 聚合，再批量取名称，避免逐条查询（N+1）以及同名教练/场地被合并
        Map<Long, Long> venueCounts = new LinkedHashMap<>();
        Map<Long, Long> coachCounts = new LinkedHashMap<>();
        for (Booking b : completedBookings) {
            venueCounts.merge(b.getVenueId(), 1L, Long::sum);
            coachCounts.merge(b.getCoachId(), 1L, Long::sum);
        }

        Map<Long, String> venueNames = new HashMap<>();
        List<Long> venueIds = new ArrayList<>(venueCounts.keySet());
        if (!venueIds.isEmpty()) {
            for (Venue v : venueService.listByIds(venueIds)) {
                venueNames.put(v.getId(), v.getName() == null ? "未知场地" : v.getName());
            }
        }
        Map<Long, String> coachNames = new HashMap<>();
        List<Long> coachIds = new ArrayList<>(coachCounts.keySet());
        if (!coachIds.isEmpty()) {
            for (SysUser u : sysUserService.listByIds(coachIds)) {
                coachNames.put(u.getId(), u.getNickname() == null ? "未知教练" : u.getNickname());
            }
        }

        dashboard.put("venueStats", buildStatsByName(venueCounts, venueNames, "未知场地"));
        dashboard.put("coachStats", buildStatsByName(coachCounts, coachNames, "未知教练"));

        // 原始总数（不受预约统计口径影响），供看板卡片使用
        dashboard.put("totalVenues", venueService.count());
        dashboard.put("totalCoaches", sysUserService.count(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUserType, "coach").eq(SysUser::getStatus, 1)));
        dashboard.put("totalStudents", sysUserService.count(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUserType, "student").eq(SysUser::getStatus, 1)));

        return Result.ok(dashboard);
    }

    /**
     * 把“按 ID 的计数”转换为“按名称的计数”（按次数降序）。
     * 当不同 ID 的名称重复时，追加 " #ID" 后缀避免被 Map 合并。
     */
    private Map<String, Long> buildStatsByName(Map<Long, Long> countsById,
                                               Map<Long, String> namesById,
                                               String fallbackName) {
        Map<String, Integer> nameFrequency = new HashMap<>();
        for (Long id : countsById.keySet()) {
            String name = namesById.getOrDefault(id, fallbackName);
            nameFrequency.merge(name, 1, Integer::sum);
        }
        Map<String, Long> result = new LinkedHashMap<>();
        countsById.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .forEach(entry -> {
                    String name = namesById.getOrDefault(entry.getKey(), fallbackName);
                    if (nameFrequency.getOrDefault(name, 0) > 1) {
                        name = name + " #" + entry.getKey();
                    }
                    result.put(name, entry.getValue());
                });
        return result;
    }

    /**
     * 场地使用统计
     * @param startDate 可选，统计开始日期
     * @param endDate 可选，统计结束日期
     * @return 各场地使用次数列表（按使用次数降序）
     */
    @GetMapping("/stats/venue")
    @RequirePermission("admin:dashboard:view")
    public Result<List<VenueStatsVO>> getVenueStats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.ok(bookingService.getVenueStats(startDate, endDate));
    }

    /**
     * 教练上课统计
     * @param startDate 可选，统计开始日期
     * @param endDate 可选，统计结束日期
     * @return 各教练上课次数列表（按上课次数降序）
     */
    @GetMapping("/stats/coach")
    @RequirePermission("admin:dashboard:view")
    public Result<List<CoachStatsVO>> getCoachStats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.ok(bookingService.getCoachStats(startDate, endDate));
    }

    /**
     * 学生上课统计
     * @param startDate 可选，统计开始日期
     * @param endDate 可选，统计结束日期
     * @return 各学生上课次数列表（按上课次数降序）
     */
    @GetMapping("/stats/student")
    @RequirePermission("admin:dashboard:view")
    public Result<List<StudentStatsVO>> getStudentStats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.ok(bookingService.getStudentStats(startDate, endDate));
    }
}
