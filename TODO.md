# 羽毛球授课平台 - 开发进度

> 最后更新：2026-06-29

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
- [ ] **小程序前端**：WebSocket 连接与微信服务通知对接（需配置真实 AppID）。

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

- [ ] **微信服务通知真实对接**：配置真实 `app-id`/`app-secret`/`template-id`，对接用户真实 `openId`。
- [ ] **前端分页适配**：前端列表页面需从 `data` 数组改为 `data.list` + 分页组件。
- [ ] **`deleteSchedule` 归属校验**：当前 `DELETE /coach/schedule/{id}` 未校验排课是否属于当前教练。
- [ ] **小程序前端开发**：WebSocket 连接、微信订阅消息授权。
- [ ] **接口级按钮权限**：前端 `hasPerms` 当前恒返回 `true`，如需细粒度按钮控制需后端下发权限标识。
