/** 后端错误码 / 英文消息的基础中文化映射（业务中文消息保持原样透出） */

/** 登录失效相关业务码：401 为统一后的业务码，1004/1005 为旧码兼容 */
export function isAuthErrorCode(code: unknown): boolean {
  return code === 401 || code === 1004 || code === 1005;
}

/** 这些业务码含义固定，统一映射为中文 */
const CODE_MESSAGES: Record<number, string> = {
  401: "登录已失效，请重新登录",
  1001: "用户不存在",
  1002: "用户名已存在",
  1003: "密码错误",
  1004: "登录已失效，请重新登录",
  1005: "登录已失效，请重新登录",
  1006: "无权限执行该操作"
};

/** 无信息量的英文兜底消息 */
const GENERIC_MESSAGE =
  /^(success|error|failed?|fail|system error|internal server error|bad request|forbidden|unauthorized|not found|parameter error|permission denied|request failed.*)$/i;

/** 常见英文业务消息 → 中文 */
const EN_MESSAGE_MAP: Array<[RegExp, string]> = [
  [/user does not exist/i, "用户不存在"],
  [/user already exists/i, "用户名已存在"],
  [/password error/i, "密码错误"],
  [/token (expired|invalid)/i, "登录已失效，请重新登录"],
  [/permission denied|forbidden/i, "无权限执行该操作"],
  [/unauthorized/i, "登录已失效，请重新登录"],
  [/parameter error|bad request/i, "请求参数有误，请检查后重试"],
  [/not found/i, "请求的资源不存在"]
];

/**
 * 把业务码 + 后端 msg 转为用户可读的中文提示。
 * - 后端返回的中文业务原因（如“课时不足，请先充值”）原样保留；
 * - 固定错误码 / 英文兜底消息 / 网络错误做中文映射。
 */
export function resolveErrorMessage(
  code?: number | null,
  rawMsg?: string | null,
  fallback = "操作失败"
): string {
  const msg = (rawMsg || "").trim();
  const isGeneric = !msg || GENERIC_MESSAGE.test(msg);

  if (code !== undefined && code !== null && CODE_MESSAGES[code]) {
    // 403 若后端给出了具体中文原因（如“无权操作”），保留之
    if (code === 403 && msg && !isGeneric) return msg;
    return CODE_MESSAGES[code];
  }

  if (!isGeneric) {
    for (const [pattern, cn] of EN_MESSAGE_MAP) {
      if (pattern.test(msg)) return cn;
    }
    return msg;
  }

  if (code === 404) return "请求的资源不存在";
  if (code === 400) return "请求参数有误，请检查后重试";
  if (typeof code === "number" && code >= 500) {
    return "服务器开小差了，请稍后重试";
  }
  return fallback || "操作失败";
}

/** 把 Axios 异常转为中文提示（兼容 HTTP 401/403 与网络异常/超时） */
export function resolveAxiosError(error: any, fallback = "请求失败"): string {
  if (!error) return fallback;
  if (error.isCancelRequest || error.code === "ERR_CANCELED") return "";
  if (error.code === "ECONNABORTED" || /timeout/i.test(error.message || "")) {
    return "请求超时，请稍后重试";
  }
  if (!error.response) return "网络异常，请检查网络连接";
  const status = error.response.status;
  const data = error.response.data;
  if (isAuthErrorCode(status) || isAuthErrorCode(data?.code)) {
    return "登录已失效，请重新登录";
  }
  return resolveErrorMessage(data?.code ?? status, data?.msg, fallback);
}
