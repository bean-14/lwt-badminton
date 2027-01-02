import { http } from "@/utils/http";
import type {
  BookingVO,
  CoachCommentSummary,
  CoachCommentTask,
  CoachScheduleStudents,
  CourseComment,
  PageQuery,
  PageResult,
  ScheduleBatchRange,
  ScheduleBatchResult,
  ScheduleVO,
  Venue
} from "./types";

export type {
  BookingVO,
  CoachCommentSummary,
  CoachCommentTask,
  CoachEnrollmentStudent,
  CoachScheduleStudents,
  CourseComment,
  ScheduleBatchRange,
  ScheduleBatchResult,
  ScheduleBatchSkipped,
  ScheduleVO,
  Venue
} from "./types";
export type { PageQuery, PageResult } from "./types";

/** 教练可读场地列表（仅启用，不分页；教练端排课下拉专用） */
export const getCoachVenuesApi = () => {
  return http.request<Venue[]>("get", "/coach/venues");
};

/** 设置可预约时段 */
export const addScheduleApi = (data: {
  coachId: number;
  venueId: number;
  scheduleDate: string;
  startTime: string;
  endTime: string;
}) => {
  return http.request<null>("post", "/coach/schedule", { data });
};

/**
 * 重复添加时段（教练端排课管理“重复添加”）：
 * 模板 = 场地 + 开始/结束时间；从 startDate 起连续添加 range=day(1 天)/week(7 天)/month(30 天)。
 * 逐日按单条排课规则校验；冲突/已过期日期跳过并返回原因（部分成功）。
 */
export const addSchedulesBatchApi = (data: {
  venueId: number;
  startDate: string;
  startTime: string;
  endTime: string;
  range: ScheduleBatchRange;
}) => {
  return http.request<ScheduleBatchResult>("post", "/coach/schedule/batch", {
    data
  });
};

/** 查看我的排课（分页，PageHelper） */
export const getMySchedulesApi = (params?: { date?: string } & PageQuery) => {
  return http.request<PageResult<ScheduleVO>>("get", "/coach/schedules", {
    params
  });
};

/**
 * 查看某节排课的报名学生（教练端“查看课程”组件 / 详情页）
 * 返回课程摘要 + 按报名先后排序的完整学生名单（含待确认/已确认/请假待审批/已完成）。
 */
export const getScheduleStudentsApi = (scheduleId: number) => {
  return http.request<CoachScheduleStudents>(
    "get",
    `/coach/schedules/${scheduleId}/students`
  );
};

/** 启用/禁用排课时段（启用时后端会校验冲突） */
export const toggleScheduleApi = (scheduleId: number, enable: boolean) => {
  return http.request<null>("put", `/coach/schedule/${scheduleId}/toggle`, {
    params: { enable }
  });
};

/** 删除排课时段（含有效预约的时段会被后端拦截） */
export const deleteScheduleApi = (scheduleId: number) => {
  return http.request<null>("delete", `/coach/schedule/${scheduleId}`);
};

/** 查看预约列表（分页，PageHelper） */
export const getCoachBookingsApi = (params?: { date?: string } & PageQuery) => {
  return http.request<PageResult<BookingVO>>("get", "/coach/bookings", {
    params
  });
};

/** 确认预约（接收预约并扣减学生 1 课时） */
export const confirmBookingApi = (bookingId: number) => {
  return http.request<null>("post", `/coach/confirm/${bookingId}`);
};

/** 拒绝预约（仅 pending 可拒绝） */
export const rejectBookingApi = (bookingId: number) => {
  return http.request<null>("post", `/coach/reject/${bookingId}`);
};

/** 处理学生请假申请：approve=同意并退还课时，reject=拒绝 */
export const handleLeaveApi = (
  bookingId: number,
  action: "approve" | "reject"
) => {
  return http.request<null>("post", `/coach/handle-leave/${bookingId}`, {
    params: { action }
  });
};

// ==================== 课后评语（2027-01-02） ====================

/** 教练端“课堂评语”任务列表：status=all/pending/done；keyword 匹配学生昵称/用户名；待写优先、按课程倒序 */
export const getCommentTasksApi = (
  params?: {
    status?: "all" | "pending" | "done";
    keyword?: string;
  } & PageQuery
) => {
  return http.request<PageResult<CoachCommentTask>>(
    "get",
    "/coach/comments/tasks",
    {
      params
    }
  );
};

/** 教练端“课堂评语”统计：已完成课次 / 已写 / 待写 / 评分数 / 平均分 */
export const getCommentSummaryApi = () => {
  return http.request<CoachCommentSummary>("get", "/coach/comments/summary");
};

/** 撰写 / 修改评语（按 bookingId upsert；仅已完成课程可写；rating 可空、tags 最多 5 个） */
export const saveCourseCommentApi = (data: {
  bookingId: number;
  content: string;
  rating?: number | null;
  tags?: string[];
}) => {
  return http.request<CourseComment>("put", "/coach/comments", { data });
};

/** 撤回评语（幂等；仅本人名下预约） */
export const deleteCourseCommentApi = (bookingId: number) => {
  return http.request<null>("delete", `/coach/comments/${bookingId}`);
};
