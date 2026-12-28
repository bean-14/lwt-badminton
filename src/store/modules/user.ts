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

export const useUserStore = defineStore({
  id: "pure-user",
  state: () => ({
    avatar: "",
    userId: storageLocal().getItem<DataInfo<number>>(userKey)?.userId ?? 0,
    username: "",
    nickname: storageLocal().getItem<DataInfo<number>>(userKey)?.nickname ?? "",
    userType: storageLocal().getItem<DataInfo<number>>(userKey)?.userType ?? "",
    roles:
      storageLocal().getItem<DataInfo<number>>(userKey)?.roles ??
      ([] as Array<string>),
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
    /** 登录：保存 token → 标记在线（失败不阻塞登录） */
    async loginByUsername(data: { username: string; password: string }) {
      const result = await loginApi(data);
      setToken({
        token: result.token,
        userId: result.userId,
        userType: result.userType
      });
      this.SET_USERID(result.userId);
      this.SET_USERTYPE(result.userType);
      // 登录成功后同步在线状态（登录接口本身也会写入在线标记，这里按契约显式调用）
      try {
        await setOnlineApi();
      } catch {
        // 在线状态写入失败不影响登录
      }
      return result;
    },
    /** 获取用户信息 */
    async getUserInfo() {
      const info = await getUserInfoApi();
      this.SET_USERNAME(info.username);
      this.SET_NICKNAME(info.nickname || "");
      if (info.userType) this.SET_USERTYPE(info.userType);
      // 更新localStorage中的昵称/角色
      const stored = storageLocal().getItem<DataInfo<number>>(userKey);
      if (stored) {
        stored.nickname = info.nickname || "";
        if (info.userType) {
          stored.userType = info.userType;
          stored.roles = [info.userType];
        }
        storageLocal().setItem(userKey, stored);
      }
      return info;
    },
    /** 清理本地会话状态（不调用后端；退出登录与登录失效共用） */
    clearSession() {
      this.userId = 0;
      this.username = "";
      this.nickname = "";
      this.userType = "";
      this.roles = [];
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
