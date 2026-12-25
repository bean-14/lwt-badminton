import { http } from "@/utils/http";
import type { UserInfo } from "./types";

export type { UserInfo } from "./types";

/** 登录响应 */
export type LoginResult = {
  token: string;
  userId: number;
  userType: string;
};

/** 登录 */
export const loginApi = (data: { username: string; password: string }) => {
  return http.request<LoginResult>("post", "/auth/login", { data });
};

/** 注册（userType 仅允许 student / coach，admin 会被后端 400 拒绝） */
export const registerApi = (data: {
  username: string;
  password: string;
  nickname?: string;
  phone?: string;
  userType: string;
}) => {
  return http.request<null>("post", "/auth/register", { data });
};

/** 退出登录（服务端吊销 token 并清除在线标记） */
export const logoutApi = () => {
  return http.request<null>("post", "/auth/logout");
};

/** 获取当前用户信息 */
export const getUserInfoApi = () => {
  return http.request<UserInfo>("get", "/auth/info");
};

/** 标记当前用户在线 */
export const setOnlineApi = () => {
  return http.request<null>("post", "/user/online");
};

/** 标记当前用户离线 */
export const setOfflineApi = () => {
  return http.request<null>("post", "/user/offline");
};

/** 修改个人资料（昵称 / 手机号） */
export const updateProfileApi = (data: {
  nickname?: string;
  phone?: string;
}) => {
  return http.request<null>("post", "/auth/profile", { params: data });
};
