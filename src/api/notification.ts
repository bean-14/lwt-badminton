import { http } from "@/utils/http";
import type { NotificationItem } from "./types";

export type { NotificationItem } from "./types";

/** 获取当前用户的通知列表（按 createTime 倒序，不分页） */
export const getNotificationsApi = () => {
  return http.request<NotificationItem[]>("get", "/notifications");
};

/** 单条标记已读 */
export const markNotificationReadApi = (id: number) => {
  return http.request<null>("put", `/notifications/read/${id}`);
};

/** 全部标记已读 */
export const markAllNotificationsReadApi = () => {
  return http.request<null>("put", "/notifications/read-all");
};

/** 清空当前用户全部通知 */
export const clearNotificationsApi = () => {
  return http.request<null>("delete", "/notifications");
};
