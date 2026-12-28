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
 */
export function setToken(data: {
  token: string;
  userId: number;
  userType: string;
  nickname?: string;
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
    roles: [data.userType]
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

/** 头像存储key前缀 */
const AVATAR_KEY = "user-avatar-";

/** 头像大小上限：300KB（base64 后约 400KB；避免撑爆 localStorage 约 5MB 的配额） */
export const AVATAR_MAX_BYTES = 300 * 1024;

/** 头像仅保存在当前浏览器 localStorage，不跨设备同步 */
export const AVATAR_LOCAL_ONLY_HINT =
  "头像仅保存在本机浏览器，不会同步到其他设备";

export type AvatarSaveResult = { ok: boolean; message?: string };

/** 保存头像（base64 存 localStorage，仅本机有效）；配额不足等异常转为失败结果，不抛出 */
export function setAvatar(userId: number, base64: string): AvatarSaveResult {
  try {
    storageLocal().setItem(AVATAR_KEY + userId, base64);
    return { ok: true };
  } catch {
    return {
      ok: false,
      message:
        "头像保存失败：浏览器本地存储空间不足，请更换更小的图片（不超过 300KB）后重试"
    };
  }
}

/** 获取头像（本地存储损坏/不可用时返回 null，不影响页面） */
export function getAvatar(userId: number): string | null {
  try {
    return storageLocal().getItem(AVATAR_KEY + userId) ?? null;
  } catch {
    return null;
  }
}

/** 删除头像 */
export function removeAvatar(userId: number) {
  try {
    storageLocal().removeItem(AVATAR_KEY + userId);
  } catch {
    // 本地存储不可用时忽略
  }
}

/**
 * 是否有按钮级别的权限（兼容模板）。
 * 已知限制（TODO）：当前系统未实现按钮级权限码，恒返回 true；业务页面也未使用 v-perms / <Perms>。
 * 真正的访问控制由路由守卫（页面级 meta.roles）与后端 @RequireRole/会话校验保证。
 */
export const hasPerms = (_value: string | Array<string>): boolean => {
  return true;
};
