import { defineStore } from "pinia";
import { ElNotification } from "element-plus";
import { storageLocal } from "@pureadmin/utils";
import { store } from "../utils";
import {
  clearNotificationsApi,
  getNotificationsApi,
  markAllNotificationsReadApi,
  markNotificationReadApi
} from "@/api/notification";
import type { NotificationEvent, NotificationItem } from "@/api/types";
import { getToken, userKey, type DataInfo } from "@/utils/auth";
import {
  buildNotificationContent,
  getNotificationTypeMeta
} from "@/utils/notification";
import {
  connectNotificationSocket,
  disconnectNotificationSocket
} from "@/utils/stomp";
import { emitter } from "@/utils/mitt";

/**
 * 通知中心状态 + WebSocket 接入。
 * - 列表来自 GET /notifications（与 WS 推送落库的数据一致）；
 * - 登录后/刷新恢复登录态时调用 connect()：订阅 `/topic/{role}/{userId}`；
 * - 收到 MESSAGE 后 ElNotification 提示、刷新列表并广播 `notification` 事件供各业务页刷新。
 */
export const useNotificationStore = defineStore({
  id: "pure-notification",
  state: () => ({
    list: [] as NotificationItem[],
    loading: false,
    /** WebSocket 是否已连接（用于通知中心展示实时状态） */
    connected: false
  }),
  getters: {
    unreadCount: state =>
      state.list.filter(item => Number(item.isRead) === 0).length,
    unreadList: state => state.list.filter(item => Number(item.isRead) === 0)
  },
  actions: {
    /** 拉取通知列表（失败静默，不打断页面） */
    async fetchList() {
      this.loading = true;
      try {
        const list = await getNotificationsApi();
        this.list = Array.isArray(list) ? list : [];
      } catch {
        // 通知列表拉取失败不打扰用户；401 已由 HTTP 拦截器统一处理
      } finally {
        this.loading = false;
      }
    },
    /** 单条标记已读 */
    async markRead(id: number) {
      const target = this.list.find(item => item.id === id);
      if (!target || Number(target.isRead) === 1) return;
      await markNotificationReadApi(id);
      target.isRead = 1;
    },
    /** 全部标记已读 */
    async markAllRead() {
      if (!this.unreadCount) return;
      await markAllNotificationsReadApi();
      this.list.forEach(item => {
        item.isRead = 1;
      });
    },
    /** 清空全部通知 */
    async clearAll() {
      await clearNotificationsApi();
      this.list = [];
    },
    /** 重置本地状态（退出登录 / 登录失效） */
    reset() {
      this.list = [];
      this.loading = false;
      this.connected = false;
    },
    /**
     * 建立 WebSocket 连接（幂等）。
     * 依赖本地 cookie 中的 token 与 localStorage 中的用户角色/userId。
     */
    connect() {
      const token = getToken();
      const user = storageLocal().getItem<DataInfo<number>>(userKey);
      const role = user?.userType || user?.roles?.[0];
      if (!token?.accessToken || !user?.userId || !role) return;
      connectNotificationSocket({
        key: `${role}:${user.userId}`,
        destinations: [`/topic/${role}/${user.userId}`],
        onMessage: payload => this.handleEvent(payload),
        onStatusChange: connected => {
          this.connected = connected;
        }
      });
      // 连接的同时拉取一次持久化通知（铃铛未读数 / 通知中心列表）
      void this.fetchList();
    },
    /** 断开 WebSocket（退出登录 / 登录失效） */
    disconnect() {
      disconnectNotificationSocket();
      this.connected = false;
    },
    /** 处理 WebSocket 推送事件 */
    handleEvent(payload: NotificationEvent | string) {
      const event: NotificationEvent =
        typeof payload === "string"
          ? { type: payload }
          : payload || { type: "" };
      const meta = getNotificationTypeMeta(event.type);
      const title = event.title || meta.title;
      const content = event.message || buildNotificationContent(event);
      ElNotification({
        title,
        message: content,
        type: meta.notifyType,
        duration: 5000,
        position: "bottom-right"
      });
      // 消息已落库：刷新列表（铃铛未读数 / 通知中心）
      void this.fetchList();
      // 广播给当前业务页（预约列表/排课列表/看板等）刷新数据
      emitter.emit("notification", {
        type: event.type,
        bookingId: event.bookingId
      });
    }
  }
});

export function useNotificationStoreHook() {
  return useNotificationStore(store);
}
