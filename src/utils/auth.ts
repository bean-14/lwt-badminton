import Cookies from "js-cookie";
import { storageLocal } from "@pureadmin/utils";

export interface DataInfo<T> {
  /** JWT token */
  accessToken?: string;
  /** token过期时间戳 */
  expires: T;
  /** 用户ID */
  userId?: number;
  /** 用户类型 */
  userType?: string;
  /** 昵称 */
  nickname?: string;
  /** 角色列表（兼容模板） */
  roles?: Array<string>;
  /** 静态角色权限码（Phase A：由 /auth/login 与 /auth/info 下发） */
  permissions?: Array<string>;
  /** 头像地址（服务端存储；OSS 或 /uploads/...，不存 base64） */
  avatarUrl?: string;
}

export const userKey = "user-info";
export const TokenKey = "authorized-token";
export const multipleTabsKey = "multiple-tabs";

/** 获取token（仅从cookie读取，不暴露到localStorage）；cookie 内容损坏时清理并视为未登录 */
export function getToken(): DataInfo<number> | undefined {
  const cookie = Cookies.get(TokenKey);
  if (!cookie) return undefined;
  try {
    return JSON.parse(cookie);
  } catch {
    removeToken();
    return undefined;
  }
}

/**
 * 设置token及用户信息
 * token仅存cookie（SameSite=Strict防CSRF），localStorage只存非敏感信息
 * （含 permissions / avatarUrl：仅用于前端显隐与展示，接口权限以后端校验为准）
 */
export function setToken(data: {
  token: string;
  userId: number;
  userType: string;
  nickname?: string;
  permissions?: Array<string>;
  avatarUrl?: string;
}) {
  // 登录令牌有效期 24 小时，与后端 JWT / Redis 会话有效期保持一致
  const TOKEN_TTL_MS = 24 * 60 * 60 * 1000;
  const expires = Date.now() + TOKEN_TTL_MS;
  const cookieString = JSON.stringify({
    accessToken: data.token,
    expires
  });
  // 仅cookie存储token，过期时间与后端JWT一致（24小时）
  Cookies.set(TokenKey, cookieString, {
    expires: new Date(expires),
    sameSite: "strict"
  });
  Cookies.set(multipleTabsKey, "true", {
    expires: new Date(expires),
    sameSite: "strict"
  });

  // localStorage只存非敏感信息（不含token）
  storageLocal().setItem(userKey, {
    expires,
    userId: data.userId,
    userType: data.userType,
    nickname: data.nickname || "",
    roles: [data.userType],
    permissions: Array.isArray(data.permissions) ? data.permissions : [],
    avatarUrl: data.avatarUrl || ""
  });
}

/** 删除token及用户信息 */
export function removeToken() {
  Cookies.remove(TokenKey);
  Cookies.remove(multipleTabsKey);
  storageLocal().removeItem(userKey);
}

/** 格式化token（jwt格式） */
export const formatToken = (token: string): string => {
  return "Bearer " + token;
};

/**
 * 静态角色权限判断（Phase A）。
 *
 * 权限码由后端 `/auth/login` 与 `/auth/info` 下发，并写入 localStorage 的
 * `user-info.permissions`；`/auth/info` 在登录与刷新时同步。
 * - string：用户权限码包含该值即通过；
 * - string[]：用户权限码需全部包含（every）才通过；
 * - 未同步到 permissions（未登录 / 旧后端 / 数据损坏）时返回 false，不再恒为 true。
 *
 * 说明：前端按钮显隐仅用于体验，接口级权限仍由后端 `@RequirePermission` 强制校验；
 * `v-perms` 指令与 `<Perms>` 组件复用本函数，现在会真正生效。
 */
export const hasPerms = (value: string | Array<string>): boolean => {
  if (!value || (Array.isArray(value) && value.length === 0)) return false;
  let permissions: string[] | undefined;
  try {
    permissions =
      storageLocal().getItem<DataInfo<number>>(userKey)?.permissions;
  } catch {
    return false;
  }
  if (!Array.isArray(permissions) || permissions.length === 0) return false;
  if (typeof value === "string") return permissions.includes(value);
  return value.every(code => permissions.includes(code));
};
