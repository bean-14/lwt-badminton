import { http } from "@/utils/http";
import type { PageQuery, PageResult } from "./types";

/** ===== 学生端“时段班课”API（仿小程序 pages/slots） ===== */

/** 学生分组概况：grouped=false 时不可报名 */
export type StudentSlotProfile = {
  groupId?: number | null;
  groupName?: string | null;
  grouped: boolean;
};

/** 可报名时段（GET /student/time-slots；只返回 OPEN 且未截止的时段） */
export type StudentTimeSlot = {
  id: number;
  templateId?: number | null;
  title: string;
  venueId?: number | null;
  venueName?: string | null;
  scheduleDate: string;
  startTime?: string | null;
  endTime?: string | null;
  signupDeadline?: string | null;
  minGroupSize?: number | null;
  status?: string | null;
  signupCount?: number | null;
  groupSignupCount?: number | null;
  version?: number | null;
  createTime?: string | null;
};

export type StudentSignupStatus =
  | "REGISTERED"
  | "CANCELLED"
  | "VOIDED"
  | "CONVERTED"
  | "EXCLUDED";

/** 我的报名记录（GET /student/signups 分页） */
export type StudentSignup = {
  id: number;
  timeSlotId: number;
  timeSlotTitle?: string | null;
  venueId?: number | null;
  venueName?: string | null;
  scheduleDate?: string | null;
  startTime?: string | null;
  endTime?: string | null;
  studentId?: number;
  studentName?: string | null;
  groupId?: number | null;
  groupName?: string | null;
  classId?: number | null;
  classStatus?: string | null;
  coachScheduleId?: number | null;
  coachId?: number | null;
  coachName?: string | null;
  excludedReason?: string | null;
  status: StudentSignupStatus;
  version: number;
  createTime?: string | null;
};

/** 我的分组概况 */
export const getStudentSlotProfileApi = () => {
  return http.request<StudentSlotProfile>("get", "/student/slotclass/profile");
};

/** 可报名时段列表（不分页） */
export const getOpenTimeSlotsApi = () => {
  return http.request<StudentTimeSlot[]>("get", "/student/time-slots");
};

/** 我的报名记录（分页） */
export const getMySlotSignupsApi = (params?: PageQuery) => {
  return http.request<PageResult<StudentSignup>>("get", "/student/signups", {
    params
  });
};

/** 报名某个时段（不扣课时；仅意向登记） */
export const signupTimeSlotApi = (timeSlotId: number) => {
  return http.request<StudentSignup>(
    "post",
    `/student/time-slots/${timeSlotId}/signup`
  );
};

/** 取消报名（需 version 乐观锁） */
export const cancelSlotSignupApi = (signupId: number, version: number) => {
  return http.request<StudentSignup>(
    "post",
    `/student/signups/${signupId}/cancel`,
    { data: { version } }
  );
};
