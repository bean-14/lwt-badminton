/** 日期时间格式化工具（统一使用本地时区，避免 toISOString 的 UTC 偏移问题） */

const pad = (value: number) => String(value).padStart(2, "0");

/**
 * 获取本地时区的 YYYY-MM-DD 字符串。
 * 不能用 `new Date().toISOString().slice(0, 10)`：UTC+8 的 00:00-07:59 会得到“昨天”。
 */
export function formatLocalDate(date: Date = new Date()): string {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** 把后端时间字符串（ISO / 带 T / 带毫秒）格式化为 `YYYY-MM-DD HH:mm:ss` */
export function formatDateTime(
  value?: string | null,
  fallback = "--"
): string {
  if (!value) return fallback;
  const text = String(value)
    .replace("T", " ")
    .replace(/\.\d+$/, "")
    .replace(/(Z|[+-]\d{2}:?\d{2})$/, "");
  return text || fallback;
}

/** 把 `HH:mm:ss` / `HH:mm` 格式化为 `HH:mm` */
export function formatTime(value?: string | null, fallback = "--"): string {
  if (!value) return fallback;
  const matched = String(value).match(/^(\d{1,2}):(\d{2})/);
  if (!matched) return String(value);
  return `${pad(Number(matched[1]))}:${matched[2]}`;
}

/** 时间段展示：`09:00-10:00`；缺失时降级展示可用的那一端 */
export function formatTimeRange(
  start?: string | null,
  end?: string | null,
  fallback = "--"
): string {
  if (!start && !end) return fallback;
  if (!start) return formatTime(end);
  if (!end) return formatTime(start);
  return `${formatTime(start)}-${formatTime(end)}`;
}

/** 判断某个 yyyy-MM-dd 日期是否早于今天（本地时区） */
export function isDateBeforeToday(date?: string | null): boolean {
  if (!date) return false;
  return date < formatLocalDate();
}

/** 判断某个 yyyy-MM-dd 日期是否晚于今天（本地时区） */
export function isDateAfterToday(date?: string | null): boolean {
  if (!date) return false;
  return date > formatLocalDate();
}
