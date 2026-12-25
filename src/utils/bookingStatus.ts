/** 预约状态公共映射（学生端/教练端预约列表共用，覆盖后端全部 7 种状态 + 旧 leave） */

export type TagType = "primary" | "success" | "info" | "warning" | "danger";

export type BookingStatusMeta = {
  label: string;
  type: TagType;
};

/**
 * 状态说明（与 API.md 对齐）：
 * - pending       学生已预约，等待教练确认
 * - confirmed     教练已确认（已扣 1 课时），等待上课
 * - completed     已上课（时间到自动完成 / 统计口径）
 * - cancelled     已取消（学生取消 / 提前请假 / 同意请假）
 * - rejected      教练拒绝预约
 * - no_confirm    预约时间已过，教练未确认
 * - leave_pending 当天请假，等待教练审批
 * - leave         旧状态（已请假），仅做兼容展示
 */
export const BOOKING_STATUS_MAP: Record<string, BookingStatusMeta> = {
  pending: { label: "待确认", type: "warning" },
  confirmed: { label: "已确认", type: "primary" },
  completed: { label: "已完成", type: "success" },
  cancelled: { label: "已取消", type: "info" },
  rejected: { label: "已拒绝", type: "danger" },
  no_confirm: { label: "未确认", type: "danger" },
  leave_pending: { label: "请假待审批", type: "warning" },
  leave: { label: "已请假", type: "info" }
};

/** 获取状态展示元信息；未知状态原样展示并兜底为 info 色 */
export function getBookingStatus(status?: string | null): BookingStatusMeta {
  if (!status) return { label: "--", type: "info" };
  return BOOKING_STATUS_MAP[status] ?? { label: status, type: "info" };
}

/** 该预约是否仍属于“有效预约”（占用时段、不可重复预约） */
export function isActiveBookingStatus(status?: string | null): boolean {
  return ["pending", "confirmed", "leave_pending"].includes(status || "");
}
