package edu.scau.mis.lwt.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import edu.scau.mis.lwt.common.exception.BusinessException;
import edu.scau.mis.lwt.common.utils.PageHelper;
import edu.scau.mis.lwt.mapper.BookingMapper;
import edu.scau.mis.lwt.mapper.CourseCommentMapper;
import edu.scau.mis.lwt.mapper.SysUserMapper;
import edu.scau.mis.lwt.mapper.VenueMapper;
import edu.scau.mis.lwt.pojo.dto.CourseCommentDTO;
import edu.scau.mis.lwt.pojo.entity.Booking;
import edu.scau.mis.lwt.pojo.entity.CourseComment;
import edu.scau.mis.lwt.pojo.entity.SysUser;
import edu.scau.mis.lwt.pojo.entity.Venue;
import edu.scau.mis.lwt.pojo.vo.CoachCommentSummaryVO;
import edu.scau.mis.lwt.pojo.vo.CoachCommentTaskVO;
import edu.scau.mis.lwt.pojo.vo.CourseCommentVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 教练课后评语服务（2027-01-02）：
 * <ul>
 *   <li>教练端“课堂评语”：以“已完成预约（一节课·一位学生）”为任务；待写 / 已写 / 全部筛选 + 关键词搜索 + 分页；
 *       每条已完成预约最多一条评语，可反复修改；</li>
 *   <li>撰写/修改：PUT /coach/comments（按 bookingId upsert）；仅本人名下且 status=completed 的预约可写；
 *       评语 1~500 字（去首尾空白）；评分 1~5 可空；标签最多 5 个、每个 ≤12 字；</li>
 *   <li>撤回：DELETE /coach/comments/{bookingId}（仅本人名下预约；可重复调用）；</li>
 *   <li>学生端：GET /student/comments 只返回自己的评语（含教练/场地/课程信息）；</li>
 *   <li>列表/汇总由预约 + 评语 + 用户/场地批量拼装，避免 N+1。</li>
 * </ul>
 */
@Service
public class CourseCommentService {

    private static final Set<String> TASK_STATUS = Set.of("all", "pending", "done");
    private static final int MAX_CONTENT_LENGTH = 500;
    private static final int MAX_TAGS = 5;
    private static final int MAX_TAG_LENGTH = 12;
    private static final int MAX_PAGE_SIZE = 100;

    private final BookingMapper bookingMapper;
    private final CourseCommentMapper courseCommentMapper;
    private final SysUserMapper sysUserMapper;
    private final VenueMapper venueMapper;

    public CourseCommentService(BookingMapper bookingMapper,
                                CourseCommentMapper courseCommentMapper,
                                SysUserMapper sysUserMapper,
                                VenueMapper venueMapper) {
        this.bookingMapper = bookingMapper;
        this.courseCommentMapper = courseCommentMapper;
        this.sysUserMapper = sysUserMapper;
        this.venueMapper = venueMapper;
    }

    // ==================== 标签工具 ====================

    /** 把数据库中的逗号分隔标签拆成列表（去空白、去重、保序） */
    public static List<String> splitTags(String tags) {
        if (tags == null || tags.trim().isEmpty()) {
            return Collections.emptyList();
        }
        return Arrays.stream(tags.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .collect(Collectors.toList());
    }

    // ==================== 教练端：写 / 改 / 撤回 ====================

    /**
     * 撰写或修改评语（按 bookingId upsert）。
     * 仅当前教练名下、状态为 completed 的预约可写；已有评语则更新内容/评分/标签并刷新 updateTime。
     */
    @Transactional(rollbackFor = Exception.class)
    public CourseCommentVO saveComment(Long coachId, CourseCommentDTO dto) {
        if (dto == null) {
            throw new BusinessException(400, "评语参数不能为空");
        }
        if (dto.getBookingId() == null) {
            throw new BusinessException(400, "预约ID不能为空");
        }
        String content = dto.getContent() == null ? "" : dto.getContent().trim();
        if (content.isEmpty()) {
            throw new BusinessException(400, "评语内容不能为空");
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new BusinessException(400, "评语内容不能超过 500 字");
        }
        Integer rating = dto.getRating();
        if (rating != null && (rating < 1 || rating > 5)) {
            throw new BusinessException(400, "课堂表现评分需在 1~5 之间");
        }
        List<String> tags = normalizeTags(dto.getTags());

        Booking booking = bookingMapper.selectById(dto.getBookingId());
        if (booking == null) {
            throw new BusinessException(404, "预约不存在");
        }
        if (!Objects.equals(booking.getCoachId(), coachId)) {
            throw new BusinessException(403, "无权评价该课程");
        }
        if (!"completed".equals(booking.getStatus())) {
            throw new BusinessException(400, "仅已完成课程可撰写评语");
        }

        // 截断到秒：与 MySQL DATETIME 精度一致，新建/修改返回的 createTime/updateTime 可稳定比较
        LocalDateTime now = LocalDateTime.now().withNano(0);
        CourseComment existing = courseCommentMapper.selectOne(new LambdaQueryWrapper<CourseComment>()
                .eq(CourseComment::getBookingId, booking.getId()));
        CourseComment comment;
        if (existing != null) {
            existing.setContent(content);
            existing.setRating(rating);
            existing.setTags(tags.isEmpty() ? null : String.join(",", tags));
            existing.setUpdateTime(now);
            // 用显式 set：可把 rating / tags 清空为 NULL（updateById 默认忽略 null 字段）
            // 用字符串列名 UpdateWrapper：显式 set 可把 rating/tags 清空为 NULL；也不依赖实体 lambda 缓存
            courseCommentMapper.update(null, new UpdateWrapper<CourseComment>()
                    .eq("id", existing.getId())
                    .set("content", content)
                    .set("rating", rating)
                    .set("tags", existing.getTags())
                    .set("update_time", now));
            comment = existing;
        } else {
            comment = new CourseComment();
            comment.setBookingId(booking.getId());
            comment.setCoachId(booking.getCoachId());
            comment.setStudentId(booking.getStudentId());
            comment.setRating(rating);
            comment.setContent(content);
            comment.setTags(tags.isEmpty() ? null : String.join(",", tags));
            comment.setCreateTime(now);
            comment.setUpdateTime(now);
            courseCommentMapper.insert(comment);
        }
        return toVO(comment, booking, loadUsers(pointValues(booking)), loadVenues(pointValues(booking)));
    }

    /**
     * 撤回评语（幂等：评语已不存在也返回成功）。
     * 校验预约存在且归属当前教练；不强制 completed（历史遗留可直接清理）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteComment(Long coachId, Long bookingId) {
        if (bookingId == null) {
            throw new BusinessException(400, "预约ID不能为空");
        }
        Booking booking = bookingMapper.selectById(bookingId);
        if (booking == null) {
            throw new BusinessException(404, "预约不存在");
        }
        if (!Objects.equals(booking.getCoachId(), coachId)) {
            throw new BusinessException(403, "无权撤回该评语");
        }
        courseCommentMapper.delete(new LambdaQueryWrapper<CourseComment>()
                .eq(CourseComment::getBookingId, bookingId));
    }

    // ==================== 教练端：任务列表 / 汇总 ====================

    /**
     * 教练端课堂评语任务列表。
     * 以 status=completed 的预约为任务（一节课·一位学生）：status=all|pending|done；keyword 匹配学生昵称/用户名；
     * 排序：待写优先，其次按上课日期/开始时间倒序；分页在内存中完成（与上课历史服务一致）。
     */
    public PageHelper<CoachCommentTaskVO> getCoachTasks(Long coachId, String status, String keyword,
                                                         Integer pageNum, Integer pageSize) {
        int safePageNum = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int safePageSize = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, MAX_PAGE_SIZE);
        String statusFilter = status == null || status.trim().isEmpty() ? "all" : status.trim().toLowerCase(Locale.ROOT);
        if (!TASK_STATUS.contains(statusFilter)) {
            throw new BusinessException(400, "status 仅支持 all / pending / done");
        }
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);

        List<Booking> bookings = listCompletedByCoach(coachId);
        if (bookings.isEmpty()) {
            return new PageHelper<>(safePageNum, safePageSize, 0L, Collections.emptyList());
        }
        Set<Long> userIds = new HashSet<>();
        Set<Long> venueIds = new HashSet<>();
        for (Booking b : bookings) {
            if (b.getCoachId() != null) userIds.add(b.getCoachId());
            if (b.getStudentId() != null) userIds.add(b.getStudentId());
            if (b.getVenueId() != null) venueIds.add(b.getVenueId());
        }
        Map<Long, SysUser> users = loadUsers(userIds);
        Map<Long, Venue> venues = loadVenues(venueIds);
        Map<Long, CourseComment> comments = loadComments(bookings);

        List<CoachCommentTaskVO> tasks = new ArrayList<>();
        for (Booking booking : bookings) {
            SysUser student = users.get(booking.getStudentId());
            if (!kw.isEmpty() && !matchesKeyword(student, kw)) {
                continue;
            }
            CourseComment comment = comments.get(booking.getId());
            if ("pending".equals(statusFilter) && comment != null) {
                continue;
            }
            if ("done".equals(statusFilter) && comment == null) {
                continue;
            }
            CoachCommentTaskVO task = new CoachCommentTaskVO();
            task.setBookingId(booking.getId());
            task.setStudentId(booking.getStudentId());
            task.setStudentName(student != null ? student.getNickname() : null);
            task.setStudentUsername(student != null ? student.getUsername() : null);
            task.setScheduleDate(booking.getScheduleDate());
            task.setStartTime(booking.getStartTime());
            task.setEndTime(booking.getEndTime());
            task.setVenueId(booking.getVenueId());
            Venue venue = venues.get(booking.getVenueId());
            task.setVenueName(venue != null ? venue.getName() : null);
            task.setComment(comment == null ? null : toVO(comment, booking, users, venues));
            tasks.add(task);
        }
        // 待写在前；同组按上课日期/开始时间倒序（最新课次在前），再按 bookingId 升序保证稳定
        tasks.sort(Comparator
                .comparing((CoachCommentTaskVO t) -> t.getComment() == null ? 0 : 1)
                .thenComparing(CoachCommentTaskVO::getScheduleDate, Comparator.reverseOrder())
                .thenComparing(CoachCommentTaskVO::getStartTime, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(CoachCommentTaskVO::getBookingId, Comparator.nullsLast(Comparator.naturalOrder())));

        int total = tasks.size();
        int from = Math.min((safePageNum - 1) * safePageSize, total);
        int to = Math.min(from + safePageSize, total);
        return new PageHelper<>(safePageNum, safePageSize, (long) total, new ArrayList<>(tasks.subList(from, to)));
    }

    /** 教练端课堂评语头部统计：已完成课次 / 已写 / 待写 / 评分人数 / 平均评分 */
    public CoachCommentSummaryVO getCoachSummary(Long coachId) {
        List<Booking> bookings = listCompletedByCoach(coachId);
        Map<Long, CourseComment> comments = bookings.isEmpty() ? Collections.emptyMap() : loadComments(bookings);

        int commented = 0;
        int ratedCount = 0;
        double ratingSum = 0;
        for (Booking booking : bookings) {
            CourseComment c = comments.get(booking.getId());
            if (c == null) {
                continue;
            }
            commented++;
            if (c.getRating() != null) {
                ratedCount++;
                ratingSum += c.getRating();
            }
        }
        int total = bookings.size();
        CoachCommentSummaryVO summary = new CoachCommentSummaryVO();
        summary.setTotal(total);
        summary.setCommented(commented);
        summary.setPending(total - commented);
        summary.setRatedCount(ratedCount);
        summary.setAverageRating(ratedCount == 0 ? null : Math.round(ratingSum / ratedCount * 10.0) / 10.0);
        return summary;
    }

    // ==================== 学生端：我的课堂评语 ====================

    /**
     * 学生端“课堂评语”：只返回当前学生自己的评语，附带教练/场地/课程日期时间。
     * 仅返回对应预约仍为 completed 且属于该学生的评语（防止历史脏数据越权/误显）。
     * 排序：按上课日期倒序、开始时间倒序。
     */
    public PageHelper<CourseCommentVO> getStudentComments(Long studentId, Integer pageNum, Integer pageSize) {
        int safePageNum = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int safePageSize = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, MAX_PAGE_SIZE);

        List<CourseComment> comments = courseCommentMapper.selectList(new LambdaQueryWrapper<CourseComment>()
                .eq(CourseComment::getStudentId, studentId));
        if (comments == null || comments.isEmpty()) {
            return new PageHelper<>(safePageNum, safePageSize, 0L, Collections.emptyList());
        }
        List<Long> bookingIds = comments.stream().map(CourseComment::getBookingId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        if (bookingIds.isEmpty()) {
            return new PageHelper<>(safePageNum, safePageSize, 0L, Collections.emptyList());
        }
        List<Booking> bookings = bookingMapper.selectBatchIds(bookingIds);
        Map<Long, Booking> bookingMap = bookings == null ? Collections.emptyMap()
                : bookings.stream().filter(b -> b.getId() != null)
                .collect(Collectors.toMap(Booking::getId, b -> b, (a, b) -> a));

        Set<Long> userIds = new HashSet<>();
        Set<Long> venueIds = new HashSet<>();
        List<CourseComment> valid = new ArrayList<>();
        for (CourseComment c : comments) {
            Booking b = bookingMap.get(c.getBookingId());
            if (b == null || !Objects.equals(b.getStudentId(), studentId) || !"completed".equals(b.getStatus())) {
                continue;
            }
            valid.add(c);
            if (b.getCoachId() != null) userIds.add(b.getCoachId());
            if (b.getStudentId() != null) userIds.add(b.getStudentId());
            if (b.getVenueId() != null) venueIds.add(b.getVenueId());
        }
        Map<Long, SysUser> users = loadUsers(userIds);
        Map<Long, Venue> venues = loadVenues(venueIds);

        List<CourseCommentVO> rows = new ArrayList<>();
        for (CourseComment c : valid) {
            Booking b = bookingMap.get(c.getBookingId());
            CourseCommentVO vo = toVO(c, b, users, venues);
            rows.add(vo);
        }
        rows.sort(Comparator
                .comparing(CourseCommentVO::getScheduleDate, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(CourseCommentVO::getStartTime, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(CourseCommentVO::getUpdateTime, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(CourseCommentVO::getId, Comparator.nullsLast(Comparator.reverseOrder())));

        int total = rows.size();
        int from = Math.min((safePageNum - 1) * safePageSize, total);
        int to = Math.min(from + safePageSize, total);
        return new PageHelper<>(safePageNum, safePageSize, (long) total, new ArrayList<>(rows.subList(from, to)));
    }

    // ==================== 内部辅助 ====================

    private List<Booking> listCompletedByCoach(Long coachId) {
        List<Booking> bookings = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .eq(Booking::getCoachId, coachId)
                .eq(Booking::getStatus, "completed")
                .orderByDesc(Booking::getScheduleDate)
                .orderByDesc(Booking::getStartTime)
                .orderByAsc(Booking::getId));
        return bookings == null ? Collections.emptyList() : bookings;
    }

    private Map<Long, CourseComment> loadComments(List<Booking> bookings) {
        List<Long> ids = bookings.stream().map(Booking::getId).filter(Objects::nonNull).collect(Collectors.toList());
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        List<CourseComment> comments = courseCommentMapper.selectList(new LambdaQueryWrapper<CourseComment>()
                .in(CourseComment::getBookingId, ids));
        if (comments == null || comments.isEmpty()) {
            return Collections.emptyMap();
        }
        return comments.stream().filter(c -> c.getBookingId() != null)
                .collect(Collectors.toMap(CourseComment::getBookingId, c -> c, (a, b) -> a));
    }

    private Set<Long> pointValues(Booking booking) {
        Set<Long> ids = new HashSet<>();
        if (booking.getCoachId() != null) ids.add(booking.getCoachId());
        if (booking.getStudentId() != null) ids.add(booking.getStudentId());
        if (booking.getVenueId() != null) ids.add(booking.getVenueId());
        return ids;
    }

    private Map<Long, SysUser> loadUsers(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyMap();
        }
        List<SysUser> users = sysUserMapper.selectBatchIds(ids);
        if (users == null || users.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, SysUser> map = new HashMap<>();
        for (SysUser u : users) {
            if (u != null && u.getId() != null) {
                map.putIfAbsent(u.getId(), u);
            }
        }
        return map;
    }

    private Map<Long, Venue> loadVenues(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Venue> venues = venueMapper.selectBatchIds(ids);
        if (venues == null || venues.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, Venue> map = new HashMap<>();
        for (Venue v : venues) {
            if (v != null && v.getId() != null) {
                map.putIfAbsent(v.getId(), v);
            }
        }
        return map;
    }

    private boolean matchesKeyword(SysUser student, String kw) {
        if (student == null) {
            return false;
        }
        String nickname = student.getNickname() == null ? "" : student.getNickname().toLowerCase(Locale.ROOT);
        String username = student.getUsername() == null ? "" : student.getUsername().toLowerCase(Locale.ROOT);
        return nickname.contains(kw) || username.contains(kw);
    }

    private List<String> normalizeTags(List<String> rawTags) {
        List<String> tags = new ArrayList<>();
        if (rawTags == null) {
            return tags;
        }
        for (String raw : rawTags) {
            if (raw == null) {
                continue;
            }
            String tag = raw.trim();
            if (tag.isEmpty()) {
                continue;
            }
            if (tag.length() > MAX_TAG_LENGTH) {
                throw new BusinessException(400, "单个标签不能超过 12 个字");
            }
            if (!tags.contains(tag)) {
                tags.add(tag);
            }
        }
        if (tags.size() > MAX_TAGS) {
            throw new BusinessException(400, "最多选择 5 个标签");
        }
        return tags;
    }

    private CourseCommentVO toVO(CourseComment c, Booking booking,
                                 Map<Long, SysUser> users, Map<Long, Venue> venues) {
        CourseCommentVO vo = new CourseCommentVO();
        vo.setId(c.getId());
        vo.setBookingId(c.getBookingId());
        vo.setCoachId(c.getCoachId() != null ? c.getCoachId() : booking.getCoachId());
        SysUser coach = users.get(vo.getCoachId());
        if (coach != null) {
            vo.setCoachName(coach.getNickname());
        }
        vo.setStudentId(c.getStudentId() != null ? c.getStudentId() : booking.getStudentId());
        SysUser student = users.get(vo.getStudentId());
        if (student != null) {
            vo.setStudentName(student.getNickname());
        }
        Venue venue = venues.get(booking.getVenueId());
        vo.setVenueName(venue != null ? venue.getName() : null);
        vo.setScheduleDate(booking.getScheduleDate());
        vo.setStartTime(booking.getStartTime());
        vo.setEndTime(booking.getEndTime());
        vo.setRating(c.getRating());
        vo.setContent(c.getContent());
        vo.setTags(splitTags(c.getTags()));
        vo.setCreateTime(c.getCreateTime());
        vo.setUpdateTime(c.getUpdateTime() != null ? c.getUpdateTime() : c.getCreateTime());
        return vo;
    }
}
