import { http } from "@/utils/http";
import { resolveErrorMessage } from "@/utils/http/error";
import type {
  DashboardData,
  PageQuery,
  PageResult,
  UserInfo,
  Venue
} from "./types";

export type { DashboardData, UserInfo, Venue } from "./types";
export type { PageQuery, PageResult } from "./types";

/** 获取场地列表（分页，PageHelper） */
export const getVenuesApi = (params?: PageQuery) => {
  return http.request<PageResult<Venue>>("get", "/admin/venues", { params });
};

/** 新增场地 */
export const addVenueApi = (data: Venue) => {
  return http.request<null>("post", "/admin/venue", { data });
};

/** 更新场地 */
export const updateVenueApi = (data: Venue) => {
  return http.request<null>("put", "/admin/venue", { data });
};

/** 删除场地 */
export const deleteVenueApi = (id: number) => {
  return http.request<null>("delete", `/admin/venue/${id}`);
};

/** 查看教练列表（分页，PageHelper） */
export const getCoachesApi = (params?: PageQuery) => {
  return http.request<PageResult<UserInfo>>("get", "/admin/coaches", {
    params
  });
};

/** 查看学生列表（分页，PageHelper） */
export const getStudentsApi = (params?: PageQuery) => {
  return http.request<PageResult<UserInfo>>("get", "/admin/students", {
    params
  });
};

/** 新增用户（后端负责密码哈希、重名校验；成功后新账号可登录） */
export const addUserApi = (data: {
  username: string;
  password: string;
  nickname?: string;
  phone?: string;
  userType: string;
}) => {
  return http.request<null>("post", "/admin/user", { data });
};

/** 启用/禁用用户（禁用后旧 token 立即失效） */
export const updateUserStatusApi = (id: number, enable: boolean) => {
  return http.request<null>("put", `/admin/user/${id}/status`, {
    params: { enable }
  });
};

/** 修改用户角色（修改后旧 token 立即失效） */
export const updateUserRoleApi = (id: number, userType: string) => {
  return http.request<null>("put", `/admin/user/${id}/role`, {
    params: { userType }
  });
};

/** 重置用户密码（重置后旧密码/旧 token 立即失效） */
export const resetUserPasswordApi = (id: number, password: string) => {
  return http.request<null>("put", `/admin/user/${id}/password`, {
    data: { password }
  });
};

/** 课时充值 */
export const rechargeApi = (data: { userId: number; hours: number }) => {
  return http.request<null>("post", "/admin/recharge", { data });
};

/** 获取仪表盘数据（仅统计 completed，并返回场地/教练/学生原始总数） */
export const getDashboardApi = (params?: {
  startDate?: string;
  endDate?: string;
}) => {
  return http.request<DashboardData>("get", "/admin/dashboard", { params });
};

/** 场地统计项 */
export type VenueStatsItem = {
  venueName: string;
  location?: string;
  usageCount: number;
};

/** 教练统计项 */
export type CoachStatsItem = {
  coachId: number;
  coachName: string;
  classCount: number;
};

/** 学生统计项 */
export type StudentStatsItem = {
  studentId: number;
  studentName: string;
  classCount: number;
};

type StatsRangeParams = {
  startDate?: string;
  endDate?: string;
};

/** 导出类型：all=完整报表（兼容），detail=每节课明细，summary=趋势汇总 */
export type ClassReportExportType = "all" | "detail" | "summary";

/** 场地使用统计（仅 completed） */
export const getVenueStatsApi = (params?: StatsRangeParams) => {
  return http.request<VenueStatsItem[]>("get", "/admin/stats/venue", {
    params
  });
};

/** 教练上课统计（仅 completed） */
export const getCoachStatsApi = (params?: StatsRangeParams) => {
  return http.request<CoachStatsItem[]>("get", "/admin/stats/coach", {
    params
  });
};

/** 学生上课统计（仅 completed） */
export const getStudentStatsApi = (params?: StatsRangeParams) => {
  return http.request<StudentStatsItem[]>("get", "/admin/stats/student", {
    params
  });
};

/**
 * 导出上课统计 Excel 报表（xlsx）。查询条件与看板一致（startDate/endDate 可选）；需要 admin:report:export。
 * - type='detail'：每节课明细（日期、场地、上课时间、学生、教练）；
 * - type='summary'：趋势汇总（趋势总览、按月/按日汇总 + 场地/教练/学生统计）；
 * - type='all'（默认）：完整报表（兼容旧调用）。
 *
 * 后端业务异常仍遵循 `{ code, msg }` + HTTP 200 的统一约定；responseType 为 blob 时
 * 错误体会被包成 application/json 的 Blob，这里统一解析成中文错误抛出，避免把 JSON 当 xlsx 下载。
 */
export const exportClassReportApi = async (
  params?: StatsRangeParams,
  type: ClassReportExportType = "all"
): Promise<Blob> => {
  const data = await http.request<Blob>("get", "/admin/report/export", {
    params: { ...(params || {}), type },
    responseType: "blob",
    timeout: 60000
  });
  if (data instanceof Blob) {
    const type = (data.type || "").toLowerCase();
    if (type.includes("json") || type.includes("text/plain")) {
      const text = await data.text();
      let body: any = null;
      try {
        body = JSON.parse(text);
      } catch {
        body = null;
      }
      if (body && typeof body.code === "number") {
        throw new Error(resolveErrorMessage(body.code, body.msg, "导出失败"));
      }
      throw new Error(text?.trim().slice(0, 200) || "导出失败，请稍后重试");
    }
    if (data.size === 0) {
      throw new Error("导出内容为空，请稍后重试");
    }
    return data;
  }
  throw new Error("导出失败：返回内容不是 Excel 文件");
};

/** 趋势汇总粒度（Web 看板选项：按周/按月/按季；接口另支持 day 供导出/调试） */
export type TrendGranularity = "week" | "month" | "quarter";

/** 趋势汇总的一个周期桶 */
export type TrendBucket = {
  period: string;
  startDate: string;
  endDate: string;
  classCount: number;
  studentCount: number;
  coachCount: number;
  venueCount: number;
  totalMinutes: number;
  cumulativeCount: number;
  change: string;
};

/** 上课趋势汇总（与趋势汇总 Excel 共用后端计算） */
export type TrendSummary = {
  granularity: TrendGranularity | "day";
  granularityLabel: string;
  note?: string;
  buckets: TrendBucket[];
  totalClasses: number;
  totalStudents: number;
  totalCoaches: number;
  totalVenues: number;
  totalMinutes: number;
  activeBuckets: number;
  peakBucket: TrendBucket | null;
};

/** 上课趋势汇总（按周/按月/按季；Web 看板“上课趋势汇总”卡片使用） */
export const getTrendSummaryApi = (params?: {
  granularity?: TrendGranularity | "day";
  startDate?: string;
  endDate?: string;
}) => {
  return http.request<TrendSummary>("get", "/admin/stats/trend", { params });
};

/** 上课历史（按班课）搜索范围：全部 / 仅学生 / 仅教练 */
export type ClassHistorySearchType = "all" | "student" | "coach";

/** 上课历史的一名学生（matched=当前关键词命中该学生姓名/用户名） */
export type ClassHistoryStudent = {
  studentId: number;
  studentName: string;
  username?: string;
  matched?: boolean;
};

/** 管理端上课历史：一个班课（同一日期/起止时间/场地/教练的已上课预约合并） */
export type ClassHistoryItem = {
  classKey: string;
  scheduleDate: string;
  weekday: string;
  startTime: string;
  endTime: string;
  timeRange: string;
  venueId: number;
  venueName: string;
  venueLocation?: string;
  coachId: number;
  coachName: string;
  coachUsername?: string;
  studentCount: number;
  durationMinutes: number;
  matchedStudentCount: number;
  coachMatched: boolean;
  students: ClassHistoryStudent[];
};

/** 管理端上课历史（按班课排列；可按学生/教练搜索；分页以班课为单位的 PageHelper） */
export const getClassHistoryApi = (params?: {
  keyword?: string;
  searchType?: ClassHistorySearchType;
  startDate?: string;
  endDate?: string;
  pageNum?: number;
  pageSize?: number;
}) => {
  return http.request<PageResult<ClassHistoryItem>>(
    "get",
    "/admin/class-history",
    { params }
  );
};
