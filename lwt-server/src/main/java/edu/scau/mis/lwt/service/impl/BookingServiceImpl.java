package edu.scau.mis.lwt.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import edu.scau.mis.lwt.common.config.RabbitMQConfig;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.mapper.BookingMapper;
import edu.scau.mis.lwt.mapper.CoachScheduleMapper;
import edu.scau.mis.lwt.mapper.CourseCommentMapper;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.mapper.VenueMapper;
import edu.scau.mis.lwt.mq.BookingMessage;
import edu.scau.mis.lwt.pojo.entity.Booking;
import edu.scau.mis.lwt.pojo.entity.CoachSchedule;
import edu.scau.mis.lwt.pojo.entity.CourseComment;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.pojo.entity.Venue;
import edu.scau.mis.lwt.pojo.vo.BookingVO;
import edu.scau.mis.lwt.pojo.vo.CoachStatsVO;
import edu.scau.mis.lwt.pojo.vo.StudentStatsVO;
import edu.scau.mis.lwt.pojo.vo.VenueStatsVO;
import edu.scau.mis.lwt.service.BookingExpiryService;
import edu.scau.mis.lwt.service.BookingService;
import edu.scau.mis.lwt.service.CourseCommentService;
import edu.scau.mis.lwt.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 预约服务实现
 * <p>
 * 业务模型（2026-12 决策）：
 * <ul>
 *   <li>一个教练在同一时段可以对 N 个学生授课：同一排课可被多个学生预约，无容量上限；</li>
 *   <li>同一学生同一时间只能有一节有效课程（pending / confirmed / leave_pending），跨教练也冲突；</li>
 *   <li>排课冲突在排课创建/启用时校验：同一教练任意场地、同一场地任意教练不能时间重叠；</li>
 *   <li>状态迁移使用条件 UPDATE + Redis 锁，避免 confirm/reject/cancel/leave 并发覆盖；</li>
 *   <li>课时扣减使用 CAS SQL，退款/充值使用原子累加 SQL；</li>
 *   <li>通知在事务提交后发送（afterCommit）。</li>
 * </ul>
 */
@Service
public class BookingServiceImpl extends ServiceImpl<BookingMapper, Booking> implements BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingServiceImpl.class);

    /** Redis 原子解锁脚本：只有锁的持有者才能删除，避免 TTL 过期后误删他人新锁 */
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    @Autowired
    private CoachScheduleMapper coachScheduleMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private VenueMapper venueMapper;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private BookingExpiryService bookingExpiryService;

    /** 评语（2027-01-02）：列表返回时附带 comment 字段，便于教练端/学生端展示写评语状态与内容 */
    @Autowired
    private CourseCommentMapper courseCommentMapper;

    private final RabbitTemplate rabbitTemplate;

    public BookingServiceImpl(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    // ==================== 分布式锁辅助 ====================

    /**
     * 尝试获取锁，成功返回随机 token，失败返回 null
     */
    private String tryLock(String key, Duration ttl) {
        String token = UUID.randomUUID().toString();
        Boolean locked = redisTemplate.opsForValue().setIfAbsent(key, token, ttl);
        return Boolean.TRUE.equals(locked) ? token : null;
    }

    private void releaseLock(String key, String token) {
        try {
            redisTemplate.execute(UNLOCK_SCRIPT, Collections.singletonList(key), token);
        } catch (Exception e) {
            log.warn("Release lock {} failed: {}", key, e.getMessage());
        }
    }

    /**
     * 把解锁注册到事务完成回调：确保事务提交/回滚之后再释放锁。
     * （原先在 finally 中删除，早于 @Transactional 提交，存在并发窗口）
     */
    private void registerUnlock(String key, String token) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    releaseLock(key, token);
                }
            });
        } else {
            releaseLock(key, token);
        }
    }

    private boolean isSlotEnded(LocalDate date, LocalTime endTime) {
        if (date == null) {
            return true;
        }
        LocalDate today = LocalDate.now();
        LocalTime now = LocalTime.now();
        if (date.isBefore(today)) {
            return true;
        }
        return date.equals(today) && (endTime == null || !endTime.isAfter(now));
    }

    // ==================== 预约 ====================

    @Override
    @Transactional
    public Long book(Long studentId, Long scheduleId) {
        String lockKey = "booking_lock:" + studentId;
        String lockToken = tryLock(lockKey, Duration.ofSeconds(10));
        if (lockToken == null) {
            throw new BusinessException(400, "操作太频繁，请稍后再试");
        }
        registerUnlock(lockKey, lockToken);

        CoachSchedule schedule = coachScheduleMapper.selectById(scheduleId);
        if (schedule == null) {
            throw new BusinessException(404, "排课不存在");
        }
        if (schedule.getStatus() == null || schedule.getStatus() != 1) {
            throw new BusinessException(400, "该时段不可预约");
        }
        if (isSlotEnded(schedule.getScheduleDate(), schedule.getEndTime())) {
            throw new BusinessException(400, "该时段已过期，无法预约");
        }

        SysUser student = sysUserMapper.selectById(studentId);
        if (student == null) {
            throw new BusinessException(404, "用户不存在");
        }
        if (student.getStatus() == null || student.getStatus() != 1) {
            throw new BusinessException(403, "账号已被禁用，无法预约");
        }
        if (student.getRemainingHours() == null || student.getRemainingHours() <= 0) {
            throw new BusinessException(400, "课时不足，请先充值");
        }

        SysUser coach = sysUserMapper.selectById(schedule.getCoachId());
        if (coach == null || coach.getStatus() == null || coach.getStatus() != 1) {
            throw new BusinessException(400, "教练不存在或已被禁用");
        }
        Venue venue = venueMapper.selectById(schedule.getVenueId());
        if (venue == null || venue.getStatus() == null || venue.getStatus() != 1) {
            throw new BusinessException(400, "场地不存在或已被禁用");
        }

        // 学生时间冲突：同一学生同一时间（任意教练）不能有重叠的有效预约
        // 说明：同一排课允许多个学生预约（一个教练对 N 个学生），因此这里不再按“同一教练”判断。
        LambdaQueryWrapper<Booking> conflictWrapper = new LambdaQueryWrapper<>();
        conflictWrapper.eq(Booking::getStudentId, studentId)
                       .eq(Booking::getScheduleDate, schedule.getScheduleDate())
                       .in(Booking::getStatus, "pending", "confirmed", "leave_pending")
                       .lt(Booking::getStartTime, schedule.getEndTime())
                       .gt(Booking::getEndTime, schedule.getStartTime());
        if (count(conflictWrapper) > 0) {
            throw new BusinessException(400, "您在该时段已有其他预约，无法重复预约");
        }

        Booking booking = new Booking();
        booking.setStudentId(studentId);
        booking.setCoachId(schedule.getCoachId());
        booking.setVenueId(schedule.getVenueId());
        booking.setScheduleDate(schedule.getScheduleDate());
        booking.setStartTime(schedule.getStartTime());
        booking.setEndTime(schedule.getEndTime());
        booking.setStatus("pending");
        save(booking);

        Long bookingId = booking.getId();
        Long coachId = schedule.getCoachId();

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            SysUser s = sysUserMapper.selectById(studentId);
                            String studentName = s != null ? s.getNickname() : "未知";
                            notificationService.notifyCoachNewBooking(coachId, bookingId, studentName);
                        } catch (Exception e) {
                            log.warn("WebSocket push to coach {} failed, MQ will handle", coachId, e);
                        }

                        try {
                            rabbitTemplate.convertAndSend(
                                    RabbitMQConfig.EXCHANGE_BOOKING,
                                    RabbitMQConfig.ROUTING_BOOKING_NEW,
                                    new BookingMessage(bookingId, coachId, studentId)
                            );
                            log.info("MQ message sent for bookingId: {}", bookingId);
                        } catch (Exception e) {
                            log.error("Failed to send MQ message for bookingId: {}", bookingId, e);
                        }
                    }
                }
        );

        return bookingId;
    }

    // ==================== 教练确认 / 拒绝 ====================

    @Override
    @Transactional
    public void confirm(Long coachId, Long bookingId) {
        String lockKey = "booking_update:" + bookingId;
        String lockToken = tryLock(lockKey, Duration.ofSeconds(30));
        if (lockToken == null) {
            throw new BusinessException(400, "该预约正在处理中，请稍后重试");
        }
        registerUnlock(lockKey, lockToken);

        Booking booking = getById(bookingId);
        if (booking == null) {
            throw new BusinessException(404, "预约不存在");
        }
        if (!booking.getCoachId().equals(coachId)) {
            throw new BusinessException(403, "无权操作");
        }
        if (!"pending".equals(booking.getStatus())) {
            throw new BusinessException(400, "该预约已处理");
        }
        if (isSlotEnded(booking.getScheduleDate(), booking.getEndTime())) {
            throw new BusinessException(400, "该预约时段已结束，无法确认");
        }

        // 条件更新：只有仍为 pending 时才允许转为 confirmed
        boolean updated = update(new LambdaUpdateWrapper<Booking>()
                .eq(Booking::getId, bookingId)
                .eq(Booking::getStatus, "pending")
                .set(Booking::getStatus, "confirmed")
                .set(Booking::getConfirmTime, LocalDateTime.now()));
        if (!updated) {
            throw new BusinessException(400, "该预约已处理");
        }

        int deducted = sysUserMapper.deductHours(booking.getStudentId(), 1);
        if (deducted == 0) {
            // 抛出异常回滚状态更新
            throw new BusinessException(400, "扣减课时失败，学生课时不足");
        }

        Long studentId = booking.getStudentId();
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            SysUser coach = sysUserMapper.selectById(coachId);
                            String coachName = coach != null ? coach.getNickname() : "未知";
                            notificationService.notifyStudentConfirmed(studentId, bookingId, coachName);
                            log.info("Confirmation pushed to student {} via WebSocket", studentId);
                        } catch (Exception e) {
                            log.warn("WebSocket push to student {} failed", studentId, e);
                        }
                    }
                }
        );
    }

    @Override
    @Transactional
    public void reject(Long coachId, Long bookingId) {
        String lockKey = "booking_update:" + bookingId;
        String lockToken = tryLock(lockKey, Duration.ofSeconds(30));
        if (lockToken == null) {
            throw new BusinessException(400, "该预约正在处理中，请稍后重试");
        }
        registerUnlock(lockKey, lockToken);

        Booking booking = getById(bookingId);
        if (booking == null) {
            throw new BusinessException(404, "预约不存在");
        }
        if (!booking.getCoachId().equals(coachId)) {
            throw new BusinessException(403, "无权操作");
        }
        if (!"pending".equals(booking.getStatus())) {
            throw new BusinessException(400, "该预约已处理");
        }

        boolean updated = update(new LambdaUpdateWrapper<Booking>()
                .eq(Booking::getId, bookingId)
                .eq(Booking::getStatus, "pending")
                .set(Booking::getStatus, "rejected"));
        if (!updated) {
            throw new BusinessException(400, "该预约已处理");
        }

        Long studentId = booking.getStudentId();
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            notificationService.notifyStudentRejected(studentId, bookingId);
                            log.info("Rejection pushed to student {} via WebSocket", studentId);
                        } catch (Exception e) {
                            log.warn("WebSocket push for reject failed", e);
                        }
                    }
                });
    }

    // ==================== 取消 ====================

    @Override
    @Transactional
    public void cancel(Long userId, Long bookingId) {
        String lockKey = "booking_update:" + bookingId;
        String lockToken = tryLock(lockKey, Duration.ofSeconds(30));
        if (lockToken == null) {
            throw new BusinessException(400, "该预约正在处理中，请稍后重试");
        }
        registerUnlock(lockKey, lockToken);

        Booking booking = getById(bookingId);
        if (booking == null) {
            throw new BusinessException(404, "预约不存在");
        }
        if (!booking.getStudentId().equals(userId) && !booking.getCoachId().equals(userId)) {
            throw new BusinessException(403, "无权操作");
        }
        // 只有待确认（pending）的预约可以取消；已确认需走请假流程，其他终态/历史状态不允许篡改
        if (!"pending".equals(booking.getStatus())) {
            throw new BusinessException(400, "仅待确认的预约可以取消");
        }

        boolean updated = update(new LambdaUpdateWrapper<Booking>()
                .eq(Booking::getId, bookingId)
                .eq(Booking::getStatus, "pending")
                .set(Booking::getStatus, "cancelled"));
        if (!updated) {
            throw new BusinessException(400, "该预约已处理");
        }
    }

    // ==================== 请假 ====================

    @Override
    @Transactional
    public void leave(Long studentId, Long bookingId, String reason) {
        if (reason == null || reason.trim().isEmpty()) {
            throw new BusinessException(400, "请假原因不能为空");
        }
        if (reason.length() > 500) {
            throw new BusinessException(400, "请假原因不能超过 500 个字符");
        }
        String leaveReason = reason.trim();

        String lockKey = "booking_update:" + bookingId;
        String lockToken = tryLock(lockKey, Duration.ofSeconds(30));
        if (lockToken == null) {
            throw new BusinessException(400, "该预约正在处理中，请稍后重试");
        }
        registerUnlock(lockKey, lockToken);

        Booking booking = getById(bookingId);
        if (booking == null) {
            throw new BusinessException(404, "预约不存在");
        }
        if (!booking.getStudentId().equals(studentId)) {
            throw new BusinessException(403, "无权操作");
        }
        if (!"confirmed".equals(booking.getStatus())) {
            throw new BusinessException(400, "只能对已确认的预约请假");
        }
        if (isSlotEnded(booking.getScheduleDate(), booking.getEndTime())) {
            throw new BusinessException(400, "该预约已结束，无法请假");
        }

        LocalDate today = LocalDate.now();
        LocalDateTime now = LocalDateTime.now();

        if (booking.getScheduleDate().isAfter(today)) {
            // 提前请假：自动同意并退还 1 课时
            boolean updated = update(new LambdaUpdateWrapper<Booking>()
                    .eq(Booking::getId, bookingId)
                    .eq(Booking::getStatus, "confirmed")
                    .set(Booking::getStatus, "cancelled")
                    .set(Booking::getLeaveReason, leaveReason)
                    .set(Booking::getLeaveTime, now));
            if (!updated) {
                throw new BusinessException(400, "该预约状态已变化，请刷新后重试");
            }
            int refunded = sysUserMapper.addHours(studentId, 1);
            if (refunded == 0) {
                throw new BusinessException(404, "用户不存在，无法退还课时");
            }
            // 提前请假自动同意：事务提交后通知对应教练与管理员
            Long coachId = booking.getCoachId();
            Long sid = studentId;
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            try {
                                SysUser student = sysUserMapper.selectById(sid);
                                String studentName = student != null ? student.getNickname() : "未知";
                                notificationService.notifyLeaveAutoApproved(coachId, bookingId, studentName);
                            } catch (Exception e) {
                                log.warn("WebSocket push for early leave failed", e);
                            }
                        }
                    });
        } else {
            // 当天请假：进入待审批；过期不退款（产品决策）
            boolean updated = update(new LambdaUpdateWrapper<Booking>()
                    .eq(Booking::getId, bookingId)
                    .eq(Booking::getStatus, "confirmed")
                    .set(Booking::getStatus, "leave_pending")
                    .set(Booking::getLeaveReason, leaveReason)
                    .set(Booking::getLeaveTime, now));
            if (!updated) {
                throw new BusinessException(400, "该预约状态已变化，请刷新后重试");
            }
            Long coachId = booking.getCoachId();
            Long sid = studentId;
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            try {
                                SysUser student = sysUserMapper.selectById(sid);
                                String studentName = student != null ? student.getNickname() : "未知";
                                notificationService.notifyCoachLeaveRequest(coachId, bookingId, studentName);
                            } catch (Exception e) {
                                log.warn("WebSocket push for leave request failed", e);
                            }
                        }
                    });
        }
    }

    @Override
    @Transactional
    public void handleLeave(Long coachId, Long bookingId, String action) {
        if (!"approve".equals(action) && !"reject".equals(action)) {
            throw new BusinessException(400, "无效操作，仅支持 approve/reject");
        }

        String lockKey = "booking_update:" + bookingId;
        String lockToken = tryLock(lockKey, Duration.ofSeconds(30));
        if (lockToken == null) {
            throw new BusinessException(400, "该预约正在处理中，请稍后重试");
        }
        registerUnlock(lockKey, lockToken);

        Booking booking = getById(bookingId);
        if (booking == null) {
            throw new BusinessException(404, "预约不存在");
        }
        if (!booking.getCoachId().equals(coachId)) {
            throw new BusinessException(403, "无权操作");
        }
        if (!"leave_pending".equals(booking.getStatus())) {
            throw new BusinessException(400, "该预约没有待处理的请假申请");
        }

        Long studentId = booking.getStudentId();
        boolean approved = "approve".equals(action);

        boolean updated = update(new LambdaUpdateWrapper<Booking>()
                .eq(Booking::getId, bookingId)
                .eq(Booking::getStatus, "leave_pending")
                .set(Booking::getStatus, approved ? "cancelled" : "confirmed"));
        if (!updated) {
            throw new BusinessException(400, "该预约状态已变化，请刷新后重试");
        }

        if (approved) {
            int refunded = sysUserMapper.addHours(studentId, 1);
            if (refunded == 0) {
                throw new BusinessException(404, "用户不存在，无法退还课时");
            }
        }

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            if (approved) {
                                notificationService.notifyStudentLeaveApproved(studentId, bookingId);
                            } else {
                                notificationService.notifyStudentLeaveRejected(studentId, bookingId);
                            }
                        } catch (Exception e) {
                            log.warn("WebSocket push for leave {} failed", action, e);
                        }
                    }
                });
    }

    // ==================== 过期结算 ====================

    @Override
    public int processExpiredBookings() {
        return bookingExpiryService.processExpiredBookings();
    }

    // ==================== 查询 ====================

    @Override
    public PageHelper<BookingVO> getStudentBookings(Long studentId, LocalDate date, Integer pageNum, Integer pageSize) {
        processExpiredBookings();
        int safePageNum = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int safePageSize = pageSize == null || pageSize < 1 ? 10 : pageSize;
        LambdaQueryWrapper<Booking> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Booking::getStudentId, studentId);
        if (date != null) {
            wrapper.eq(Booking::getScheduleDate, date);
        }
        wrapper.last("ORDER BY CASE status WHEN 'leave_pending' THEN 0 WHEN 'pending' THEN 1 WHEN 'confirmed' THEN 2 ELSE 3 END ASC, create_time DESC");
        Page<Booking> page = page(new Page<>(safePageNum, safePageSize), wrapper);
        return new PageHelper<>(safePageNum, safePageSize, page.getTotal(), buildBookingVOs(page.getRecords()));
    }

    @Override
    public PageHelper<BookingVO> getCoachBookings(Long coachId, LocalDate date, Integer pageNum, Integer pageSize) {
        processExpiredBookings();
        int safePageNum = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int safePageSize = pageSize == null || pageSize < 1 ? 10 : pageSize;
        LambdaQueryWrapper<Booking> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Booking::getCoachId, coachId);
        if (date != null) {
            wrapper.eq(Booking::getScheduleDate, date);
        }
        wrapper.last("ORDER BY CASE status WHEN 'leave_pending' THEN 0 WHEN 'pending' THEN 1 WHEN 'confirmed' THEN 2 ELSE 3 END ASC, create_time DESC");
        Page<Booking> page = page(new Page<>(safePageNum, safePageSize), wrapper);
        return new PageHelper<>(safePageNum, safePageSize, page.getTotal(), buildBookingVOs(page.getRecords()));
    }

    @Override
    public PageHelper<BookingVO> getHistory(Long studentId, Integer pageNum, Integer pageSize) {
        processExpiredBookings();
        int safePageNum = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int safePageSize = pageSize == null || pageSize < 1 ? 10 : pageSize;
        LambdaQueryWrapper<Booking> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Booking::getStudentId, studentId)
               .eq(Booking::getStatus, "completed")
               .orderByDesc(Booking::getScheduleDate)
               .orderByDesc(Booking::getCreateTime);
        Page<Booking> page = page(new Page<>(safePageNum, safePageSize), wrapper);
        return new PageHelper<>(safePageNum, safePageSize, page.getTotal(), buildBookingVOs(page.getRecords()));
    }

    private List<BookingVO> buildBookingVOs(List<Booking> bookings) {
        if (bookings == null || bookings.isEmpty()) {
            return Collections.emptyList();
        }
        // 批量取学生/教练/场地名称，避免每条预约 3 次额外查询（N+1）
        List<Long> userIds = bookings.stream()
                .flatMap(b -> java.util.stream.Stream.of(b.getStudentId(), b.getCoachId()))
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, SysUser> userMap = userIds.isEmpty() ? new HashMap<>()
                : sysUserMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, u -> u));
        List<Long> venueIds = bookings.stream().map(Booking::getVenueId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, Venue> venueMap = venueIds.isEmpty() ? new HashMap<>()
                : venueMapper.selectBatchIds(venueIds).stream()
                .collect(Collectors.toMap(Venue::getId, v -> v));
        List<BookingVO> result = bookings.stream().map(booking -> {
            BookingVO vo = new BookingVO();
            BeanUtils.copyProperties(booking, vo);

            SysUser student = userMap.get(booking.getStudentId());
            if (student != null) {
                vo.setStudentName(student.getNickname());
            }

            SysUser coach = userMap.get(booking.getCoachId());
            if (coach != null) {
                vo.setCoachName(coach.getNickname());
            }

            Venue venue = venueMap.get(booking.getVenueId());
            if (venue != null) {
                vo.setVenueName(venue.getName());
            }

            return vo;
        }).collect(Collectors.toList());

        // 批量补充评语（仅已完成预约可能已有评语；未写则保持 null）
        List<Long> bookingIds = bookings.stream().map(Booking::getId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        if (!bookingIds.isEmpty()) {
            List<CourseComment> comments = courseCommentMapper.selectList(
                    new LambdaQueryWrapper<CourseComment>().in(CourseComment::getBookingId, bookingIds));
            if (comments != null && !comments.isEmpty()) {
                Map<Long, CourseComment> commentMap = comments.stream()
                        .filter(c -> c.getBookingId() != null)
                        .collect(Collectors.toMap(CourseComment::getBookingId, c -> c, (a, b) -> a));
                for (BookingVO vo : result) {
                    CourseComment c = commentMap.get(vo.getId());
                    if (c == null) {
                        continue;
                    }
                    vo.setCommentId(c.getId());
                    vo.setCommentRating(c.getRating());
                    vo.setCommentContent(c.getContent());
                    vo.setCommentTags(CourseCommentService.splitTags(c.getTags()));
                    vo.setCommentTime(c.getUpdateTime() != null ? c.getUpdateTime() : c.getCreateTime());
                }
            }
        }
        return result;
    }

    // ==================== 统计 ====================

    @Override
    public List<VenueStatsVO> getVenueStats(LocalDate startDate, LocalDate endDate) {
        processExpiredBookings();
        List<VenueStatsVO> result = baseMapper.getVenueStats(startDate, endDate);
        log.info("getVenueStats result: {}", result);
        return result;
    }

    @Override
    public List<CoachStatsVO> getCoachStats(LocalDate startDate, LocalDate endDate) {
        processExpiredBookings();
        return baseMapper.getCoachStats(startDate, endDate);
    }

    @Override
    public List<StudentStatsVO> getStudentStats(LocalDate startDate, LocalDate endDate) {
        processExpiredBookings();
        return baseMapper.getStudentStats(startDate, endDate);
    }
}
