import { http } from "@/utils/http";
import type { NotificationItem, PageQuery, PageResult } from "./types";

export type { NotificationItem } from "./types";

/**
 * 通知分页列表（Phase A，`pageNum` 从 1 开始、`pageSize` 1..100）。
 * 返回 PageHelper：`data = { pageNum, pageSize, total, pages, list }`。
 * Web 端不再一次性拉取全量通知。
 */
export const getNotificationPageApi = (params?: PageQuery) => {
  return http.request<PageResult<NotificationItem>>(
    "get",
    "/notifications/page",
    { params }
  );
};

/** 未读通知数量（铃铛角标 / 通知中心未读标签；data 为数字） */
export const getUnreadCountApi = () => {
  return http.request<number>("get", "/notifications/unread-count");
};

/** 单条标记已读（后端校验通知归属） */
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
