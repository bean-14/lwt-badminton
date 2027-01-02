/** 公共 API 类型定义（与后端 VO / PageHelper 契约保持一致） */

/** 分页查询公共参数（后端默认 pageNum=1、pageSize=10） */
export type PageQuery = {
  pageNum?: number;
  pageSize?: number;
};

/** 后端 PageHelper<T> 分页返回结构 */
export type PageResult<T> = {
  pageNum: number;
  pageSize: number;
  total: number;
  pages: number;
  list: T[];
};

/** 默认分页大小（与后端保持一致） */
export const DEFAULT_PAGE_SIZE = 10;

/** 场地信息 */
export type Venue = {
  id?: number;
  name: string;
  location?: string;
  status?: number;
  createTime?: string;
};

/** 用户信息（后端列表已不再返回 password 字段） */
export type UserInfo = {
  id: number;
  username: string;
  nickname: string;
  phone: string;
  userType: string;
  remainingHours?: number;
  status: number;
  /** 头像公开 URL（OSS 或 /uploads/...；服务端存储，跨设备同步） */
  avatarUrl?: string | null;
  /** 静态角色权限码（/auth/info 返回；登录响应也会下发） */
  permissions?: string[];
};

/** 排课 VO（学生端/教练端共用） */
export type ScheduleVO = {
  id: number;
  coachId: number;
  coachName: string;
  venueId: number;
  venueName: string;
  scheduleDate: string;
  startTime: string;
  endTime: string;
  bookedCount: number;
  status: number;
};

/** 教练端：课程报名学生（单个学生；GET /coach/schedules/{id}/students） */
export type CoachEnrollmentStudent = {
  bookingId: number;
  studentId: number;
  username?: string | null;
  nickname: string;
  phone?: string | null;
  avatarUrl?: string | null;
  groupId?: number | null;
  groupName?: string | null;
  remainingHours?: number | null;
  /** pending 待确认 / confirmed 已确认 / leave_pending 请假待审批 / completed 已完成 */
  status: string;
  /** 报名时间（按此升序展示；前 5 位用于 hover 预览） */
  createTime?: string | null;
  confirmTime?: string | null;
  leaveReason?: string | null;
  leaveTime?: string | null;
};

/** 教练端：某节排课的报名学生聚合（课程摘要 + 完整名单 + 各状态人数） */
export type CoachScheduleStudents = {
  schedule: ScheduleVO;
  total: number;
  activeCount: number;
  pendingCount: number;
  confirmedCount: number;
  leavePendingCount: number;
  completedCount: number;
  students: CoachEnrollmentStudent[];
};

/** 教练端“重复添加时段”范围：一天 / 一周（连续 7 天）/ 一个月（连续 30 天） */
export type ScheduleBatchRange = "day" | "week" | "month";

/** 重复添加中被跳过的日期及原因（已有排课冲突 / 场地被占用 / 时段已过等） */
export type ScheduleBatchSkipped = {
  date: string;
  reason: string;
};

/** 教练端“重复添加时段”结果（逐日校验，可部分成功） */
export type ScheduleBatchResult = {
  range: ScheduleBatchRange;
  days: number;
  startDate: string;
  endDate: string;
  startTime: string;
  endTime: string;
  venueId: number;
  venueName?: string | null;
  requested: number;
  created: number;
  skipped: number;
  createdDates: string[];
  skippedDetails: ScheduleBatchSkipped[];
};

/** 预约记录 VO（学生端/教练端共用） */
export type BookingVO = {
  id: number;
  studentId: number;
  studentName: string;
  coachId: number;
  coachName: string;
  venueId: number;
  venueName: string;
  scheduleDate: string;
  startTime?: string;
  endTime?: string;
  status: string;
  createTime: string;
  confirmTime?: string;
  leaveReason?: string;
  leaveTime?: string;
  /** 课后评语（仅已完成且已有评语时非空；列表 VO 附带，2027-01-02） */
  commentId?: number | null;
  commentRating?: number | null;
  commentContent?: string | null;
  commentTags?: string[] | null;
  commentTime?: string | null;
};

/** 教练课后评语（一条已完成预约 · 一位学生 · 一条评语） */
export type CourseComment = {
  id: number;
  bookingId: number;
  coachId: number;
  coachName?: string | null;
  studentId: number;
  studentName?: string | null;
  venueName?: string | null;
  scheduleDate?: string | null;
  startTime?: string | null;
  endTime?: string | null;
  rating?: number | null;
  content: string;
  tags: string[];
  createTime?: string | null;
  updateTime?: string | null;
};

/** 教练端“课堂评语”任务行：一条已完成预约 + 已有评语（待写为 null） */
export type CoachCommentTask = {
  bookingId: number;
  studentId: number;
  studentName: string;
  studentUsername?: string | null;
  scheduleDate: string;
  startTime?: string | null;
  endTime?: string | null;
  venueId?: number | null;
  venueName?: string | null;
  comment: CourseComment | null;
};

/** 教练端“课堂评语”统计 */
export type CoachCommentSummary = {
  total: number;
  commented: number;
  pending: number;
  ratedCount: number;
  averageRating: number | null;
};

/** 教练信息（/student/coaches 不分页） */
export type CoachInfo = {
  id: number;
  username: string;
  nickname: string;
  phone: string;
  userType?: string;
};

/** 学生个人信息（含剩余课时） */
export type StudentInfo = {
  id?: number;
  username: string;
  nickname: string;
  phone: string;
  remainingHours?: number;
  avatarUrl?: string | null;
  permissions?: string[];
};

/** 仪表盘统计（totalBookings/venueStats/coachStats 仅统计 completed） */
export type DashboardData = {
  totalBookings: number;
  venueStats: Record<string, number>;
  coachStats: Record<string, number>;
  /** 场地原始总数 */
  totalVenues?: number;
  /** 教练原始总数 */
  totalCoaches?: number;
  /** 学生原始总数 */
  totalStudents?: number;
};

/** 通知（GET /notifications/page 返回的持久化通知） */
export type NotificationItem = {
  id: number;
  userId?: number;
  type: string;
  title?: string;
  content?: string;
  bookingId?: number;
  isRead: number;
  createTime: string;
};

/** WebSocket 推送的事件消息（如 BOOKING_NEW / LEAVE_NEW 等） */
export type NotificationEvent = {
  type: string;
  bookingId?: number;
  studentName?: string;
  coachName?: string;
  title?: string;
  message?: string;
  timestamp?: number;
};
