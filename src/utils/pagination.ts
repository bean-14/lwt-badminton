import type { PageResult } from "@/api/types";
import { DEFAULT_PAGE_SIZE } from "@/api/types";

/** 统一规整后端分页返回，避免 null/undefined 导致表格报错 */
export function normalizePageResult<T>(
  raw: PageResult<T> | T[] | null | undefined,
  pageNum: number,
  pageSize = DEFAULT_PAGE_SIZE
): PageResult<T> {
  if (Array.isArray(raw)) {
    // 兼容旧契约（数组返回）：退化为单页
    return {
      pageNum: 1,
      pageSize: Math.max(raw.length, pageSize),
      total: raw.length,
      pages: 1,
      list: raw
    };
  }
  const list = Array.isArray(raw?.list) ? raw.list : [];
  const total = Number(raw?.total ?? list.length);
  const size = Number(raw?.pageSize ?? pageSize) || pageSize;
  return {
    pageNum: Number(raw?.pageNum ?? pageNum) || pageNum,
    pageSize: size,
    total,
    pages: Number(raw?.pages ?? Math.ceil(total / size)) || 0,
    list
  };
}

/**
 * 删除/状态变化后若当前页已空，返回应回退到的页码。
 * 返回 null 表示无需回退。需在最新一次查询返回 total 后调用。
 */
export function getFallbackPageNum(
  currentPage: number,
  listLength: number,
  total: number,
  pageSize: number
): number | null {
  if (listLength > 0 || currentPage <= 1 || total <= 0) return null;
  const lastPage = Math.max(1, Math.ceil(total / Math.max(pageSize, 1)));
  return Math.min(currentPage - 1, lastPage);
}
