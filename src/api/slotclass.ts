import { http } from "@/utils/http";
import type { PageQuery, PageResult } from "./types";

/** ===== 时段班课（M12 移植）管理端 API ===== */

export type StudentGroup = {
  id: number;
  name: string;
  description?: string | null;
  status: "ACTIVE" | "DISABLED";
  version: number;
  createTime?: string;
  updateTime?: string;
};

export type StudentWithGroup = {
  id: number;
  username: string;
  nickname?: string | null;
  phone?: string | null;
  userType?: string;
  remainingHours?: number | null;
  status?: number | null;
  groupId?: number | null;
  groupName?: string | null;
};

export type TemplateDay = {
  dayOfWeek?: number | null;
  occurrenceDate?: string | null;
  startTime: string;
  endTime: string;
};

export type TimeSlotTemplate = {
  id: number;
  title: string;
  venueId: number;
  venueName?: string | null;
  recurrence: "ONCE" | "WEEKLY";
  activeFrom?: string | null;
  activeUntil?: string | null;
  signupCutoffHours: number;
  minGroupSize: number;
  status: "ACTIVE" | "DISABLED";
  days: TemplateDay[];
  version: number;
  createTime?: string;
  updateTime?: string;
};

export type TemplateDayPayload = {
  dayOfWeek?: number | null;
  occurrenceDate?: string | null;
  startTime: string;
  endTime: string;
};

export type TemplateCreatePayload = {
  title: string;
  venueId: number;
  recurrence: "ONCE" | "WEEKLY";
  activeFrom?: string | null;
  activeUntil?: string | null;
  signupCutoffHours: number;
  minGroupSize: number;
  days: TemplateDayPayload[];
};

export type TemplateUpdatePayload = TemplateCreatePayload & {
  status: "ACTIVE" | "DISABLED";
  version: number;
};

export type TimeSlotItem = {
  id: number;
  templateId: number | null;
  title: string;
  venueId: number;
  venueName?: string | null;
  scheduleDate: string;
  startTime: string;
  endTime: string;
  signupDeadline: string;
  minGroupSize: number;
  status: "OPEN" | "CLOSED" | "SETTLED" | "CANCELLED";
  signupCount?: number | null;
  groupSignupCount?: number | null;
  version: number;
  createTime?: string;
};

export type SlotClassMember = {
  signupId: number;
  studentId: number;
  studentName: string;
  groupId?: number | null;
  groupName?: string | null;
  remainingHours?: number | null;
  excludedReason?: string | null;
  status: "REGISTERED" | "CANCELLED" | "VOIDED" | "CONVERTED" | "EXCLUDED";
  version: number;
};

export type SlotClassItem = {
  id: number;
  timeSlotId: number;
  timeSlotTitle?: string | null;
  groupId: number;
  groupName?: string | null;
  venueId: number;
  venueName?: string | null;
  scheduleDate: string;
  startTime: string;
  endTime: string;
  coachId?: number | null;
  coachName?: string | null;
  coachScheduleId?: number | null;
  memberCount: number;
  status: "FORMED" | "ASSIGNED" | "BLOCKED" | "DISMISSED";
  version: number;
  createTime?: string;
  updateTime?: string;
  members: SlotClassMember[];
};

export type SlotSignupStatus =
  | "REGISTERED"
  | "CANCELLED"
  | "VOIDED"
  | "CONVERTED"
  | "EXCLUDED";

export type SlotSignupItem = {
  id: number;
  timeSlotId: number;
  timeSlotTitle?: string;
  venueName?: string;
  scheduleDate?: string;
  startTime?: string;
  endTime?: string;
  studentId: number;
  studentName?: string;
  groupId?: number | null;
  groupName?: string | null;
  classId?: number | null;
  classStatus?: string | null;
  coachScheduleId?: number | null;
  coachId?: number | null;
  coachName?: string | null;
  excludedReason?: string | null;
  status: SlotSignupStatus;
  version: number;
  createTime?: string;
};

export type VersionPayload = { version: number };
export type AssignCoachPayload = { coachId: number; version: number };
export type DismissClassPayload = { reason: string; version: number };

// ---------- 学员分组 ----------

export const listStudentGroupsApi = (params?: PageQuery) =>
  http.request<PageResult<StudentGroup>>("get", "/admin/slotclass/groups", {
    params
  });

export const createStudentGroupApi = (data: {
  name: string;
  description?: string;
  status: "ACTIVE" | "DISABLED";
}) => http.request<StudentGroup>("post", "/admin/slotclass/groups", { data });

export const updateStudentGroupApi = (
  id: number,
  data: {
    name: string;
    description?: string;
    status: "ACTIVE" | "DISABLED";
    version: number;
  }
) =>
  http.request<StudentGroup>("put", `/admin/slotclass/groups/${id}`, { data });

export const deleteStudentGroupApi = (id: number) =>
  http.request<null>("delete", `/admin/slotclass/groups/${id}`);

export const listSlotStudentsApi = (
  params?: PageQuery & {
    keyword?: string;
    groupId?: number;
    ungrouped?: boolean;
  }
) =>
  http.request<PageResult<StudentWithGroup>>(
    "get",
    "/admin/slotclass/students",
    { params }
  );

export const assignStudentGroupApi = (
  studentId: number,
  groupId: number | null
) =>
  http.request<null>("put", `/admin/slotclass/students/${studentId}/group`, {
    data: { groupId }
  });

// ---------- 时段模板 ----------

export const listTimeSlotTemplatesApi = (
  params?: PageQuery & { status?: string }
) =>
  http.request<PageResult<TimeSlotTemplate>>(
    "get",
    "/admin/slotclass/templates",
    { params }
  );

export const createTimeSlotTemplateApi = (data: TemplateCreatePayload) =>
  http.request<TimeSlotTemplate>("post", "/admin/slotclass/templates", {
    data
  });

export const updateTimeSlotTemplateApi = (
  id: number,
  data: TemplateUpdatePayload
) =>
  http.request<TimeSlotTemplate>("put", `/admin/slotclass/templates/${id}`, {
    data
  });

export const disableTimeSlotTemplateApi = (id: number, version: number) =>
  http.request<TimeSlotTemplate>(
    "post",
    `/admin/slotclass/templates/${id}/disable`,
    { data: { version } }
  );

export const cancelTemplateInstancesApi = (id: number, version: number) =>
  http.request<{ cancelled: number }>(
    "post",
    `/admin/slotclass/templates/${id}/cancel-instances`,
    { data: { version } }
  );

export const expandWeeklyTimeSlotsApi = () =>
  http.request<{ created: number }>(
    "post",
    "/admin/slotclass/templates/expand",
    { data: {} }
  );

// ---------- 时段实例 ----------

export const listTimeSlotsApi = (
  params?: PageQuery & {
    templateId?: number;
    status?: string;
    dateFrom?: string;
    dateTo?: string;
  }
) =>
  http.request<PageResult<TimeSlotItem>>("get", "/admin/slotclass/time-slots", {
    params
  });

export const cancelTimeSlotApi = (id: number, version: number) =>
  http.request<TimeSlotItem>(
    "post",
    `/admin/slotclass/time-slots/${id}/cancel`,
    {
      data: { version }
    }
  );

// ---------- 成班 / 分配 ----------

export const listSlotClassesApi = (
  params?: PageQuery & { status?: string; timeSlotId?: number }
) =>
  http.request<PageResult<SlotClassItem>>("get", "/admin/slotclass/classes", {
    params
  });

export const assignSlotClassCoachApi = (
  classId: number,
  data: AssignCoachPayload
) =>
  http.request<SlotClassItem>(
    "post",
    `/admin/slotclass/classes/${classId}/assign`,
    { data }
  );

export const dismissSlotClassApi = (
  classId: number,
  data: DismissClassPayload
) =>
  http.request<SlotClassItem>(
    "post",
    `/admin/slotclass/classes/${classId}/dismiss`,
    { data }
  );

export const listSlotSignupsApi = (
  params?: PageQuery & {
    status?: string;
    classId?: number;
    timeSlotId?: number;
  }
) =>
  http.request<PageResult<SlotSignupItem>>("get", "/admin/slotclass/signups", {
    params
  });

export const retrySlotSignupApi = (signupId: number, version: number) =>
  http.request<SlotSignupItem>(
    "post",
    `/admin/slotclass/signups/${signupId}/retry`,
    { data: { version } }
  );

export const withdrawSlotSignupApi = (signupId: number) =>
  http.request<null>("delete", `/admin/slotclass/signups/${signupId}`);
