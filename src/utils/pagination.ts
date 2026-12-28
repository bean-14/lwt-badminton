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

/** 后端允许的最大 pageSize（管理员列表等接口对 pageSize > 100 返回 400） */
export const MAX_PAGE_SIZE = 100;

/**
 * 拉取分页接口的全部数据（按 pageSize=100 循环翻页）。
 * 用于“需要全量数据”的场景（如充值页学生列表、欢迎页待确认统计），
 * 避免直接传 pageSize=1000 触发后端“pageSize 不能超过 100”的校验错误。
 */
export async function fetchAllPages<T>(
  fetchPage: (params: {
    pageNum: number;
    pageSize: number;
  }) => Promise<PageResult<T> | T[] | null | undefined>,
  pageSize = MAX_PAGE_SIZE
): Promise<T[]> {
  const size = Math.min(Math.max(1, pageSize), MAX_PAGE_SIZE);
  const all: T[] = [];
  let pageNum = 1;
  let pages = 1;
  // 最多翻 1000 页，防止后端异常 total/pages 造成死循环
  while (pageNum <= pages && pageNum <= 1000) {
    const raw = await fetchPage({ pageNum, pageSize: size });
    const page = normalizePageResult(raw, pageNum, size);
    all.push(...page.list);
    pages = page.pages;
    if (page.list.length === 0) break;
    pageNum++;
  }
  return all;
}
