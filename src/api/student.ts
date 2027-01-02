import { http } from "@/utils/http";
import type {
  BookingVO,
  CoachInfo,
  CourseComment,
  PageQuery,
  PageResult,
  ScheduleVO,
  StudentInfo
} from "./types";

export type {
  BookingVO,
  CoachInfo,
  CourseComment,
  ScheduleVO,
  StudentInfo
} from "./types";
export type { PageQuery, PageResult } from "./types";

/** 查看可预约时段（分页，PageHelper；status 表示排课启停，不再有“已满”语义） */
export const getSchedulesApi = (
  params?: { date?: string; coachId?: number } & PageQuery
) => {
  return http.request<PageResult<ScheduleVO>>("get", "/student/schedules", {
    params
  });
};

/** 预约课程（同一学生同一时间不可重叠，同一排课可多人预约，无容量上限） */
export const bookApi = (scheduleId: number) => {
  return http.request<number>("post", `/student/book/${scheduleId}`);
};

/** 查看我的预约（分页，PageHelper；不传 date 即全部日期） */
export const getMyBookingsApi = (params?: { date?: string } & PageQuery) => {
  return http.request<PageResult<BookingVO>>("get", "/student/bookings", {
    params
  });
};

/** 查看上课历史（分页，PageHelper） */
export const getHistoryApi = (params?: PageQuery) => {
  return http.request<PageResult<BookingVO>>("get", "/student/history", {
    params
  });
};

/** 我的课堂评语（只返回自己的评语；按上课日期倒序） */
export const getStudentCommentsApi = (params?: PageQuery) => {
  return http.request<PageResult<CourseComment>>("get", "/student/comments", {
    params
  });
};

/** 取消预约（仅 pending 可取消） */
export const cancelBookingApi = (bookingId: number) => {
  return http.request<null>("post", `/student/cancel/${bookingId}`);
};

/** 申请请假（仅 confirmed 可请假；reason 必填；提前请假自动退课时，当天请假待教练审批） */
export const leaveBookingApi = (bookingId: number, reason: string) => {
  return http.request<null>("post", `/student/leave/${bookingId}`, {
    params: { reason }
  });
};

/** 查看所有教练（不分页） */
export const getCoachesApi = () => {
  return http.request<CoachInfo[]>("get", "/student/coaches");
};

/** 查看个人信息 */
export const getMyInfoApi = () => {
  return http.request<StudentInfo>("get", "/student/info");
};
