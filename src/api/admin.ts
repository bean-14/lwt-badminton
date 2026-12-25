import { http } from "@/utils/http";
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
