import type { NotificationEvent } from "@/api/types";
import type { TagType } from "@/utils/bookingStatus";

export type NotificationTypeMeta = {
  /** 标签文案 */
  label: string;
  /** 通知中心/铃铛标签颜色 */
  type: TagType;
  /** 通知标题（ElNotification / 通知中心兜底标题） */
  title: string;
  /** ElNotification 的图标语义 */
  notifyType: "success" | "warning" | "info" | "error";
};

/** WebSocket / 通知中心的事件类型映射（覆盖后端全部通知类型） */
export const NOTIFICATION_TYPE_MAP: Record<string, NotificationTypeMeta> = {
  BOOKING_NEW: {
    label: "新预约",
    type: "warning",
    title: "新预约通知",
    notifyType: "warning"
  },
  LEAVE_NEW: {
    label: "请假申请",
    type: "warning",
    title: "学生请假申请",
    notifyType: "warning"
  },
  LEAVE_AUTO_APPROVED: {
    label: "提前请假",
    type: "info",
    title: "学生提前请假",
    notifyType: "info"
  },
  BOOKING_CONFIRMED: {
    label: "预约已确认",
    type: "success",
    title: "预约已确认",
    notifyType: "success"
  },
  BOOKING_REJECTED: {
    label: "预约被拒绝",
    type: "danger",
    title: "预约被拒绝",
    notifyType: "error"
  },
  LEAVE_APPROVED: {
    label: "请假已批准",
    type: "success",
    title: "请假已批准",
    notifyType: "success"
  },
  LEAVE_REJECTED: {
    label: "请假被拒绝",
    type: "danger",
    title: "请假被拒绝",
    notifyType: "error"
  }
};

const DEFAULT_META: NotificationTypeMeta = {
  label: "系统通知",
  type: "info",
  title: "系统通知",
  notifyType: "info"
};

export function getNotificationTypeMeta(
  type?: string | null
): NotificationTypeMeta {
  if (!type) return DEFAULT_META;
  return NOTIFICATION_TYPE_MAP[type] ?? DEFAULT_META;
}

/** WebSocket 事件未携带 message 时，根据事件类型/人名生成兜底文案 */
export function buildNotificationContent(event: NotificationEvent): string {
  switch (event.type) {
    case "BOOKING_NEW":
      return event.studentName
        ? `学生 ${event.studentName} 预约了课程`
        : "有新的预约，请及时处理";
    case "LEAVE_NEW":
      return event.studentName
        ? `学生 ${event.studentName} 申请请假`
        : "有新的请假申请，请及时处理";
    case "LEAVE_AUTO_APPROVED":
      return event.studentName
        ? `学生 ${event.studentName} 已提前请假，课程已取消并退还 1 课时`
        : "有学生提前请假，课程已取消并退还 1 课时";
    case "BOOKING_CONFIRMED":
      return event.coachName
        ? `教练 ${event.coachName} 已确认您的预约`
        : "教练已确认您的预约";
    case "BOOKING_REJECTED":
      return "教练拒绝了您的预约";
    case "LEAVE_APPROVED":
      return "您的请假申请已通过";
    case "LEAVE_REJECTED":
      return "您的请假申请被拒绝";
    default:
      return event.message || getNotificationTypeMeta(event.type).title;
  }
}
