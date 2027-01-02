# 羽毛球授课平台 - 开发进度

> 最后更新：2026-06-29

> **2026-12-24 更新**：已完成一轮三端（后端 / Web / 小程序）一致性修复，审查见 `review/`，修复与验证记录见文末第 8 节。下文 1–7 节是历史进度记录，其中与现状冲突处（如“前端分页未适配”“deleteSchedule 无归属校验”“小程序 WS 未做”）以第 8 节为准。
>
> **2026-12-28 更新**：已完成 P1 收尾、管理员用户管理接口、提前请假通知（教练+管理员）与 P2 加固，详见文末第 9 节；1–7 节仅作历史记录。

---

## 1. 核心通知功能 (WebSocket + RabbitMQ) — ✅ 已完成

### 1.1 后端基础设施搭建
- [x] **引入依赖**：`pom.xml` 中已添加 `spring-boot-starter-websocket` 和 `spring-boot-starter-amqp`。
- [x] **配置类编写**：
    - [x] `WebSocketConfig`：配置 STOMP 端点 (`/ws`、`/ws-native`) 和消息代理 (`/topic`)。
    - [x] `RabbitMQConfig`：配置 Topic 交换机、主队列、死信队列及 JSON 消息转换器。
- [x] **在线状态管理**：
    - [x] `WebSocketEventListener`，监听 SessionDisconnect 事件。
    - [x] Redis 中维护 `user_online:{userId}` 状态标记（TTL 24h）。
- [x] **JWT 握手认证**：`JwtChannelInterceptor` 在 STOMP CONNECT 帧中校验 JWT，绑定 Principal。

### 1.2 异步通知中心 (MQ 消费者)
- [x] **统一消息处理**：
    - [x] `BookingNotificationListener` 处理多种通知类型（`NEW_BOOKING`、`BOOKING_CONFIRMED` 等）。
- [x] **微信服务通知对接 (离线兜底)**：
    - [x] `WeChatNotificationServiceImpl` 封装微信统一通知发送方法。
    - [x] 调用微信 `access_token` + 订阅消息 API。
    - [x] ⚠️ **当前为 Mock 模式**：`application.yml` 中 `wechat.app-id/secret/template-id` 为空，仅打日志不真实调用。`touser` 写死为 `"OPENID"` 占位，未对接真实 openId。
- [x] **幂等与重试**：
    - [x] Redis 幂等性检查 (`notify_record:{bookingId}`)。
    - [x] RabbitMQ 重试机制：最多 3 次，指数退避 3s→6s→10s，失败转死信队列。

### 1.3 业务闭环与实时反馈 (Service 层)
- [x] **教练确认/拒绝逻辑**：
    - [x] `POST /coach/confirm/{bookingId}` — 同意，扣课时 + 推送 `BOOKING_CONFIRMED`。
    - [x] `POST /coach/reject/{bookingId}` — 拒绝，推送 `BOOKING_REJECTED`。
    - [x] **原子扣课时**：`SysUserMapper.deductHours` 使用 `WHERE remaining_hours >= #{hours}` CAS 扣减。
    - [x] 事务提交后才触发通知（`TransactionSynchronizationManager.afterCommit`）。
- [x] **系统自动反馈逻辑**：
    - [x] 预约下单阶段，异常（课时不足/冲突）直接抛出 `BusinessException`。

### 1.4 前端对接
- [x] **Vue 前端**：所有业务页面已接入真实后端 API。
- [x] **小程序前端**：WebSocket 连接已接入（2026-12-24）；微信订阅服务通知真实对接仍需 AppID/模板/openId（未完成）。

---

## 2. 学生请假功能 — ✅ 已完成

### 2.1 后端业务逻辑
- [x] **请假接口**：`POST /student/leave/{bookingId}?reason=xxx`。
- [x] **时间判断逻辑**：
    - [x] **提前请假（日期 > 今天）**：自动退课时，状态 → `cancelled`。
    - [x] **当天请假（日期 == 今天）**：状态 → `leave_pending`，推送教练审批。

### 2.2 教练审批逻辑
- [x] **审批接口**：`POST /coach/handle-leave/{bookingId}?action=approve|reject`。
- [x] **状态流转**：
    - [x] approve → 退课时 + `cancelled`。
    - [x] reject → 回退 `confirmed`。
- [x] **结果反馈**：通过 WebSocket 推送 `LEAVE_APPROVED` / `LEAVE_REJECTED` 给学生。

---

## 3. 课时扣除与系统联调 — ✅ 已完成

### 3.1 课时扣除检查 (核心风控)
- [x] **扣费时机**：教练确认 (`confirm`) 时触发，不在预约时扣。
- [x] **原子性**：`deductHours` SQL + 订单状态更新在同一数据库事务中。
- [x] **请假退课时**：提前请假和教练同意请假均自动退还 1 课时。

### 3.2 高并发防护
- [x] **Redis 分布式锁**：预约 `booking_lock:{studentId}`（3s），确认 `booking_update:{bookingId}`（30s）。
- [x] **过期自动结算**：`processExpiredBookings()` 在查询时自动触发状态流转。

---

## 4. 数据库变更 — ✅ 已完成

- [x] `booking` 表支持完整状态枚举：`pending`、`confirmed`、`completed`、`cancelled`、`rejected`、`no_confirm`、`leave_pending`。
- [x] `booking` 表新增 `start_time`、`end_time`、`leave_reason`、`leave_time` 字段（`migration_add_leave.sql`）。
- [x] `notification` 表（`notification.sql`）。
- [x] `recharge_record` 表。

---

## 5. 接口级角色鉴权 — ✅ 已完成 (2026-06-29)

- [x] **JWT 携带角色**：`JwtUtils.generateToken` 新增 `userType` 声明。
- [x] **`@RequireRole` 注解**：标注在 Controller 类上指定允许的角色。
- [x] **拦截器校验**：`JwtInterceptor` 解析 `userType`，校验 `@RequireRole` 匹配。
- [x] **越权修复**：`CoachController.addSchedule` 的 `coachId` 改为从 JWT 获取，不再信任请求体。
- [x] `AdminController` → `@RequireRole("admin")`
- [x] `StudentController` → `@RequireRole("student")`
- [x] `CoachController` → `@RequireRole("coach")`

---

## 6. 分页功能 — ✅ 已完成 (2026-06-29)

- [x] **MyBatis-Plus 分页插件**：`MybatisPlusConfig` 配置 `PaginationInnerInterceptor`。
- [x] **`PageHelper<T>` 分页封装**：`pageNum`、`pageSize`、`total`、`pages`、`list`。
- [x] **列表接口分页**（默认 `pageNum=1, pageSize=10`）：
    - [x] `GET /student/schedules` — 可预约时段
    - [x] `GET /student/bookings` — 我的预约
    - [x] `GET /student/history` — 上课历史
    - [x] `GET /coach/schedules` — 排课列表
    - [x] `GET /coach/bookings` — 预约列表
    - [x] `GET /admin/venues` — 场地列表
    - [x] `GET /admin/coaches` — 教练列表
    - [x] `GET /admin/students` — 学生列表
- [x] **DB 级排序**：预约列表的状态权重排序下沉到 SQL（`ORDER BY CASE status ...`）。

---

## 7. 待办事项 (未来工作)

- [ ] **微信服务通知真实对接**：配置真实 `app-id`/`app-secret`/`template-id`，对接用户真实 `openId`（当前仍 Mock/占位）。
- [x] **前端分页适配**：Web/小程序已完成（2026-12-24）。
- [x] **`deleteSchedule` 归属校验**：已加归属校验与有效预约拦截（2026-12-24）。
- [x] **小程序前端开发**：WebSocket 已接；微信订阅消息授权仍未做（依赖真实 AppID）。
- [ ] **接口级按钮权限**：前端 `hasPerms` 当前恒返回 `true`，如需细粒度按钮控制需后端下发权限标识。

---

## 8. 2026-12-24 三端一致性修复记录

### 已修复（后端）
- [x] 注册限制：`/auth/register` 仅允许 `student` / `coach`，禁止注册 admin；管理员由初始化/后台创建
- [x] 用户接口脱敏：`SysUser.password` / `deleted` 加 `@JsonIgnore`，列表不再返回密码哈希
- [x] `/admin/user` 密码哈希 + DTO 校验 + 重名校验（新建用户可正常登录）
- [x] JWT 配置化（`application.yml` 的 `jwt.*` 生效，`JWT_SECRET` 环境变量）、Redis 会话令牌校验、`POST /auth/logout` 吊销；无效/过期统一返回 401
- [x] 新增 `GET /coach/venues`（修复教练排课场地下拉 403）
- [x] 预约模型按“1 教练对 N 学生”：同一排课可多人预约；同一学生同一时间跨教练冲突校验；文档同步
- [x] 排课冲突拆分为“同教练任意场地”+“同场地任意教练”；校验日期/时间/场地启用；toggle 启用同样校验
- [x] `DELETE /coach/schedule/{id}` 归属校验 + 有效预约（pending/confirmed/leave_pending）拦截
- [x] 状态机条件更新 + Redis 锁（book 锁在事务 afterCompletion 释放、owner token 校验；confirm/reject/cancel/leave/handleLeave 统一锁）
- [x] 取消仅允许 pending；提前请假/同意请假原子退课时；充值仅正数 1–999 且原子累加
- [x] 请假/审批通知改为 afterCommit；`processExpiredBookings` 独立 Bean + 定时任务；列表查询触发
- [x] WebSocket CONNECT 校验 Redis 会话；SUBSCRIBE 仅允许自己的频道；禁止客户端向 `/topic/**` SEND
- [x] 管理员通知：新预约/请假申请推送 `/topic/admin/{userId}` 并落库；通知中心接口；`PUT /notifications/read/{id}` 归属校验
- [x] 统计口径改为仅 `completed`；dashboard 增加 `totalVenues` / `totalCoaches` / `totalStudents`；统计/看板前触发过期结算
- [x] SQL：`schema.sql` 合并 `notification` 表与全部列，可重复执行；使用独立库 `lwt_booking`；`lwt.sql` 标记废弃；`migration_add_leave.sql` 幂等化；`notification.sql` 可独立执行
- [x] `API.md` / `README.md` 按实际契约重写关键章节（分页、鉴权、通知、统计、冲突规则、WS）
- [x] 冒烟脚本：`scripts/smoke-test.ps1`（86 项 API）、`scripts/ws-smoke.mjs`（15 项 WS）全部通过

### 已修复（Web 前端，`lwt-badminton-frontend`）
- [x] 8 个列表页适配 `PageHelper` 分页（pageNum/pageSize/el-pagination、空页回退、筛选重置）
- [x] 首页统计改用 total/list；教练排课场地下拉改调 `/coach/venues`
- [x] 7 种预约状态映射；预约列表展示时间/请假信息
- [x] 补学生请假、教练拒绝、请假审批、排课启停、场地删除
- [x] 通知中心页面 + 顶栏铃铛 + WebSocket STOMP 客户端（`/ws-native`、断线重连、自动刷新）
- [x] 登录后 `/user/online`、退出 `/auth/logout`；401/1004/1005 统一处理
- [x] 修复刷新强制跳 `/welcome`、UTC 日期、`hasPerms` 保留现状、看板口径/占比、错误中文化等

### 已修复（微信小程序，`lwt-badminton-wechat`）
- [x] 教练场地改调 `/coach/venues`；注册页可选学生/教练（不提供 admin）
- [x] `BASE_URL` 抽到 `utils/config.js`；分页 `requestPage` + 各列表加载更多；我的预约“全部日期”
- [x] 修复 `_bookingStatus` 未初始化导致预约按钮被禁用；已预约匹配含 `coachId` 并按时间区间重叠；时段冲突提示
- [x] 统计参数 `startDate/endDate` + 改日期自动重查；看板使用 `total*` 与 completed 口径
- [x] 冷启动恢复登录态；token 401/1004/1005 统一处理；登出调 `/auth/logout`
- [x] WS 重连指数退避/计数清零/onShow 重连/ERROR 处理/登录切换先断开；管理员订阅 `/topic/admin/{id}` 与通知刷新
- [x] 通知时间用 `createTime`；历史页预计算日月、空值保护；刷新按钮按 Tab；表单同步；输入校验等

### 仍未完成 / 不在本轮范围
- [ ] 微信订阅消息真实对接（AppID/Secret/模板/openId/授权与跳转页）；小程序正式域名/HTTPS 部署
- [ ] 密码升级为 BCrypt/Argon2（当前保持 MD5 兼容种子数据）；轮换默认口令与 JWT_SECRET
- [ ] 管理员禁用/改角色/重置密码接口；`hasPerms` 按钮级权限
- [ ] JUnit 自动化测试（当前为脚本级冒烟）；Web `vite build` 建议在普通终端复核（沙箱 esbuild EPERM）

## 9. 2026-12-28 P1 收尾 / 管理员接口 / P2 加固

> 前节“仍未完成”中以下项已在本轮完成：密码升级 BCrypt（兼容旧 MD5 自动升级）、管理员禁用/改角色/重置密码接口、JUnit 最小测试。

### 已修复（后端）
- [x] 登录令牌有效期按用户确认保持 **24h**（JWT/Redis/Web Cookie；6h 方案已回退）
- [x] JWT/STOMP CONNECT 校验用户当前状态与角色（禁用/删除/改角色后旧 token 立即 401）
- [x] 管理员接口：`PUT /admin/user/{id}/status|role|password`（自我保护/最后管理员保护，旧会话吊销）
- [x] 提前请假通知教练+管理员：新增 `LEAVE_AUTO_APPROVED`（WS + 落库，afterCommit）
- [x] P2：DTO 参数校验 + 400/405/429 统一中文错误；分页 `pageSize≤100`；通知 `limit≤200`
- [x] P2：登录失败统一 1003 + 连续 5 次锁 15 分钟；密码 BCrypt（兼容旧 MD5 自动升级）
- [x] P2：CORS/WS Origin 白名单（`CORS_ALLOWED_ORIGINS`）
- [x] P2：通知 `read-all` 单条 UPDATE；`markRead` 归属校验+幂等
- [x] P2：管理员用户列表含禁用用户并支持 `status` 过滤；场地 DTO/重名校验/防批量赋值；删除引用检查
- [x] P2：预约/排课 VO 批量取名（去 N+1）；历史/可预约/教练排课排序；删除未用非分页重载与 `getStudents()`
- [x] P2：DLQ 默认不消费保留消息（`MQ_CONSUME_DLQ=true` 才消费）；publisher confirms/returns 日志；重试语义注释
- [x] P2：微信通知超时/access_token Redis 缓存/JSON errcode 判断/跳转页与文案修正；默认 DB 口令留空
- [x] P2：移除 `isUserOnline` 死代码；文档修正“在线才推送”表述
- [x] P2：JUnit 5 单元测试（JwtUtils 4 + PageHelper 1）

### 已修复（Web / 小程序）
- [x] Web：P2 项（待确认数、已约人数、环境配置、头像限制、错误中文化、会话健壮性、角色同步等）见 `review/phase3-2026-12-28.md`
- [x] 小程序：P2 项（通知时间、历史日期、已读一致、WS 会话重置、校验/错误提示、角色守卫、在线状态调用等）见 `review/phase3-2026-12-28.md`

### 未完成 / 明确保留
- [ ] 微信订阅消息真实对接（AppID/Secret/模板/openId 绑定/授权）；当前仍 Mock + `touser=OPENID`
- [ ] MQ 覆盖全部事件 & 本地消息表/outbox；当前仅新预约 MQ + WS/DB 全事件
- [ ] `hasPerms` 按钮级权限（仍恒 true）
- [ ] Web token 改 HttpOnly Cookie 会话（当前前端 Cookie + Authorization 头；XSS 风险保留）
- [ ] 多标签页在线状态精确计数（在线标记仅参考，不影响通知）

## 10. 2026-12-28 Phase A（通知分页 / 在线计数 / 静态权限 / 头像 / CI）

> 用户确认：暂不接微信（无 AppID）；权限用静态三角色权限；头像走 OSS（无凭证时本地兜底）；HttpOnly/部署暂缓；通知分页与在线计数按 Phase A 推进。

### 已完成
- [x] 通知真正分页：`GET /notifications/page`（PageHelper，`pageSize≤100`）+ `GET /notifications/unread-count`；旧 `GET /notifications?limit=` 兼容保留；Web/小程序通知列表改分页/加载更多，铃铛未读改接口
- [x] 多标签页在线精确计数：Redis Set `user_ws_sessions:{userId}`；WS CONNECT/DISCONNECT 维护；最后一个会话断开才离线；`/user/offline`、`/auth/logout` 清空；已实测 2 个 WS 关 1 个仍在线
- [x] 静态角色权限：`PermissionCatalog`（student/coach/admin 权限码）；`/auth/login` 与 `/auth/info` 下发 `permissions`；`@RequirePermission` 校验（无权限 1006）；前端 `hasPerms`/`v-perms` 真实生效，关键按钮按权限显示
- [x] 头像跨设备：`sys_user.avatar_url` + `sql/migration_phase_a_20261228.sql`；`POST/DELETE /user/avatar`；JPG/PNG/WebP ≤2MB；阿里云 OSS（`AVATAR_STORAGE=oss` + `OSS_*`）与本地 `uploads/` 兜底；替换/删除清理旧对象；前端移除 localStorage base64 头像
- [x] CI：master `backend-ci`（`mvn clean package` + JUnit + gitleaks）、develop `web-ci`、wechat `wechat-ci`；`.github/dependabot.yml`（maven/npm→develop/github-actions）
- [x] 测试：JUnit 8 项（JwtUtils 4、PageHelper 1、PermissionCatalog 2、OSS SDK 加载 1）；Phase A API/WS/UI 回归；`review/phase-a-2026-12-28.md`

### 仍未完成（后续 Phase）
- [ ] 微信订阅消息真实对接 + openId 绑定 + outbox/MQ 全事件（需 AppID/模板/HTTPS 域名）
- [ ] HttpOnly Cookie + CSRF + WS 鉴权（Phase B；部署形态待确认）
- [ ] 权限按用户/角色动态配置（当前静态映射）
- [ ] 真实 OSS 凭证联调（代码已实现，需配置 `OSS_*`；无凭证时本机 fallback）
- [ ] 安全：git 历史初始提交曾含真实 MySQL 口令，请轮换本机 MySQL 口令与 JWT_SECRET；开启 GitHub Dependabot alerts/Secret scanning/push protection

## 11. 2026-12-28 移动端适配 + 上课统计 Excel 报表导出

### 已完成
- [x] Web 移动端适配（≤768px）：`src/style/mobile.scss`（在 main.ts 中晚于 Tailwind/Element Plus 导入）；欢迎页 2 列/看板 2×2/充值上下堆叠；筛选纵向铺满、分页收拢、对话框自适应且表单项纵向堆叠；10 个页面取消 `fixed="right"`，宽表保留全部列横向滑动（有提示）；桌面 UI 冒烟 49、移动冒烟 68；详见 `review/mobile-adaptation-2026-12-28.md`
- [x] 管理员数据看板导出（2026-12-28 首版 5-sheet；2026-12-29 按用户要求拆为两个导出表）：`GET /admin/report/export?type=detail|summary|all`（`admin:report:export`，Apache POI 5.2.5）：
  - `type=detail`：每节课明细单表（序号、上课日期、场地、上课时间、学生、教练；每生每节一行）；
  - `type=summary`：趋势汇总 6 sheets（趋势总览、按月汇总[补 0/累计/环比/备注]、按日汇总[补 0/星期/累计]、场地/教练/学生统计）；
  - `type=all`：原 5-sheet 完整报表（API 兼容，页面不显示旧按钮）
- [x] 导出验证：JUnit 16（`ClassReportExcelWriterTest` 8 项，含明细列/空明细/趋势月度日度/缺月补零环比）、`scripts/export-smoke.mjs` 28/28、无头 Edge 实际点击两个按钮下载 + openpyxl 核对（全部 7 条 completed：明细 7 行；趋势 4 个月补 0 合计 7 次/2159 分钟；9 月明细 6 行；8–10 月趋势 0/6/0）；样例与截图 `review/export-2026-12-29/`、说明 `review/export-2026-12-29.md`（12-28 首版见 `review/export-2026-12-28.md`）
- [x] 权限：`PermissionCatalog` admin 增加 `admin:report:export`；前端看板按钮按 `hasPerms` 显示；API/README/前端 README 同步

### 后续可选
- [ ] 扩展导出范围：全部预约流水（含 pending/confirmed/cancelled/leave 等）、用户列表、充值记录；趋势汇总可加原生 Excel 折线图/按周汇总
- [ ] 大数据量时改 SXSSF/流式或异步导出；导出审计日志（操作人/时间/范围）
- [ ] 真机（Android Chrome / 微信内置浏览器）验证移动端表格横向滑动与对话框；按需把学生/教练列表改手机卡片式
- [ ] 继续 Phase B（HttpOnly/部署）与 Phase C（微信真实 AppID）；轮换历史泄露的 MySQL 口令/JWT_SECRET

### 2026-12-29 下午追加：Web 上课趋势汇总（按周/按月/按季 选项）+ 趋势 Excel 扩展
- [x] Web 看板顶部“上课趋势汇总”卡片：`按周 / 按月 / 按季` 选项按钮（`el-radio-group`，默认按月）+ ECharts 柱线图（柱=已上课次数、线=上课学生数）+ 合计摘要 + 明细表（周期/起止日期/次数/学生/教练/场地/时长/累计/环比，环比颜色）；随日期筛选同步刷新；移动端 390/360 不超屏
- [x] 后端 `GET /admin/stats/trend?granularity=week|month|quarter|day&startDate=&endDate=`（`admin:dashboard:view`）；`ClassTrendCalculator` 统一按自然周（周一~周日，ISO 周）/自然月/自然季/自然日聚合；补 0（周≤104/月≤120/季≤40/日≤366）、累计、环比（首期 — / 上期 0→新增 / 由有到无 -100.0%）、去重人数/场地、时长（start~end）、峰值
- [x] 趋势汇总 Excel 增加 `按周汇总`、`按季汇总` → 共 8 sheets（趋势总览/按周/按月/按季/按日/场地/教练/学生）；与 Web 共用计算，数字一致；`type=detail`/`type=all` 不变
- [x] 验证：JUnit 17（`ClassReportExcelWriterTest` 9，含 ISO 跨年周与自然季度）；`scripts/trend-smoke.mjs` 45/45；`scripts/export-smoke.mjs` 28/28；UI 冒烟 54/54；移动冒烟 69/69；无头 Edge 截图 `review/trend-2026-12-29/`；样例 `review/export-2026-12-29/`（8 sheets）；说明 `review/trend-2026-12-29.md`
- [ ] 如需：Web 增加“按日”选项；趋势汇总导出只导出当前选中粒度（`granularity` 参数）；Excel 内嵌折线图；按教练/学生/场地的周/月/季交叉趋势

### 2026-12-29 傍晚追加：管理端“上课历史”（按班课排列 + 按学生/教练搜索）
- [x] 管理端菜单/页面 **上课历史**（`/admin/class-history`）：按班课卡片展示已上课记录（日期/星期、时间段/时长、场地/位置、教练、`N 人班`、完整学生名单）；按日期/开始时间倒序；分页以班课为单位
- [x] 搜索：关键词匹配学生/教练昵称/用户名（包含、忽略大小写、trim、≤50 字）；范围 全部（学生或教练）/ 仅学生 / 仅教练；可选日期范围；查询/重置/回车/清空；点击学生/教练名字可快捷按该人搜索；命中保留整班名单并高亮命中项
- [x] 后端 `GET /admin/class-history`（`admin:dashboard:view`，`@RequireRole("admin")`）：`ClassHistoryService` 按 `schedule_date+start_time+end_time+venue_id+coach_id` 合并 `completed` 预约；`ClassHistoryVO/ClassHistoryStudentVO`；无 schema 变更；未新增权限码
- [x] 验证：JUnit 24（新增 `ClassHistoryServiceTest` 7 项）；`scripts/history-smoke.mjs` 37/37（数据无关）；UI 冒烟 60/60（+6 项）；移动冒烟 73/73（+上课历史）；360 手工审计；截图 `review/class-history-2026-12-29/`；说明 `review/class-history-2026-12-29.md`
- [x] 演示数据：`sql/seed-history-demo.sql` 已应用到当前库（+18 班课 / +52 completed / +18 排课；可重复执行）→ 59 条 completed / 21 个班课 / 11 学生 / 6 教练 / 3 场地 / 7559 分钟；明细与回退见 `review/test-data-2026-12-29.md`；冒烟脚本改为数据无关；截图重拍
- [ ] 可选扩展：显示 `slot_class` 的时段班课模板名/学员分组；“只列命中学生”；搜索手机号；SQL 分组/班课分页（大数据量）；管理端全量预约流水页

### 2026-12-29 晚追加：教练端 / 学生端 Web 页面（仿小程序内容）
- [x] 学生端：`可预约时段`（全部日期/日期 + 教练头像胶囊 + 时段卡片 + 待确认/已确认/时段冲突状态 + 预约弹窗）、`我的预约`（日期/全部日期 + 时段班课入口 + 预约卡片/时间块 + 取消/请假）、`上课历史`（3 项统计 + 日期徽标卡片）、`个人信息`（5 项快捷入口 + 修改昵称 + 退出登录）
- [x] **新增学生端“时段班课”页面/菜单** `/student/slots`（Hero 分组提示、可报名时段/我的报名页签、报名/取消确认、报名状态提示、查看我的预约、报名说明）；`src/api/studentSlot.ts`；复用已有 `/student/slotclass/profile`、`/student/time-slots`、`/student/signups`、`/student/time-slots/{id}/signup`、`/student/signups/{id}/cancel`；无后端 Java/接口/schema/权限变更
- [x] 教练端：`排课管理`（排课卡片 + 内联新增排课表单 + 启用开关/已约人数/删除）、`预约列表`（学生预约卡片 + 待确认拒绝/接收、请假待审批拒绝/同意）、`个人信息`（通知中心/修改昵称/退出登录）
- [x] 演示数据 `sql/seed-role-web-demo.sql`（已应用，幂等）：student1 历史 3 班/5 completed、8 未来排课、student1 pending+confirmed、Coach Wang 待确认 1、时段班课模板 1 + 开放时段 3 + student1 报名 1；当前库 64 completed / 24 班课 / 7889 分钟；另有 pending 2/confirmed 1
- [x] 验证：新增 `scripts/role-web-smoke.mjs` 33/33；`ui-smoke` 62/62；`ui-mobile-smoke` 76/76；360 审计学生 5 页 + 教练 3 页 `docW=360`；JUnit 24、export 28/28、trend 45/45、history 37/37；截图 `review/role-web-2026-12-29/`；说明 `review/role-web-2026-12-29.md`
- [ ] 可选：Web 注册页（小程序 register）；通知 tab 化；可预约/我的预约默认“今天”开关；时段班课演示截止日期延长

### 2026-12-29 晚间追加：全站 AI 平台深色主题（参考 token.aitoolbox.xin 风格）
- [x] 全局深色主题 `src/style/aitoolbox.scss`：深墨底 + 青绿/蓝/紫光晕 + 细网格；玻璃卡片；Element Plus 全组件暗色覆盖；侧边栏渐变/胶囊菜单/active 渐变；navbar/tags 毛玻璃；修复 pure-admin 子菜单深红背景；学生/教练/管理端卡片页、时段班课 Hero、Coach 胶囊、时间块、表单 label 对比度
- [x] 登录/注册页落地页改版 `src/views/login/index.vue`、`src/views/register/index.vue`、`src/style/ai-auth.scss`：Hero + 渐变标题 + 功能 chips + 统计条 + 玻璃登录面板 + mono 状态脚；保留所有登录/注册逻辑与测试选择器；移动端 390 无溢出
- [x] 看板 ECharts 暗色画板：暗坐标/图例/tooltip；场地蓝、教练青绿、学生紫渐变柱；趋势蓝柱+青色折线+渐变面积
- [x] `platform-config.json` 默认 dark / `#3B9EFF` / `responsive-v2-` / HideFooter；`main.ts` 导入主题并强制 `dark`
- [x] 验证：`role-web-smoke` 33/33、`ui-smoke` 62/62、`ui-mobile-smoke` 76/76、登录 390 审计、ESLint/typecheck/build；截图 `review/ui-ai-2026-12-29/`；说明 `review/ui-ai-dark-2026-12-29.md`
- [ ] 可选：完整浅色主题适配（对标参考站的明暗切换）；welcome 图标底色/趋势表日期列微调

### 2026-12-29 晚续：浅色主题（默认，参考 token.aitoolbox.xin 浅色）+ 深浅双主题切换
- [x] 参考站浅色模式：白底 + 天蓝/薄荷/淡紫柔光 + 浅网格；近黑文字；蓝紫渐变标题；白玻璃卡片/面板；蓝渐变主按钮
- [x] 深色隔离：`aitoolbox.scss` → `aitoolbox-dark.source.scss`；`scripts/build-aitoolbox-dark.cjs` 生成 `aitoolbox-dark.scss`（全部规则限定 `html.dark`）；新增 `aitoolbox-light.scss`（`html:not(.dark)`，默认）
- [x] 默认浅色：`DarkMode=false / OverallStyle=light / ResponsiveStorageNameSpace=responsive-v3-`；`main.ts` 不再强制 dark；顺序 dark → ai-auth → light
- [x] 浅色侧边栏白玻璃 + 蓝紫 active 胶囊、navbar/tags 白玻璃；Element 白玻璃组件（卡片/按钮/输入/表格/分页/弹窗/标签/描述）；角色页浅色 Hero（白+柔光、蓝紫统计）+ 卡片微调；登录/注册浅色
- [x] `ThemeToggle` 组件：登录/注册顶部 + 应用顶栏（通知铃铛右侧）；浅↔深切换、图标/title 同步、`responsive-v3-layout` 持久化（刷新保持）
- [x] 看板 ECharts 随主题换色：`useDark()` + `chartTheme`；浅色坐标/白 tooltip/蓝青紫渐变柱/深青折线；`watch(isDark)` 重绘四图
- [x] 验证：`role-web-smoke` 33/33、`ui-smoke` 62/62、`ui-mobile-smoke` 76/76（默认浅色）；登录 390、切换/持久化、浅/深看板、学生端深色回归、浅色角色页无错；截图 `review/ui-ai-light-2026-12-29/`（24 张）；说明 `review/ui-ai-light-2026-12-29.md`
- [ ] 可选：看板趋势表“起止日期”列折行优化；“系统”跟随主题入口（设置面板已有，未改）

### 2026-12-29 晚续：教练端“查看课程报名学生”（hover 前五 + 省略号 + 详情页）
- [x] 后端：`CoachEnrollmentService` + `CoachScheduleStudentsVO` / `CoachEnrollmentStudentVO` + `GET /coach/schedules/{id}/students`（`coach:schedule:view`，仅排课所属教练；他人 403、不存在 404）；名单含 pending/confirmed/leave_pending/completed，按报名时间升序、学生去重；返回账号/手机号/分组/剩余课时/状态/报名与确认时间/请假信息/预约单号；无新增权限/表/schema
- [x] 前端组件 `ScheduleEnrollPreview`：排课卡片显示“报名学生”+ 前五头像 + “…”（>5）+ 人数；真实 hover 浮层展示前五（序号/姓名/账号/手机号/分组/课时/状态/报名时间）+ “…”省略行“还有 N 位学生，点击查看全部”；点击组件/浮层进入详情页；≤5 全部展示；0 人/加载/错误提示；390 单行 29px
- [x] 详情页 `/coach/schedules/:id/students`（隐藏路由）：Hero 课程摘要 + 统计（报名学生/当前有效/待确认/已完成）+ 全部报名学生完整信息卡片（#1~#N）；状态筛选（带人数）、姓名/账号/手机号搜索、清空筛选、刷新、返回；404/403 错误态；浅色/深色/桌面/390
- [x] 演示数据 `sql/seed-coach-enroll-demo.sql`（已应用，幂等）：coach1 01-04 排课新增 5 位 pending → 共 6 位（前五王小明/李小红/张小强/刘小芳/赵大宝，第 6 Student Chen）；历史 12-26 3 位 completed；pending 总数 7；coach1 预约 11 条
- [x] 测试：JUnit +5 → **29**；新增 `scripts/coach-enroll-smoke.mjs` **24/24**；`role-web-smoke` **42/42**（+9）；`ui-smoke` 62/62、`ui-mobile-smoke` 76/76；错误态/历史/深浅色/390 实测；截图 `review/coach-enroll-2026-12-29/`（10 张）；说明 `review/coach-enroll-2026-12-29.md`；`API.md` §3.2.1
- [ ] 可选：详情页侧边栏/面包屑高亮（隐藏路由）；导出名单/批量联系学生；管理员查看任意课程名单

### 2026-12-30：教练端排课“重复添加时段”（模板 + 一键一天/一周/一个月）
- [x] 后端：`POST /coach/schedule/batch`（`coach:schedule:manage`，仅教练本人）；`ScheduleBatchDTO` → `ScheduleBatchResultVO`（range/days/startDate/endDate/created/skipped/createdDates/skippedDetails）；`CoachScheduleService#addSchedulesBatch` 循环复用 `addSchedule` 逐日校验（同日重排/教练冲突/场地占用/过期跳过），`@Transactional`；`CoachScheduleBatchServiceTest` 8 项 → JUnit **37**
- [x] 前端：`BatchAddDialog.vue`（模板场地+起止时间默认 20:00–22:00；快捷模板晚间/上午/下午；起始日期默认明天不可选过去；范围卡一天 1 天/一周 7 天/一个月 30 天 + 日期区间 + 预览；一键添加 N 个时段；结果面板新增/跳过明细；继续添加/完成；localStorage 模板记忆；浅/深色 + 390）；排课管理工具栏“重复添加”按钮 + 成功后清筛选回第一页刷新；`addSchedulesBatchApi` + 类型
- [x] 冒烟：新增 `scripts/coach-repeat-smoke.mjs` **26/26**（day/week/month、同天重复跳过、本人冲突 6/1、场地占用 6/1、400/401/403、清理校验）；`role-web-smoke` **48/48**（+6 重复添加弹窗只读项）；`ui-smoke` 62/62、`ui-mobile-smoke` 76/76；手工提交演示馆一周 6/1、继续一周 7/0、深色/390/模板记忆通过；截图 `review/coach-repeat-2026-12-30/`（7 张）；说明 `review/coach-repeat-2026-12-30.md`；`API.md` §3.1.1
- [x] 演示日期续期 `sql/seed-role-web-refresh-2026-12-30.sql`（清过期 no_confirm；+2027-01-05 黄教练/student1 pending；+2027-01-06 林教练；student1 可预约 9、黄教练 3；schedules 128；备份 `%TEMP%\lwt-booking-before-refresh-seed.sql`）
- [ ] 可选：按周几/仅工作日/自然月重复；多模板管理（当前仅记住上次模板）；批量撤销/删除；公共节假日跳过

### 2026-12-30：登录页 / 工作台宽屏自适应 + 删除“演示账号”栏
- [x] 登录页删除“演示账号：admin / admin123”栏（模板 + `ai-auth.scss` + 浅色 `.ai-demo-hint` 规则）；登录/注册页改整屏纵向居中（导航→main flex:1→页脚贴底）、容器 1360/≥1700 1520、标题 `clamp(36px,3.55vw,68px)`、面板 470、流式间距；矮屏（高≤790）压缩，≤1000 单列，≤600 手机紧凑布局
- [x] 角色工作台宽屏：新增 `src/style/adaptive.scss`，`coach-schedules`/`coach-bookings`/`student-bookings`/`student-history`/`student-schedules`/`slots-page` 水平居中；≥1600 排课页 1320、其余 1240；管理端数据看板保持全宽
- [x] 验证：新增 `scripts/ui-adaptive-smoke.mjs` **20/20**；`role-web-smoke` 48/48、`ui-smoke` 62/62、`ui-mobile-smoke` 76/76；ESLint/typecheck/build 通过；无后端/数据改动（JUnit 37 不变）；截图 20 张 `review/ui-adaptive-2026-12-30/`；说明 `review/ui-adaptive-2026-12-30.md`
- [ ] 可选：登录页底部加特性条/预览卡让 1920 更“满”；管理端非数据页（表单类）如也需限宽可追加；超宽 4K 的更多档位微调

### 2027-01-02：教练课后评语（每节课后给学生写评语）
- [x] 数据：`course_comment` 表（`sql/migration_course_comment.sql` + `schema.sql`；booking_id 唯一、rating 1~5 可空、content 1~500、tags 逗号分隔）；`sql/seed-course-comment-demo.sql` 初始 5 条（coach1 3 已写/2 待写；student1 2 已写 + 黄教练 booking 75 待写）
- [x] 后端：`CourseComment`/`CourseCommentDTO`/`CourseCommentVO`/`CoachCommentTaskVO`/`CoachCommentSummaryVO`/`CourseCommentMapper`/`CourseCommentService`；`CoachController`：GET `/coach/comments/tasks`（all/pending/done、keyword、分页、待写优先）、GET `/coach/comments/summary`、PUT `/coach/comments`（upsert；显式 UpdateWrapper 可清空 rating/tags）、DELETE `/coach/comments/{bookingId}`（幂等）；`StudentController`：GET `/student/comments`（只读自己）；`BookingVO`/`BookingServiceImpl` 增加 `commentId/commentRating/commentContent/commentTags/commentTime`；权限 `coach:comment:manage` / `student:comment:view`
- [x] 单测：`CourseCommentServiceTest` 14 项 → JUnit **51**；`PermissionCatalogTest` 增评语权限断言
- [x] 前端：路由 `课堂评语`（教练 `/coach/comments`、学生 `/student/comments`）；`src/views/coach/comments/index.vue`（统计/标签页/搜索/待写优先/卡片/撤回）；`CommentEditorDialog.vue`（1~5 星可“不评分”、6 标签最多 5、1~500 字、3 快捷句、空校验、新建/修改）；`src/views/student/comments/index.vue`（统计/教练筛选/评语卡）；`coach/bookings` 已完成卡片内嵌评语块 + 写/修改按钮 + 共用编辑器；`student/history` 内嵌评语 + 查看全部；`student/bookings` 已完成已写显示“查看评语”；`coach-comment.scss` + `adaptive.scss` 纳入两页；深色星级修复
- [x] 冒烟：新增 `scripts/course-comment-smoke.mjs` **46/46**；新增 `scripts/coach-comment-ui-smoke.mjs` **37/37**（含 coach4 搜索 Student Zhang → booking 75 写评语并保留；student1 3 条/4.7/深色/历史/我的预约/390）；`role-web-smoke` **53/53**；`ui-adaptive-smoke` **22/22**；`ui-smoke` **62/62**；`ui-mobile-smoke` **82/82**；ESLint/typecheck/build（3.81 MB）
- [x] 演示续期 `sql/seed-role-web-refresh-2027-01-02.sql`：booking 81 → 2027-01-07 confirmed；+4 个黄教练排课（01-07~10 09:00–11:00）→ 可预约 9（黄教练 5）；时段班课 3 个移至 01-07/09/10 并 OPEN、student1 报名 REGISTERED；最终 comments 6（coach1 3 + student1 3）、coach1 5/3/2、coach4 28/1/27、student1 上课历史 3 条全内嵌评语；备份 `%TEMP%\lwt-booking-before-comment-seed.sql`、`%TEMP%\lwt-booking-before-slot-refresh.sql`
- [x] 文档/截图：`review/coach-comment-2027-01-02.md`、`review/coach-comment-2027-01-02/` **15 张**（浅/深/弹窗/390/coach4/学生/历史/预约列表）；`API.md` §2.9/§3.8/§6；README/TODO/test-data/role-web/frontend README + en-US
- [ ] 可选：评语通知/待写角标提醒；学生回复/点赞；草稿；管理员查看/审核；同一预约多条评语；标签自定义管理；按课次批量评语
