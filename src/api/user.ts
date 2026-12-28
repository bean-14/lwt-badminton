import { http } from "@/utils/http";
import type { UserInfo } from "./types";

export type { UserInfo } from "./types";

/** 登录响应（Phase A：新增静态角色权限码 permissions） */
export type LoginResult = {
  token: string;
  userId: number;
  userType: string;
  permissions?: string[];
  avatarUrl?: string | null;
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

/** 获取当前用户信息（含 avatarUrl 与 permissions） */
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

/**
 * 上传头像（multipart/form-data，字段名 `file`；JPG/PNG/WebP，≤2MB）。
 * 返回服务端头像公开 URL（OSS 或 /uploads/...）；`http` 请求拦截器会移除
 * 默认 JSON Content-Type，交由浏览器/axios 自动生成 multipart boundary。
 */
export const uploadAvatarApi = (file: File) => {
  const formData = new FormData();
  formData.append("file", file);
  return http.request<string>("post", "/user/avatar", { data: formData });
};

/** 删除当前用户头像（恢复默认头像）；服务端会清空 avatarUrl 并删除存储对象 */
export const deleteAvatarApi = () => {
  return http.request<null>("delete", "/user/avatar");
};
