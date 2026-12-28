import { defineStore } from "pinia";
import { ElNotification } from "element-plus";
import { storageLocal } from "@pureadmin/utils";
import { store, router } from "../utils";
import {
  clearNotificationsApi,
  getNotificationPageApi,
  getUnreadCountApi,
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
import { getFallbackPageNum, normalizePageResult } from "@/utils/pagination";

/**
 * 通知中心状态 + WebSocket 接入（Phase A：服务端分页 + 独立未读数）。
 * - 列表来自 GET /notifications/page（PageHelper），不再一次拉全量；
 * - 未读数来自 GET /notifications/unread-count（铃铛角标 / 通知中心“未读 N 条”），
 *   不再由当前页 list 推导（当前页只有一页数据，推导会失真）；
 * - 收到 WS MESSAGE 后：ElNotification 提示 → 刷新未读数 + 列表（通知中心刷新当前页，
 *   其他页面刷新第一页供铃铛展示）→ 广播 `notification` 事件供业务页刷新；
 * - 未读角标使用接口 unreadCount；`unreadList` 仅作为当前页未读项的兼容 getter。
 */
export const useNotificationStore = defineStore({
  id: "pure-notification",
  state: () => ({
    list: [] as NotificationItem[],
    total: 0,
    pageNum: 1,
    pageSize: 10,
    pages: 0,
    /** 未读通知数（接口值，非当前页推导） */
    unreadCount: 0,
    loading: false,
    /** WebSocket 是否已连接（用于通知中心展示实时状态） */
    connected: false
  }),
  getters: {
    /** 兼容旧代码/铃铛：当前页中的未读项（角标请用 state.unreadCount） */
    unreadList: state => state.list.filter(item => Number(item.isRead) === 0)
  },
  actions: {
    /** 拉取通知分页列表；page 默认 1（pageSize 1..100） */
    async fetchList(page = 1) {
      const targetPage = Math.max(1, Number(page) || 1);
      this.loading = true;
      try {
        const res = normalizePageResult(
          await getNotificationPageApi({
            pageNum: targetPage,
            pageSize: this.pageSize
          }),
          targetPage,
          this.pageSize
        );
        this.total = res.total;
        this.pages = res.pages;
        this.pageSize = res.pageSize || this.pageSize;
        if (res.total <= 0) {
          // 无数据：回到第一页，避免停留在空页
          this.pageNum = 1;
          this.list = [];
          return;
        }
        // 当前页为空（如清空/数据变化）时自动回退到有效页
        const fallback = getFallbackPageNum(
          targetPage,
          res.list.length,
          res.total,
          this.pageSize
        );
        if (fallback !== null && fallback !== targetPage) {
          this.pageNum = fallback;
          await this.fetchList(fallback);
          return;
        }
        this.pageNum = targetPage;
        this.list = res.list;
      } catch {
        // 通知列表拉取失败不打扰用户；401 已由 HTTP 拦截器统一处理
      } finally {
        this.loading = false;
      }
    },
    /** 拉取未读通知数量（接口 data 为数字） */
    async fetchUnreadCount() {
      try {
        const count = Number(await getUnreadCountApi());
        this.unreadCount =
          Number.isFinite(count) && count > 0 ? Math.floor(count) : 0;
      } catch {
        // 静默失败：保留上一次未读数
      }
    },
    /** 同时刷新指定页列表与未读数 */
    async refreshAll(page = 1) {
      await Promise.all([this.fetchList(page), this.fetchUnreadCount()]);
    },
    /** 单条标记已读：本地先减未读（即时反馈），再以接口未读数校准 */
    async markRead(id: number) {
      const target = this.list.find(item => item.id === id);
      if (!target || Number(target.isRead) === 1) return;
      await markNotificationReadApi(id);
      target.isRead = 1;
      this.unreadCount = Math.max(0, this.unreadCount - 1);
      void this.fetchUnreadCount();
    },
    /** 全部标记已读：当前页全部置已读，未读数归零 */
    async markAllRead() {
      if (
        this.unreadCount <= 0 &&
        this.list.every(item => Number(item.isRead) === 1)
      ) {
        return;
      }
      await markAllNotificationsReadApi();
      this.list.forEach(item => {
        item.isRead = 1;
      });
      this.unreadCount = 0;
    },
    /** 清空全部通知：列表/分页/未读全部重置 */
    async clearAll() {
      await clearNotificationsApi();
      this.list = [];
      this.total = 0;
      this.pages = 0;
      this.pageNum = 1;
      this.unreadCount = 0;
    },
    /** 重置本地状态（退出登录 / 登录失效） */
    reset() {
      this.list = [];
      this.total = 0;
      this.pageNum = 1;
      this.pageSize = 10;
      this.pages = 0;
      this.unreadCount = 0;
      this.loading = false;
      this.connected = false;
    },
    /**
     * 建立 WebSocket 连接（幂等）。
     * 依赖本地 cookie 中的 token 与 localStorage 中的用户角色/userId。
     * 同时拉取通知第一页 + 未读数（不再一次拉全量）。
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
      // 连接的同时拉取第一页通知 + 未读数（铃铛未读角标 / 通知中心列表）
      void this.refreshAll(1);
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
      // 消息已落库：刷新未读数 + 列表（通知中心刷新当前页；其他页面刷新第一页供铃铛展示）
      const onNotificationPage =
        router.currentRoute.value.path === "/notifications";
      void this.refreshAll(onNotificationPage ? this.pageNum : 1);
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
