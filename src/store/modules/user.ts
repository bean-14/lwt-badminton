import { defineStore } from "pinia";
import {
  store,
  router,
  resetRouter,
  routerArrays,
  storageLocal
} from "../utils";
import { useMultiTagsStoreHook } from "./multiTags";
import { useNotificationStoreHook } from "./notification";
import { disconnectNotificationSocket } from "@/utils/stomp";
import {
  loginApi,
  logoutApi,
  setOnlineApi,
  setOfflineApi,
  getUserInfoApi
} from "@/api/user";
import { type DataInfo, setToken, removeToken, userKey } from "@/utils/auth";

/** 读取本地缓存的用户信息（头像/权限/昵称等；刷新后由 /auth/info 校准） */
function getStoredUser(): DataInfo<number> | undefined {
  try {
    return storageLocal().getItem<DataInfo<number>>(userKey);
  } catch {
    return undefined;
  }
}

export const useUserStore = defineStore({
  id: "pure-user",
  state: () => ({
    /** 头像地址（服务端存储：OSS 或 /uploads/...；不存 base64） */
    avatar: getStoredUser()?.avatarUrl ?? "",
    userId: getStoredUser()?.userId ?? 0,
    username: "",
    nickname: getStoredUser()?.nickname ?? "",
    userType: getStoredUser()?.userType ?? "",
    roles: getStoredUser()?.roles ?? ([] as Array<string>),
    /** 静态角色权限码（Phase A：登录/刷新时由后端下发；供 hasPerms / v-perms 使用） */
    permissions: getStoredUser()?.permissions ?? ([] as Array<string>),
    isRemembered: false,
    loginDay: 7
  }),
  actions: {
    SET_USERNAME(username: string) {
      this.username = username;
    },
    SET_NICKNAME(nickname: string) {
      this.nickname = nickname;
    },
    SET_USERID(userId: number) {
      this.userId = userId;
    },
    SET_USERTYPE(userType: string) {
      this.userType = userType;
      this.roles = [userType];
    },
    /** 设置头像并同步 localStorage user-info.avatarUrl（上传/删除后由信息页调用） */
    SET_AVATAR(avatarUrl: string) {
      this.avatar = avatarUrl || "";
      const stored = getStoredUser();
      if (stored) {
        stored.avatarUrl = this.avatar;
        storageLocal().setItem(userKey, stored);
      }
    },
    /** 设置静态角色权限码（同时写入 localStorage user-info.permissions） */
    SET_PERMISSIONS(permissions: string[]) {
      this.permissions = Array.isArray(permissions) ? [...permissions] : [];
      const stored = getStoredUser();
      if (stored) {
        stored.permissions = [...this.permissions];
        storageLocal().setItem(userKey, stored);
      }
    },
    /** 登录：保存 token（含 permissions）→ 标记在线（失败不阻塞登录） */
    async loginByUsername(data: { username: string; password: string }) {
      const result = await loginApi(data);
      const permissions = Array.isArray(result.permissions)
        ? result.permissions
        : [];
      setToken({
        token: result.token,
        userId: result.userId,
        userType: result.userType,
        permissions
      });
      this.SET_USERID(result.userId);
      this.SET_USERTYPE(result.userType);
      this.SET_PERMISSIONS(permissions);
      // 上一次会话的头像不沿用到新登录；登录后紧跟的 /auth/info 会带回真实头像
      this.SET_AVATAR("");
      // 登录成功后同步在线状态（登录接口本身也会写入在线标记，这里按契约显式调用）
      try {
        await setOnlineApi();
      } catch {
        // 在线状态写入失败不影响登录
      }
      return result;
    },
    /** 获取用户信息：昵称/角色/权限码/头像 URL 以服务端 /auth/info 为准 */
    async getUserInfo() {
      const info = await getUserInfoApi();
      this.SET_USERNAME(info.username);
      this.SET_NICKNAME(info.nickname || "");
      if (info.userType) this.SET_USERTYPE(info.userType);
      if (Array.isArray(info.permissions)) {
        this.SET_PERMISSIONS(info.permissions);
      }
      this.SET_AVATAR(info.avatarUrl || "");
      // 更新localStorage中的昵称/角色/权限/头像
      const stored = getStoredUser();
      if (stored) {
        stored.nickname = info.nickname || "";
        if (info.userType) {
          stored.userType = info.userType;
          stored.roles = [info.userType];
        }
        if (Array.isArray(info.permissions)) {
          stored.permissions = [...info.permissions];
        }
        stored.avatarUrl = info.avatarUrl || "";
        storageLocal().setItem(userKey, stored);
      }
      return info;
    },
    /** 清理本地会话状态（不调用后端；退出登录与登录失效共用） */
    clearSession() {
      this.avatar = "";
      this.userId = 0;
      this.username = "";
      this.nickname = "";
      this.userType = "";
      this.roles = [];
      this.permissions = [];
      removeToken();
      // 断开 WebSocket 并重置通知状态
      disconnectNotificationSocket();
      try {
        useNotificationStoreHook().reset();
      } catch {
        // store 尚未初始化时忽略
      }
      useMultiTagsStoreHook().handleTags("equal", [...routerArrays]);
      resetRouter();
    },
    /** 退出登录：先调用后端吊销 token（失败也继续），再清理本地会话并断开 WS */
    async logOut() {
      // 先标记离线（/auth/logout 也会清理在线标记，这里双保险）；失败不阻塞退出
      try {
        await setOfflineApi();
      } catch {
        // token 已失效 / 网络异常时继续 logout 与本地清理
      }
      try {
        await logoutApi();
      } catch {
        // token 已失效 / 网络异常时也继续清理本地会话
      }
      this.clearSession();
      if (router.currentRoute.value.path !== "/login") {
        await router.replace("/login");
      }
    }
  }
});

export function useUserStoreHook() {
  return useUserStore(store);
}
