# LWT Course Booking System - API Documentation

## Base URL
```
http://localhost:8080
```

## Common Response Format
```json
{
  "code": 200,
  "msg": "success",
  "data": {}
}
```

| code | 说明 |
|------|------|
| 200 | 成功 |
| 400 | 参数错误/业务异常 |
| 401 | 未登录/token失效 |
| 403 | 无权限 |
| 404 | 资源不存在 |
| 405 | 请求方法不支持 |
| 429 | 登录失败次数过多（限流锁定） |
| 500 | 服务器错误 |

> **2026-12-24 契约变更（以此为准，旧示例如与本节冲突以本节/代码为准）**
>
> 1. **分页**：8 个列表接口统一返回 `data = {pageNum,pageSize,total,pages,list}`（`PageHelper<T>`），请求参数 `pageNum`（默认 1）、`pageSize`（默认 10）；不再是数组。涉及 `/student/schedules|bookings|history`、`/coach/schedules|bookings`、`/admin/venues|coaches|students`。
> 2. **鉴权**：`/auth/info` 需要登录（仅 `/auth/login`、`/auth/register` 公开）；无效/过期/已登出 token 统一返回业务码 `401`（兼容旧码 `1004/1005`）；HTTP 状态通常仍为 200。新增 `POST /auth/logout` 吊销服务端会话。
> 3. **注册**：`POST /auth/register` 的 `userType` 仅允许 `student` / `coach`，传入 `admin` 返回 400。
> 4. **新增接口**：`GET /coach/venues`（教练可读场地，不分页）；`POST /auth/logout`；`DELETE /admin/venue/{id}`；`/notifications` 系列（GET、PUT read/{id}、PUT read-all、DELETE）。
> 5. **预约模型**：一个教练可对 N 个学生授课——同一排课可多人预约；同一学生同一时间（跨教练）不能有重叠的有效预约（`pending/confirmed/leave_pending`）。
> 6. **排课**：新增/启用时校验“同一教练任意场地时间重叠”与“同一场地任意教练时间重叠”；`DELETE /coach/schedule/{id}` 校验归属并拦截存在有效预约的时段。
> 7. **状态**：`cancel` 仅允许 `pending`；`confirmed` 只能请假；`leave_pending` 过期自动 `completed` **不退款**；提前请假自动退 1 课时。
> 8. **统计口径**：`/admin/dashboard` 的 `totalBookings`/`venueStats`/`coachStats` 与 `/admin/stats/*` 仅统计 `completed`；dashboard 新增 `totalVenues`、`totalCoaches`、`totalStudents` 原始总数。
> 9. **管理员通知**：WS 新增 `/topic/admin/{userId}`；新预约/请假申请通知所有启用管理员并落库。
> 10. **WebSocket**：Web 与小程序统一使用原生 STOMP 端点 `/ws-native`；仅允许订阅自己的 `/topic/{role}/{userId}`，禁止客户端向 `/topic/**` 直接 SEND；消息类型共 7 种（见第 10 节）。
> 11. **登录有效期**：JWT 默认 **24 小时**（`jwt.expiration=86400000`，可用 `JWT_EXPIRATION` 覆盖）；Redis 会话 `user:token:{id}` 与 Web 端 Cookie 同步为 24h（Web 与小程序一致）。每次请求还会校验用户当前状态与角色（禁用/删除/改角色后旧 token 立即失效）。
> 12. **管理员用户管理新增**：`PUT /admin/user/{id}/status?enable=true|false`（启用/禁用）、`PUT /admin/user/{id}/role?userType=student|coach|admin`（改角色）、`PUT /admin/user/{id}/password`（body `{"password":"..."}` 重置密码）；禁用/改角色/重置密码后该用户旧 token 立即失效。
>
> **2026-12-28 P2 契约变更（以下为准）**
>
> 13. **参数校验与错误响应**：DTO 使用 Jakarta Validation，非法/缺失字段统一返回 `code=400` + 中文消息；坏 JSON、缺必填 query、日期/数字类型错误、分页越界均为 400（不再是 500）。`pageNum ≥ 1`，`pageSize` 范围 **1–100**（超出 400）。错误消息已中文化（如 `400 参数错误`、`500 系统异常，请稍后重试`）；方法不支持 405。
> 14. **登录安全**：用户不存在与密码错误统一返回 `1003 用户名或密码错误`（不再用 1001 区分，防枚举）；同一用户名 10 分钟内连续失败 5 次锁定 15 分钟，期间登录返回 `429`。密码升级为 **BCrypt**；旧 MD5 账号仍可登录，首次成功后自动升级为 BCrypt。`/auth/login` 的 `username/password` 必填。
> 15. **管理员列表/场地**：`GET /admin/coaches|students` 默认**包含禁用用户**，支持 `status=0|1` 过滤，按 id 升序；`pageSize` 最大 100。`POST/PUT /admin/venue` 使用 `VenueDTO`：`name` 必填（≤100，不可重名）、`location` 可选（≤255）；更新时 `id` 必填；**不接受** `status/createTime` 等字段（状态不可由该接口修改）；重复名/空名返回 400。
> 16. **通知**：`GET /notifications?limit=` 默认 100、最大 200、按 `createTime`+`id` 倒序；`PUT /notifications/read/{id}` 归属校验且重复标记幂等；`PUT /notifications/read-all` **不需要 body**，单条 UPDATE 完成；`DELETE /notifications` 清空。
> 17. **CORS / WebSocket Origin**：改为白名单 `CORS_ALLOWED_ORIGINS`（默认本地 Vite 8848/8849/5173 与 `https://servicewechat.com`）；生产部署请配置实际前端域名。非法 Origin 的预检/WS 握手被拒。
> 18. **MQ / 微信**：`max-attempts=3` = 首次 + 2 次重试；DLQ 默认**不消费**（失败消息保留在 `booking.notify.dlq`，设置 `MQ_CONSUME_DLQ=true` 才记录并 ACK）；开启 publisher confirms/returns 日志。微信通知加连接 3s/读取 5s 超时、access_token Redis 缓存、JSON `errcode` 判断；`touser` 仍为 `OPENID` 占位、配置为空仍 Mock、MQ 仅覆盖新预约（未做 outbox）。
> 19. **在线状态**：`user_online:{id}` 仅作参考标记，**不决定推送**；通知始终 WS + 落库。`isUserOnline` 死代码已移除；多标签页关闭一个可能提前清除在线标记（不影响通知）。
> 20. **测试**：新增 JUnit 5 单元测试（`lwt-common/src/test`：JwtUtils 4 + PageHelper 1）；三端冒烟脚本保留。

## Authentication
所有需要登录的接口需在请求头携带：
```
Authorization: Bearer <token>
```

---

## 接口速查

### Auth 认证模块（无需登录）
| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/auth/login` | 用户登录 |
| POST | `/auth/register` | 用户注册（`userType` 仅 `student`/`coach`） |
| POST | `/auth/logout` | 退出登录（需登录；吊销 token 并清在线） |
| GET | `/auth/info` | 获取当前用户信息（**需要登录**，不公开） |

### Student 学生模块
| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/student/schedules` | 查看可预约时段 |
| POST | `/student/book/{scheduleId}` | 预约课程 |
| GET | `/student/bookings` | 查看我的预约 |
| GET | `/student/history` | 查看上课历史 |
| POST | `/student/cancel/{bookingId}` | 取消预约 |
| POST | `/student/leave/{bookingId}?reason=xxx` | 申请请假 |
| GET | `/student/coaches` | 查看所有教练 |
| GET | `/student/info` | 查看个人信息 |

> 说明：`/student/schedules`、`/student/bookings`、`/student/history` 均返回 `PageHelper` 分页结构（见顶部变更说明）；`/student/bookings` 不传 `date` 表示**全部日期**；`/student/coaches` 不分页。

### Coach 教练模块
| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/coach/venues` | 教练可读场地列表（仅启用、不分页；用于排课下拉） |
| POST | `/coach/schedule` | 设置可预约时段 |
| GET | `/coach/schedules` | 查看我的排课 |
| PUT | `/coach/schedule/{scheduleId}/toggle?enable=true\|false` | 启用/禁用排课 |
| DELETE | `/coach/schedule/{scheduleId}` | 删除排课时段 |
| GET | `/coach/bookings` | 查看预约列表 |
| POST | `/coach/confirm/{bookingId}` | 接收预约（扣课时） |
| POST | `/coach/reject/{bookingId}` | 拒绝预约 |
| POST | `/coach/handle-leave/{bookingId}?action=approve\|reject` | 处理请假申请 |

> 说明：`/coach/schedules`、`/coach/bookings` 返回 `PageHelper` 分页结构；`DELETE /coach/schedule/{id}` 仅允许删除自己的排课，且该时段存在 `pending/confirmed/leave_pending` 预约时返回 400；排课冲突校验见顶部第 6 条。

### Admin 管理员模块
| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/admin/venues` | 获取场地列表 |
| POST | `/admin/venue` | 新增场地 |
| PUT | `/admin/venue` | 更新场地 |
| GET | `/admin/coaches` | 查看教练列表 |
| GET | `/admin/students` | 查看学生列表 |
| POST | `/admin/user` | 新增用户 |
| PUT | `/admin/user/{id}/status?enable=true\|false` | 启用/禁用用户（不能禁用自己或最后一个管理员） |
| PUT | `/admin/user/{id}/role?userType=student\|coach\|admin` | 修改用户角色（不能改自己或最后一个管理员） |
| PUT | `/admin/user/{id}/password` | 重置密码，body `{"password":"6-32位新密码"}` |
| POST | `/admin/recharge` | 课时充值 |
| GET | `/admin/dashboard` | 数据看板 |
| GET | `/admin/stats/venue` | 场地使用统计 |
| GET | `/admin/stats/coach` | 教练上课统计 |
| GET | `/admin/stats/student` | 学生上课统计 |

> 说明：`/admin/venues`、`/admin/coaches`、`/admin/students` 返回 `PageHelper` 分页结构；`totalBookings`、`venueStats`、`coachStats`、`usageCount`、`classCount` 均只统计 `completed`；dashboard 额外返回 `totalVenues`、`totalCoaches`、`totalStudents`。`DELETE /admin/venue/{id}` 在有排课/预约引用时返回 400。

---

## 1. Auth 认证模块

### 1.1 用户登录
**POST** `/auth/login`

> **说明**：用户登录获取 token，登录后所有需要权限的接口都依赖此 token

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| username | String | 是 | 用户名 |
| password | String | 是 | 密码（BCrypt 存储；兼容旧 MD5 并在登录成功后自动升级） |

> 登录失败：用户不存在/密码错误统一 `code=1003, msg=用户名或密码错误`；连续失败 5 次锁定 15 分钟，期间返回 `429`。
> 成功返回 `{token,userId,userType}`；JWT 与 Redis 会话有效期 24h。

**请求示例**：
```json
{
  "username": "student1",
  "password": "student123"
}
```

**响应示例**：
```json
{
  "code": 200,
  "msg": "success",
  "data": {
    "token": "eyJhbGci...",
    "userId": 4,
    "userType": "student"
  }
}
```

---

### 1.2 用户注册
**POST** `/auth/register`

> **说明**：新用户注册，`userType` 仅允许 `student` / `coach`（**不允许注册 admin**，否则返回 400）。用户名 3–50 字符，密码 6–32 字符。

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| username | String | 是 | 用户名（不可重复） |
| password | String | 是 | 密码 |
| nickname | String | 否 | 昵称 |
| phone | String | 否 | 手机号 |
| userType | String | 是 | 用户类型：**仅 student / coach** |

**请求示例**：
```json
{
  "username": "student3",
  "password": "123456",
  "nickname": "小王",
  "phone": "13800138000",
  "userType": "student"
}
```

---

### 1.3 获取当前用户信息
**GET** `/auth/info`

> **说明**：根据 token 获取当前登录用户的详细信息（**需要登录**；未登录/失效返回 401）。返回字段不含 password。

---

### 1.4 退出登录
**POST** `/auth/logout`

> **说明**：删除服务端会话令牌 `user:token:{userId}` 并清除在线标记。退出后旧 JWT 立即失效（再访问受保护接口返回 401）。前端应在退出/登录失效时调用。

**响应示例**：
```json
{ "code": 200, "msg": "success", "data": null }
```

---

## 2. Student 学生模块

### 2.1 查看可预约时段
**GET** `/student/schedules`

> **说明**：查看所有教练的可预约时段，可按日期和教练筛选。学生据此发起预约

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| date | String | 否 | 日期，格式 yyyy-MM-dd |
| coachId | Long | 否 | 教练ID |

**响应示例**：
```json
{
  "code": 200,
  "data": [
    {
      "id": 1,
      "coachId": 2,
      "coachName": "王教练",
      "venueId": 1,
      "venueName": "1号场",
      "scheduleDate": "2026-05-10",
      "startTime": "09:00",
      "endTime": "10:00",
      "bookedCount": 0,
      "status": 1
    }
  ]
}
```

---

### 2.2 预约课程
**POST** `/student/book/{scheduleId}`

> **说明**：学生对某个时段发起预约。系统自动进行冲突检测：
> 1. 时段是否存在且可用
> 2. 学生课时是否充足
> 3. 学生是否已预约该教练该时段
> 4. 该场地该时段是否已被其他学生占用

预约时自动保存 startTime、endTime 到预约记录。

| 参数 | 类型 | 说明 |
|------|------|------|
| scheduleId | Long (路径参数) | 可预约时段ID |

---

### 2.3 查看我的预约
**GET** `/student/bookings`

> **说明**：查看当前学生的所有预约记录，可按日期筛选。自动处理过期状态转换

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| date | String | 否 | 日期筛选 |

---

### 2.4 查看上课历史
**GET** `/student/history`

> **说明**：查看已完成（completed）的历史上课记录，按 `scheduleDate`、`createTime` 倒序；返回 `PageHelper<BookingVO>`（`pageNum`/`pageSize`）。

---

### 2.5 取消预约
**POST** `/student/cancel/{bookingId}`

> **说明**：**仅 `pending` 状态可取消**；`confirmed` 不可取消（需走请假）；`completed`/`rejected`/`cancelled`/`no_confirm`/`leave_pending` 均返回 400，不允许篡改状态。

| 参数 | 类型 | 说明 |
|------|------|------|
| bookingId | Long (路径参数) | 预约记录ID |

---

### 2.6 申请请假
**POST** `/student/leave/{bookingId}?reason=xxx`

> **说明**：对已确认的预约申请请假：
> - 提前请假（日期 > 今天）：自动同意，退还 1 课时，状态变为 cancelled
> - 当天请假（日期 == 今天）：状态变为 leave_pending，等待教练审批

| 参数 | 类型 | 说明 |
|------|------|------|
| bookingId | Long (路径参数) | 预约记录ID |
| reason | String (查询参数) | 请假原因 |

---

### 2.7 查看所有教练
**GET** `/student/coaches`

> **说明**：获取所有状态正常的教练列表，用于选择教练查看其可预约时段

---

### 2.8 查看个人信息（含剩余课时）
**GET** `/student/info`

> **说明**：获取当前学生的详细信息，包含 `remainingHours`（剩余课时）

---

## 3. Coach 教练模块

### 3.1 设置可预约时段
**POST** `/coach/schedule`

> **说明**：教练设置自己未来可预约的时间段和场地（不能早于当前时间，`startTime < endTime`，场地需存在且启用）。系统检测冲突：
> - 同一教练任意场地在该时段是否已有启用的排课
> - 同一场地任意教练在该时段是否已有启用的排课
>
> 业务模型为“一个教练对 N 个学生授课”，排课本身不限制预约人数；同一排课可被多名学生预约。

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| coachId | Long | 是 | 教练ID（从token获取） |
| venueId | Long | 是 | 场地ID |
| scheduleDate | String | 是 | 日期 yyyy-MM-dd |
| startTime | String | 是 | 开始时间 HH:mm |
| endTime | String | 是 | 结束时间 HH:mm |

**请求示例**：
```json
{
  "coachId": 2,
  "venueId": 1,
  "scheduleDate": "2026-05-10",
  "startTime": "09:00",
  "endTime": "10:00"
}
```

---

### 3.2 查看我的排课
**GET** `/coach/schedules`

> **说明**：查看教练自己设置的所有可预约时段

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| date | String | 否 | 日期筛选 |

---

### 3.3 删除排课时段
**DELETE** `/coach/schedule/{scheduleId}`

> **说明**：仅能删除**自己**的排课（归属校验，他人排课返回 403）。如果该时段存在有效预约（`pending` / `confirmed` / `leave_pending`），返回 400 不允许删除；`cancelled`/`rejected`/`completed` 等历史预约不拦截。

---

### 3.4 启用/禁用排课
**PUT** `/coach/schedule/{scheduleId}/toggle?enable=true|false`

> **说明**：启用或禁用某个排课时段：
> - 禁用（enable=false）：直接设为不可用，学生端不可见，不影响已有预约
> - 启用（enable=true）：设为可用，同时检测“同一教练任意场地”与“同一场地任意教练”的时间重叠，有冲突则拒绝；已过期的排课不能启用

**请求参数**：

| 参数 | 类型 | 说明 |
|------|------|------|
| scheduleId | Long (路径参数) | 排课ID |
| enable | Boolean (查询参数) | true=启用，false=禁用 |

---

### 3.5 查看预约列表
**GET** `/coach/bookings`

> **说明**：查看学生的预约申请，包含所有状态的记录。自动处理过期状态转换

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| date | String | 否 | 日期筛选 |

---

### 3.5 接收预约
**POST** `/coach/confirm/{bookingId}`

> **说明**：教练接收学生的预约请求。执行以下操作：
> 1. 将预约状态从 `pending` 改为 `confirmed`
> 2. **自动扣除学生 1 课时**（`remaining_hours - 1`）

| 参数 | 类型 | 说明 |
|------|------|------|
| bookingId | Long (路径参数) | 预约记录ID |

---

### 3.6 拒绝预约
**POST** `/coach/reject/{bookingId}`

> **说明**：教练拒绝学生的预约请求，状态变为 `rejected`，不扣课时

| 参数 | 类型 | 说明 |
|------|------|------|
| bookingId | Long (路径参数) | 预约记录ID |

---

### 3.7 处理请假申请
**POST** `/coach/handle-leave/{bookingId}?action=approve|reject`

> **说明**：教练处理学生的当天请假申请
> - approve：同意请假，退还 1 课时，状态变为 cancelled
> - reject：拒绝请假，状态恢复为 confirmed

| 参数 | 类型 | 说明 |
|------|------|------|
| bookingId | Long (路径参数) | 预约记录ID |
| action | String (查询参数) | approve 或 reject |

---

## 4. Admin 管理员模块

### 4.1 场地管理

#### 获取场地列表
**GET** `/admin/venues`

#### 新增场地
**POST** `/admin/venue`

| 参数 | 类型 | 说明 |
|------|------|------|
| name | String | 场地名称，如 "1号场" |
| location | String | 位置描述 |

#### 更新场地
**PUT** `/admin/venue`

| 参数 | 类型 | 说明 |
|------|------|------|
| id | Long | 场地ID |
| name | String | 场地名称 |
| location | String | 位置描述 |

> 2026-12-28：新增/更新均使用 `VenueDTO`（`name` 必填 ≤100 且不可重名；`location` ≤255）；更新必须有 `id`；`status/createTime` 不再接受客户端提交（状态保持原值）。

---

### 4.2 用户管理

#### 查看教练列表
**GET** `/admin/coaches`
> 可选 `status=0|1`；不传则包含启用与禁用用户。分页 `pageSize≤100`。

#### 查看学生列表
**GET** `/admin/students`
> 可选 `status=0|1`；不传则包含启用与禁用用户。分页 `pageSize≤100`。

#### 新增用户
**POST** `/admin/user`

| 参数 | 类型 | 说明 |
|------|------|------|
| username | String | 用户名 |
| password | String | 密码（服务端 BCrypt 哈希后存储，新建用户可正常登录；6–32 位） |
| nickname | String | 昵称 |
| phone | String | 手机号 |
| userType | String | student / coach / admin |

---

### 4.3 课时充值
**POST** `/admin/recharge`

> **说明**：管理员手动为学生充值课时

| 参数 | 类型 | 说明 |
|------|------|------|
| userId | Long | 学生ID |
| hours | Integer | 充值课时数 |

**请求示例**：
```json
{
  "userId": 4,
  "hours": 10
}
```

---

### 4.4 数据看板
**GET** `/admin/dashboard`

> **说明**：预约统计数据，用于数据看板展示；**仅统计 `completed`（已上课）状态**。另返回 `totalVenues` / `totalCoaches` / `totalStudents` 原始总数（不受日期与预约状态影响）。

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| startDate | String | 否 | 开始日期 |
| endDate | String | 否 | 结束日期 |

**响应示例**：
```json
{
  "code": 200,
  "data": {
    "totalBookings": 15,
    "venueStats": {
      "Court 1": 5,
      "Court 2": 4
    },
    "coachStats": {
      "王教练": 8,
      "李教练": 7
    }
  }
}
```

| 字段 | 说明 |
|------|------|
| totalBookings | 指定时间内已上课（仅 `completed`）的预约总数 |
| venueStats | 各场地的预约次数统计 |
| coachStats | 各教练的预约次数统计 |
| totalVenues | 场地总数（原始值） |
| totalCoaches | 启用教练总数（原始值） |
| totalStudents | 启用学生总数（原始值） |

---

### 4.5 场地使用统计
**GET** `/admin/stats/venue`

> **说明**：获取各场地的使用次数统计（基于SQL GROUP BY，仅统计 `completed`）

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| startDate | String | 否 | 开始日期 |
| endDate | String | 否 | 结束日期 |

**响应示例**：
```json
{
  "code": 200,
  "data": [
    {
      "venueName": "Court 1",
      "location": "Building A, Floor 1",
      "usageCount": 25
    },
    {
      "venueName": "Court 2",
      "location": "Building A, Floor 1",
      "usageCount": 18
    }
  ]
}
```

| 字段 | 说明 |
|------|------|
| venueName | 场地名称 |
| location | 场地位置 |
| usageCount | 已上课次数（仅 `completed`） |

---

### 4.6 教练上课统计
**GET** `/admin/stats/coach`

> **说明**：获取各教练的上课次数统计（仅统计 `completed`）

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| startDate | String | 否 | 开始日期 |
| endDate | String | 否 | 结束日期 |

**响应示例**：
```json
{
  "code": 200,
  "data": [
    {
      "coachId": 2,
      "coachName": "王教练",
      "classCount": 15
    },
    {
      "coachId": 3,
      "coachName": "李教练",
      "classCount": 10
    }
  ]
}
```

| 字段 | 说明 |
|------|------|
| coachId | 教练ID |
| coachName | 教练昵称 |
| classCount | 已上课次数（仅 `completed`） |

---

### 4.7 学生上课统计
**GET** `/admin/stats/student`

> **说明**：获取各学生的上课次数统计（仅统计 `completed`）

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| startDate | String | 否 | 开始日期 |
| endDate | String | 否 | 结束日期 |

**响应示例**：
```json
{
  "code": 200,
  "data": [
    {
      "studentId": 4,
      "studentName": "小张",
      "classCount": 8
    },
    {
      "studentId": 5,
      "studentName": "小陈",
      "classCount": 5
    }
  ]
}
```

| 字段 | 说明 |
|------|------|
| studentId | 学生ID |
| studentName | 学生昵称 |
| classCount | 已上课次数（仅 `completed`） |

---

## 5. 预约状态说明

| 状态 | 说明 | 前端标签 |
|------|------|---------|
| `pending` | 学生已发起预约，等待教练接收 | 待确认（黄） |
| `confirmed` | 教练已接收预约，课时已扣除 | 已同意/已接收（蓝） |
| `completed` | 上课时间已过，自动完成（confirmed 过期自动转入） | 已完成（绿） |
| `cancelled` | 预约已取消（学生取消 / 教练同意请假退课时） | 已取消（灰） |
| `rejected` | 教练拒绝预约 | 教练已拒绝/已拒绝（红） |
| `no_confirm` | 预约时间过了，教练未接收 | 教练未确认/未确认（红） |
| `leave_pending` | 学生当天请假，等待教练审批 | 请假待审批（黄） |
| `leave` | 已请假（旧状态，不再使用） | 已请假（红） |

> 取消规则：仅 `pending` 可取消；`confirmed` 需走请假。

### 状态流转图

```
学生预约 → pending
              ├── 教练接收 → confirmed → completed（时间到自动）
              ├── 教练拒绝 → rejected
              └── 过期未处理 → no_confirm

请假（仅 confirmed 可发起，且课程尚未结束）：
confirmed → 提前请假（日期 > 今天） → cancelled（自动退 1 课时）
confirmed → 当天请假（日期 == 今天） → leave_pending
                          ├── 教练同意 → cancelled（退课时）
                          ├── 教练拒绝 → confirmed → completed
                          └── 过期未处理 → completed（**不退款**，2026-12 产品决策）
```

## 6. BookingVO 数据结构

用于预约相关接口返回的详细数据结构：

| 字段 | 类型 | 说明 |
|------|------|------|
| id | Long | 预约ID |
| studentId | Long | 学生ID |
| studentName | String | 学生昵称 |
| coachId | Long | 教练ID |
| coachName | String | 教练昵称 |
| venueId | Long | 场地ID |
| venueName | String | 场地名称 |
| scheduleDate | String | 预约日期（yyyy-MM-dd） |
| startTime | String | 开始时间（HH:mm:ss） |
| endTime | String | 结束时间（HH:mm:ss） |
| status | String | 状态：见预约状态说明 |
| createTime | String | 创建时间 |
| confirmTime | String | 确认时间 |
| leaveReason | String | 请假原因（提前请假/当天请假均有值；`cancelled` 也可能带值） |
| leaveTime | String | 请假时间 |

## 7. 冲突检测逻辑

### 预约时（学生端）
```
1. 检查 coach_schedule 是否存在、已启用、未过期；教练与场地均处于启用状态
2. 检查学生账号状态与 remainingHours > 0
3. 检查该学生同一时间（任意教练）是否已有 pending / confirmed / leave_pending 的有效预约（时间重叠即冲突）
4. 同一排课允许多名学生预约（一个教练对 N 个学生，无容量上限）
```

### 设置排课时（教练端）
```
1. 检查该教练任意场地在该时段是否已有启用的排课（时间重叠）
2. 检查该场地任意教练在该时段是否已有启用的排课（时间重叠）
3. 校验日期不早于今天、startTime < endTime、场地存在且启用
```

## 8. 过期自动处理规则

系统在查询预约列表时触发过期处理，并由定时任务每分钟兜底；规则如下：

| 原状态 | 条件 | 新状态 |
|--------|------|--------|
| confirmed | scheduleDate < 今天 或 (scheduleDate == 今天 且 endTime < 当前时间) | completed |
| pending | 同上 | no_confirm |
| leave_pending | 同上 | completed |

> 说明：`leave_pending` 过期转 `completed` 不退还课时（产品决策）。`confirmed` 过期转 `completed` 后才计入“已上课”统计。

---

## 9. 用户在线状态管理

### 9.1 标记在线
**POST** `/user/online`

> **说明**：标记当前登录用户在线。前端在页面加载/登录成功时调用。
>
> 后端将用户 ID 写入 Redis（`user_online:{userId}`），有效期 24 小时。
>
> 需要 JWT 认证（`Authorization: Bearer <token>`）。

**响应**：
```json
{ "code": 200, "msg": "success" }
```

### 9.2 标记离线
**POST** `/user/offline`

> **说明**：标记当前登录用户离线。前端在页面关闭/退出登录时调用。
>
> 后端从 Redis 删除 `user_online:{userId}`。
>
> 需要 JWT 认证。

**响应**：
```json
{ "code": 200, "msg": "success" }
```

---

## 10. WebSocket 实时通知

### 10.1 连接说明

系统使用 **STOMP over WebSocket** 实现实时推送。Web 端与小程序统一使用原生 WebSocket 端点 `/ws-native`；`/ws`（SockJS）保留兼容。

| 项目 | 说明 |
|------|------|
| 端点 | `ws://localhost:8080/ws-native`（原生 STOMP；`/ws` 为 SockJS 兼容端点） |
| 协议 | STOMP |
| 认证 | 需在 STOMP CONNECT 帧的 Header 中携带 `Authorization: Bearer <token>`，且 token 必须与 Redis 会话 `user:token:{userId}` 一致 |
| 授权 | 仅允许订阅自己的频道 `/topic/{role}/{自己的 userId}`；禁止客户端向 `/topic/**`、`/queue/**` 直接 SEND；违规返回 ERROR 并拒绝 |

### 10.2 订阅频道

| 用户角色 | 频道 | 说明 |
|----------|------|------|
| 教练 | `/topic/coach/{coachId}` | 新预约、请假申请 |
| 学生 | `/topic/student/{studentId}` | 确认/拒绝预约、请假审批结果 |
| 管理员 | `/topic/admin/{adminId}` | 新预约、请假申请（管理员通知中心） |

### 10.3 消息格式

#### 新预约通知（教练端）
**频道**：`/topic/coach/{coachId}`

**触发时机**：学生预约成功（事务提交后）；同时向所有启用管理员 `/topic/admin/{adminId}` 推送并落库

```json
{
  "type": "BOOKING_NEW",
  "bookingId": 1001,
  "studentName": "张三",
  "timestamp": 1715330000000
}
```

#### 确认通知（学生端）
**频道**：`/topic/student/{studentId}`

**触发时机**：教练确认预约（事务提交后）

```json
{
  "type": "BOOKING_CONFIRMED",
  "bookingId": 1001,
  "coachName": "王教练",
  "message": "教练已确认，预约成功！",
  "timestamp": 1715330000000
}
```

**其余消息类型**（同一频道体系）：

| type | 频道 | 触发时机 | 主要字段 |
|---|---|---|---|
| `BOOKING_REJECTED` | `/topic/student/{id}` | 教练拒绝预约 | type, bookingId, message, timestamp |
| `LEAVE_NEW` | `/topic/coach/{id}`、`/topic/admin/{id}` | 学生当天请假 | type, bookingId, studentName, timestamp |
| `LEAVE_AUTO_APPROVED` | `/topic/coach/{id}`、`/topic/admin/{id}` | 学生提前请假（自动同意、取消并退 1 课时） | type, bookingId, studentName, title, message, timestamp |
| `LEAVE_APPROVED` | `/topic/student/{id}` | 教练同意请假 | type, bookingId, message, timestamp |
| `LEAVE_REJECTED` | `/topic/student/{id}` | 教练拒绝请假 | type, bookingId, message, timestamp |

管理员推送额外包含 `title`、`message`、`studentName` 等字段；同时写入 `notification` 表，可通过通知中心接口查询。

### 10.4 连接流程

```
1. 前端登录 → 获取 JWT token
2. 前端建立 STOMP 连接（携带 token 认证）；登录接口也会写入在线标记
3. 根据角色订阅自己的频道 /topic/{role}/{userId}（后端校验归属）
4. 收到推送 → 弹通知 + 通知中心/铃铛列表更新
5. 页面关闭/退出 → 调用 POST /auth/logout（或 /user/offline）
```

### 10.5 在线状态说明

| 机制 | 说明 |
|------|------|
| Redis 标记 | `POST /user/online` 写入 `user_online:{userId}`，24h TTL |
| 自动清除 | WebSocket 断开时自动删除 Redis 标记 |
| 兜底策略 | 即使未调 `offline`，24h 后 TTL 到期自动清除 |
| 推送策略 | 所有通知始终推送并落库，**不依赖在线标记**；离线用户仍可在通知中心看到落库记录；`isUserOnline` 死代码已移除 |
| 多标签页说明 | 任一 WS 断开即清在线标记，多标签页可能提前标记离线；仅影响参考标记，不影响通知 |

---

## 11. 通知中心

所有接口需要登录，只操作当前登录用户自己的通知：

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/notifications?limit=` | 通知列表（按 `createTime`、`id` 倒序；`limit` 默认 100、最大 200） |
| PUT | `/notifications/read/{id}` | 单条标为已读；非本人通知返回 403 |
| PUT | `/notifications/read-all` | 本人全部标为已读（单条 UPDATE，无 body；重复调用幂等） |
| DELETE | `/notifications` | 清空本人全部通知 |

通知对象字段：`id, userId, type, title, content, bookingId, isRead(0/1), createTime`。
管理员会收到 `BOOKING_NEW`、`LEAVE_NEW`、`LEAVE_AUTO_APPROVED` 类型的通知（新预约 / 当天请假申请 / 提前请假）。

## 12. 错误码补充

- `401`：未登录，或 token 无效/过期/已登出（**统一返回 401**；旧码 `1004`、`1005` 仅保留兼容）。
- `403`：角色不匹配（`@RequireRole`）或无权操作他人资源。
- `1001` 用户不存在（其他业务查询使用）、`1002` 用户名已存在、`1003` **登录失败统一**为“用户名或密码错误”（用户不存在也是 1003）。
- `429`：登录失败次数过多，账号短时锁定。
- `400`：参数校验失败/业务参数非法（中文消息）；`405`：请求方法不支持。
- 登录密码采用 BCrypt；旧 MD5 仅在兼容期内可登录并在成功后自动升级。
- 业务异常通常 HTTP 状态仍为 200，请以响应体 `code` 为准。
