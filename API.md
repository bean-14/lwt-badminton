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
> 19. **在线状态**：`user_online:{id}` 仅作参考标记，**不决定推送**；通知始终 WS + 落库。`isUserOnline` 死代码已移除；Phase A 起多标签页用 WS 会话集合精确计数（见下方第 24 条）。
> 20. **测试**：新增 JUnit 5 单元测试（`lwt-common/src/test`：JwtUtils 4 + PageHelper 1）；三端冒烟脚本保留。
>
> **2026-12-28 Phase A 变更（以此为准）**
>
> 21. **通知真正分页 + 未读数**：新增 `GET /notifications/page?pageNum=1&pageSize=10` → `PageHelper<Notification>`（`pageSize 1..100`，`createTime desc, id desc`）；新增 `GET /notifications/unread-count` → `Result<Long>`（`data` 为数字）。旧 `GET /notifications?limit=` 保留兼容，Web/小程序改走新接口。
> 22. **静态角色权限**：`POST /auth/login` 的 data 与 `GET /auth/info` 的用户对象增加 `permissions: string[]`（权限码见第 14 节）。后端接口用 `@RequirePermission` 校验；无权限返回 `code=1006`（PERMISSION_DENIED）。前端 `hasPerms`/`v-perms` 按 permissions 生效。
> 23. **头像（服务端/OSS，跨设备）**：`POST /user/avatar`（multipart，字段 `file`）→ `Result<String>`（头像公开 URL）；`DELETE /user/avatar`；`/auth/info` 返回 `avatarUrl`。支持 JPG/PNG/WebP、默认 ≤2MB；存储见 `app.avatar.storage`（`auto`：OSS 配置齐全用 OSS，否则本地 `uploads`；`oss` 强制 OSS；`local` 本地）。本地模式 `/uploads/**` 公开静态访问（不需 JWT）；替换/删除时删除旧对象。
> 24. **多标签页在线精确计数**：STOMP CONNECT 把 sessionId 加入 Redis Set `user_ws_sessions:{userId}` 并置在线；DISCONNECT 仅移除该 sessionId，**最后一个会话断开才删除 `user_online:{userId}`**；`POST /user/offline` 与 `/auth/logout` 清空全部会话与在线标记。`/user/online`/登录仍可置在线（兼容）；在线标记仍不参与推送决策。
> 25. **CI/依赖/密钥扫描**：master 增加 GitHub Actions `backend-ci`（mvn clean package + JUnit + gitleaks）；develop 增加 `web-ci`（ESLint + typecheck + vite build）；wechat 增加 `wechat-ci`（JS 语法/JSON 检查）。`.github/dependabot.yml` 曾添加后因自动创建 14 个升级 PR（含 major）已移除；已创建 PR 需手动关闭/评估。
> 26. **上课统计 Excel 导出（2026-12-28；2026-12-29 拆为两个导出表）**：`GET /admin/report/export?type=detail|summary|all&startDate=&endDate=`（权限 `admin:report:export`）：
>     - `type=detail`：**每节课明细**（单表：序号、上课日期、场地、上课时间、学生、教练）；
>     - `type=summary`：**趋势汇总**（8 sheets：趋势总览、按周汇总、按月汇总、按季汇总、按日汇总 + 场地/教练/学生统计；按周/月/季/日补 0、累计、环比）；
>     - `type=all`（默认，兼容 12-28 版本）：完整 5-sheet 报表（报表概览、场地/教练/学生统计、已上课明细）。
>     统计口径与看板一致（仅 `completed`，按 `schedule_date` 过滤）。详见 4.8 节。
> 27. **Web 上课趋势汇总选项（2026-12-29）**：新增 `GET /admin/stats/trend?granularity=week|month|quarter|day&startDate=&endDate=`（`admin:dashboard:view`）；Web 管理员数据看板顶部新增“上课趋势汇总”卡片，提供 **按周 / 按月 / 按季** 选项按钮，直接显示趋势图 + 明细表（与 `type=summary` 导出共用 `ClassTrendCalculator`）。`type=summary` 工作簿同步增加 `按周汇总`、`按季汇总` sheet（共 8 个）。详见 4.9 节。
> 28. **管理端“上课历史”（2026-12-29）**：新增 `GET /admin/class-history?keyword=&searchType=all|student|coach&startDate=&endDate=&pageNum=&pageSize=`（`admin:dashboard:view`）：把同一日期/起止时间/场地/教练的 `completed` 预约合并为“班课”（完整学生名单），按日期倒序分页；关键词匹配学生或教练昵称/用户名（可限定范围），命中高亮、整班名单保留。Web 菜单“管理端 → 上课历史”（`/admin/class-history`）直接查看。详见 4.10 节。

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
| GET | `/auth/info` | 获取当前用户信息（**需要登录**，不公开；Phase A 起含 `permissions`、`avatarUrl`） |
| POST | `/user/avatar` | 上传/替换头像（multipart `file`；返回 URL） |
| DELETE | `/user/avatar` | 删除头像 |

### Student 学生模块
| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/student/schedules` | 查看可预约时段 |
| POST | `/student/book/{scheduleId}` | 预约课程 |
| GET | `/student/bookings` | 查看我的预约 |
| GET | `/student/history` | 查看上课历史 |
| GET | `/student/comments` | 查看我的课堂评语（教练课后评语，只读） |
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
| POST | `/coach/schedule/batch` | 重复添加时段（模板 + 一天 / 一周 / 一个月，逐日校验、冲突跳过） |
| GET | `/coach/schedules` | 查看我的排课 |
| GET | `/coach/schedules/{scheduleId}/students` | 查看某节排课的报名学生（完整名单，教练端“查看课程”组件/详情页） |
| PUT | `/coach/schedule/{scheduleId}/toggle?enable=true\|false` | 启用/禁用排课 |
| DELETE | `/coach/schedule/{scheduleId}` | 删除排课时段 |
| GET | `/coach/bookings` | 查看预约列表 |
| POST | `/coach/confirm/{bookingId}` | 接收预约（扣课时） |
| POST | `/coach/reject/{bookingId}` | 拒绝预约 |
| POST | `/coach/handle-leave/{bookingId}?action=approve\|reject` | 处理请假申请 |
| GET | `/coach/comments/tasks` | 教练端课堂评语任务（已完成预约；待写/已写/搜索/分页） |
| GET | `/coach/comments/summary` | 教练端课堂评语统计（已完成/已写/待写/评分人数/平均分） |
| PUT | `/coach/comments` | 撰写/修改评语（按 bookingId upsert；仅已完成且本人预约） |
| DELETE | `/coach/comments/{bookingId}` | 撤回评语（幂等） |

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
| GET | `/admin/stats/trend?granularity=week\|month\|quarter` | 上课趋势汇总（Web 按周/按月/按季 选项；补 0/累计/环比） |
| GET | `/admin/class-history?keyword=&searchType=all\|student\|coach` | 管理端上课历史（按班课排列；按学生/教练搜索；分页以班课计） |
| GET | `/admin/report/export?type=detail\|summary\|all` | 导出 Excel：`detail`=每节课明细、`summary`=趋势汇总、`all`=完整报表（默认兼容）；`admin:report:export` |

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

### 2.9 我的课堂评语（2027-01-02）
**GET** `/student/comments`（`student:comment:view`，学生只能看到自己的）

> **说明**：返回当前学生收到的教练课后评语（仅对应预约仍为 `completed` 且属于当前学生的评论）；按上课日期倒序、开始时间倒序。无评语返回空分页。
> 每条含教练/场地/课程日期时间/评分/标签/正文/首次撰写与最近更新时间；`CoachComment` 的写入仅教练可用。

**查询参数**：`pageNum`（默认 1）、`pageSize`（默认 10，最大 100）。

**返回 `data`**：`PageHelper<CourseCommentVO>`（`total/list`）：
`{id, bookingId, coachId, coachName, studentId, studentName, venueName, scheduleDate, startTime, endTime, rating, content, tags[], createTime, updateTime}`。
`rating` 可为 `null`（教练未评分）；`tags` 为数组（最多 5 个）。

**错误**：未登录 401；教练/管理员 403（学生专属）。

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

### 3.1.1 重复添加时段（一天 / 一周 / 一个月）
**POST** `/coach/schedule/batch`（`coach:schedule:manage`，`coachId` 取自 JWT）

> **说明**：教练端排课管理“重复添加”弹窗使用。设定“场地 + 开始/结束时间”模板后，从 `startDate` 起按本地日历日连续添加：
> - `range = day`：1 天（仅起始日）；
> - `range = week`：7 天（起始日 ~ 起始日+6，含起始日）；
> - `range = month`：30 天（起始日 ~ 起始日+29，含起始日）。
>
> **逐日校验**（与 `POST /coach/schedule` 完全一致）：不能添加已过去的时间；同一教练任意场地时间重叠冲突；同一场地任意教练时间重叠冲突；教练/场地启用；`startTime < endTime`。
> 业务校验不通过的日期**跳过**并记录原因（`skippedDetails`），其余日期正常创建（部分成功）；方法带事务，非业务异常（如数据库错误）整体回滚。
> 起始日期早于今天 → 400；今天但该时段已过 → 仅跳过今天；一次最多 30 天。

**请求体（`ScheduleBatchDTO`）**：

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| venueId | Long | 是 | 模板场地（需存在且启用） |
| startDate | String（YYYY-MM-DD） | 是 | 起始日期（≥今天） |
| startTime | String（HH:mm） | 是 | 模板开始时间 |
| endTime | String（HH:mm） | 是 | 模板结束时间（必须晚于开始时间） |
| range | String | 是 | `day` / `week` / `month` |

**返回 `data`（`ScheduleBatchResultVO`）**：

| 字段 | 类型 | 说明 |
|------|------|------|
| range / days | String / Integer | 范围与计划天数（1 / 7 / 30） |
| startDate / endDate | String | 起始日 / 结束日（含） |
| startTime / endTime | String | 模板起止时间 |
| venueId / venueName | Long / String | 模板场地 |
| requested / created / skipped | Integer | 计划数 / 实际新增数 / 跳过数 |
| createdDates | String[] | 新增成功日期（升序） |
| skippedDetails | `{date, reason}[]` | 跳过日期与原因（如“该时段与您已有的排课冲突”“该场地在该时段已被占用”“不能设置已过去的排课时间”） |

**错误**：非法 range / 起始日期早于今天 / 时间倒置 / 场地不存在或禁用 / 缺字段 → `400`；未登录 `401`；学生、管理员 → `403`（仅教练）。

**示例**（演示库：2026-12-31 起一周、20:00–22:00、演示馆）：7 天中 12-31 已被测试教练占用 → `created=6, skipped=1, skippedDetails=[{date:"2026-12-31", reason:"该场地在该时段已被占用"}]`，其余 01-01 ~ 01-06 创建成功。

**注意**：重复添加创建的排课即普通排课（启用、可被学生预约、可启停/删除/查看报名学生）；模板记忆只在前端 localStorage（`lwt-coach-schedule-template-v1`），不落库。

---

### 3.2 查看我的排课
**GET** `/coach/schedules`

> **说明**：查看教练自己设置的所有可预约时段

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| date | String | 否 | 日期筛选 |

---

### 3.2.1 查看某节排课的报名学生
**GET** `/coach/schedules/{scheduleId}/students`（`coach:schedule:view`，仅排课所属教练）

> **说明**：教练端“查看课程报名学生”组件 / 详情页专用。
> - 课程 = `coach_schedule` 的一条排课；报名记录按“教练 + 日期 + 开始时间 + 结束时间”关联（与排课 `bookedCount` 口径一致）。
> - **报名学生名单**包含 `pending`（待确认）、`confirmed`（已确认）、`leave_pending`（请假待审批）、`completed`（已完成）；**不包含** `cancelled`、`rejected`、`no_confirm`（已取消 / 已拒绝 / 教练未确认）。
> - 按 `create_time` 升序（最早报名在前；同时间按预约 ID 升序）；同一学生多条有效记录只保留最早一条。
> - 排课卡片 hover 预览取 `students` 前 5 条；`total > 5` 时前端用“…”省略，点击组件/浮层进入详情页展示全部。
> - 仅排课所属教练可查看：他人排课返回 `403 无权查看该课程的报名学生`；排课不存在返回 `404 排课不存在`；未登录 401，其他角色 403。

**返回 `data` 结构（`CoachScheduleStudentsVO`）**：

| 字段 | 类型 | 说明 |
|------|------|------|
| schedule | ScheduleVO | 课程摘要（coachName / venueName / scheduleDate / startTime / endTime / status 等）；`bookedCount` = 当前有效报名人数（pending + confirmed + leave_pending，不含已完成） |
| total | Integer | 报名学生总数（去重学生；含已完成，不含已取消/已拒绝/未确认） |
| activeCount | Integer | 当前有效报名人数（= schedule.bookedCount） |
| pendingCount / confirmedCount / leavePendingCount / completedCount | Integer | 各状态人数（去重学生口径） |
| students | CoachEnrollmentStudentVO[] | 完整报名学生名单（按报名先后排序；前 5 位用于 hover 预览） |

**`CoachEnrollmentStudentVO` 字段**：`bookingId` 预约单号、`studentId` 学生ID、`username` 账号、`nickname` 姓名、`phone` 手机号、`avatarUrl` 头像、`groupId`/`groupName` 学员分组、`remainingHours` 剩余课时、`status` 状态、`createTime` 报名时间、`confirmTime` 确认时间、`leaveReason` 请假原因、`leaveTime` 请假申请时间。不返回密码等敏感字段。

**示例（演示数据：2027-01-04 09:00-11:00 演示馆 · Coach Wang）**：`total=6`、`activeCount=6`、`pendingCount=6`；`students` 顺序为王小明、李小红、张小强、刘小芳、赵大宝、Student Chen（前 5 位为 hover 预览，第 6 位在详情页展示）。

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

### 3.8 课堂评语（课后评语撰写，2027-01-02）

> **说明**：教练在每节课后为学生写评语（“已完成课程 · 每位学生”= 一条 `booking.status=completed` 的预约）。一条已完成预约最多一条评语，可反复修改或撤回；**仅本人名下且状态为 `completed` 的预约可写**。评语会展示在学生端「课堂评语」与「上课历史」；保存/撤回不发通知、不改课时/预约/统计。
> 权限：均需 `coach:comment:manage`（教练角色）；管理员/学生/未登录不可访问。

#### 3.8.1 评语任务列表
**GET** `/coach/comments/tasks`

| 参数 | 类型 | 说明 |
|------|------|------|
| status | String | `all`（默认）/ `pending`（待写，comment=null）/ `done`（已写）；其他值 400 |
| keyword | String | 可选，匹配学生昵称或用户名（不区分大小写；≤50 字） |
| pageNum / pageSize | Integer | 默认 1 / 10；pageSize ≤100 |

**返回 `data`**：`PageHelper<CoachCommentTaskVO>`：`{bookingId, studentId, studentName, studentUsername, scheduleDate, startTime, endTime, venueId, venueName, comment: CourseCommentVO|null}`。
排序：**待写优先**，同组按上课日期/开始时间倒序、bookingId 升序；`total` 为筛选后的任务数（用于标签页计数请用 summary）。

#### 3.8.2 评语统计
**GET** `/coach/comments/summary`

**返回 `data`**：`{total, commented, pending, ratedCount, averageRating}`：
- `total`：已完成课次数（可写任务总数）；`commented`：已写评语数；`pending = total - commented`；
- `ratedCount`：有评分的评语数；`averageRating`：评分平均（保留 1 位小数；无评分时 `null`）。

#### 3.8.3 撰写 / 修改评语
**PUT** `/coach/comments`（按 `bookingId` upsert：已有评语→修改；否则新建）

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| bookingId | Long | 是 | 预约ID（仅本人名下且 `completed` 的预约） |
| content | String | 是 | 评语正文：去首尾空白后 1~500 字 |
| rating | Integer | 否 | 课堂表现评分 1~5；不传/null 表示不评分 |
| tags | String[] | 否 | 评语标签，最多 5 个、每个 ≤12 字、去重保序（前端固定提供 6 个选项：技术动作/课堂态度/课堂专注/体能耐力/进步明显/需加强） |

**返回 `data`**：`CourseCommentVO`（`id, bookingId, coachId, coachName, studentId, studentName, venueName, scheduleDate, startTime, endTime, rating, content, tags[], createTime, updateTime`）。
- 修改：`id` 不变、`createTime` 保留、`updateTime` 更新、不新增重复行；传 `rating=null`、`tags=[]` 会清空对应字段。
- 错误：内容空白/超 500、rating 越界、标签超限、缺 bookingId → 400；预约不存在 → 404；非本人名下 → 403 `无权评价该课程`；预约非 completed → 400 `仅已完成课程可撰写评语`。

#### 3.8.4 撤回评语
**DELETE** `/coach/comments/{bookingId}`（`coach:comment:manage`）

> 删除当前教练名下该预约的评语（幂等：评语不存在也返回 200）；学生端不再显示，可重新撰写。预约不存在 404；非本人名下 403 `无权撤回该评语`。

#### 3.8.5 预约列表的评语字段
`GET /coach/bookings`、`GET /student/bookings`、`GET /student/history` 的 `BookingVO` 新增只读字段（见 §6）：`commentId, commentRating, commentContent, commentTags[], commentTime`。仅当预约已完成且已有评语时非空；未写评语时为 `null`。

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

### 4.8 导出上课统计 Excel（两个导出表：上课明细 + 趋势汇总）
**GET** `/admin/report/export`

> **说明**：按当前日期筛选导出 `.xlsx`（Apache POI 生成）。统计口径与数据看板一致：仅 `completed` 预约、按 `booking.schedule_date` 过滤；场地/教练/学生总数为全量原始总数（教练/学生仅启用账号），不受日期影响。
> 2026-12-29 起看板提供**两个独立导出表**：`type=detail`（每节课明细）与 `type=summary`（趋势汇总，用于看趋势）；`type=all` 为 12-28 的完整 5-sheet 报表，保留兼容（页面不显示旧按钮）。

**权限**：`admin:report:export`（仅 `admin` 角色拥有；无权限时 `code=1006`，非 admin 角色访问 `/admin/**` 返回 `code=403`）。

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| type | String | 否 | `detail`（每节课明细）/ `summary`（趋势汇总）/ `all`（完整报表，默认）；其他值返回 `code=400`（`type 只能为 all、detail、summary`） |
| startDate | String | 否 | 开始日期（`yyyy-MM-dd`）；不传 = 不限开始 |
| endDate | String | 否 | 结束日期（`yyyy-MM-dd`）；不传 = 不限结束 |

**成功响应**：HTTP 200，`Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`；`Content-Disposition: attachment`；`Cache-Control: no-store`；`Content-Length`。

文件名（`Content-Disposition` 同时带 `filename*` UTF-8 与 ASCII fallback）：
- `type=detail`：`LWT-上课明细-{区间}-{yyyyMMdd-HHmmss}.xlsx`
- `type=summary`：`LWT-上课趋势汇总-{区间}-{yyyyMMdd-HHmmss}.xlsx`
- `type=all`：`LWT-上课统计报表-{区间}-{yyyyMMdd-HHmmss}.xlsx`
- 区间：`全部` / `2026-09-01至2026-09-30` / `2026-09-01起` / `至2026-09-30`

#### 4.8.1 `type=detail`：每节课明细（单表 `上课明细`）

| 列 | 说明 |
|---|---|
| 序号 | 1..N |
| 上课日期 | `yyyy-MM-dd`（`booking.schedule_date`） |
| 场地 | 场地名称 |
| 上课时间 | `HH:mm-HH:mm`（`start_time-end_time`；缺失时 `—` 或单边时间） |
| 学生 | 学生昵称 |
| 教练 | 教练昵称 |

- 一行 = 一名学生的一节已上课记录；同一节课多名学生 → 多行（日期/场地/时间/教练相同、学生不同）。
- 仅 `completed`；按上课日期、开始时间、预约 ID 升序；空范围输出表头 + “筛选范围内暂无已上课记录”。
- 含标题行、统计区间副标题、蓝底白字表头、冻结表头、自动筛选；文本均写字符串（不写公式）。

#### 4.8.2 `type=summary`：趋势汇总（8 个 sheet）

| 工作表 | 内容 |
|---|---|
| `趋势总览` | 统计区间、导出时间、导出人、统计口径（含补 0/环比/时长说明）；已上课总次数、上课学生数（去重）、上课教练数（去重）、使用场地数（去重）、有课天数、有课月份数、总上课时长（分钟）、日均/月均上课次数（按有课天数/月份）、单日最高、单月最高、场地/教练/学生全量总数；工作表说明与“看趋势建议” |
| `按周汇总` | 周次（ISO 周，如 `2026-W36`）、起止日期（周一~周日）、已上课次数、上课学生数、上课教练数、使用场地数、总上课时长（分钟）、累计已上课次数、环比变化、备注；自然周升序，空档周补 0；备注“该周无已上课记录” |
| `按月汇总` | 月份（`yyyy-MM`）、已上课次数、上课学生数、上课教练数、使用场地数、总上课时长（分钟）、累计已上课次数、环比变化、备注；自然月升序，区间内空档月补 0；备注“当月无已上课记录” |
| `按季汇总` | 季度（如 `2026-Q3`）、起止日期（自然季度）、已上课次数、上课学生数、上课教练数、使用场地数、总上课时长（分钟）、累计已上课次数、环比变化、备注；自然季升序，空档季补 0；备注“该季无已上课记录” |
| `按日汇总` | 日期、星期（周一…周日）、已上课次数、上课学生数、上课教练数、使用场地数、总上课时长（分钟）、累计已上课次数；按日升序，区间内空白日补 0 |
| `场地使用统计` | 序号、场地名称、位置、已上课次数、占已上课比例；含合计行 |
| `教练上课统计` | 序号、教练姓名、用户名、手机号、已上课次数、占已上课比例；含合计行 |
| `学生上课统计` | 序号、学生姓名、用户名、手机号、学员分组、剩余课时、已上课次数、占已上课比例；含合计行 |

- **补 0 规则**：日期范围由 `startDate/endDate` 决定；只给一边时另一边延伸到有记录的最晚/最早日期；都不给时取有记录的最小~最大日期。周期按自然日/自然周（周一~周日）/自然月/自然季（Q1 1-3 月、Q2 4-6 月、Q3 7-9 月、Q4 10-12 月）归属，首尾周期可能覆盖到筛选范围外的日期（只统计范围内的已上课记录）。按日跨度 >366 天仅列有课日期；按周 >104 周仅列有课周；按月 >120 个月仅列有课月；按季 >40 季仅列有课季（副标题/note 注明）。没有任何记录且未给日期 → 对应表输出表头 + 暂无提示。
- **环比**（字符串）：输出区间首个周期无上一周期基线 → `—`；上一周期 0 且本期 >0 → `新增`；上期 >0 且本期 0 → `-100.0%`；其余 `+x.x%` / `-x.x%` / `0.0%`（按周/月/季分别相对上一周/月/季）。
- **总上课时长**：每节 `start_time~end_time` 的分钟数之和（`Duration`；负数按 0）；学生/教练/场地数为去重计数；`有课天数/月份数` 指有 ≥1 节已上课的天/月数。
- 分类汇总表复用 4.6/4.7 的占比与合计口径（学生表补充学员分组/剩余课时/用户名/手机号、教练表补充用户名/手机号）。

#### 4.8.3 `type=all`（默认，兼容 12-28 版本）：完整 5-sheet 报表

| 工作表 | 内容 |
|---|---|
| `报表概览` | 标题、统计区间、导出时间/人、统计口径；已上课总次数、有记录场地/教练/学生数、全量总数；工作表说明 |
| `场地使用统计` | 序号、场地名称、位置、已上课次数、占比；合计行 |
| `教练上课统计` | 序号、教练姓名、用户名、手机号、已上课次数、占比；合计行 |
| `学生上课统计` | 序号、学生姓名、用户名、手机号、学员分组、剩余课时、已上课次数、占比；合计行 |
| `已上课明细` | 序号、上课日期、开始时间、结束时间、场地、位置、教练、学生、状态、预约ID（按日期/开始时间/预约ID 升序） |

- 表格样式：深蓝标题、蓝底白字表头、冻结表头、自动筛选、细边框、百分比格式 `0.0"%"`、合计行浅绿加粗；空范围提示。
- 日期/type 校验：`startDate > endDate` → `code=400`，`msg="开始日期不能晚于结束日期"`；非法日期 → `code=400`（`参数格式错误: startDate`）；非法 `type` → `code=400`。错误响应仍为 JSON（HTTP 200 + 统一 `Result` 约定），**前端需按 Blob 类型识别并解析为错误提示，不能当 xlsx 下载**（`exportClassReportApi` 已处理）。
- 前端：管理员数据看板筛选栏两个按钮（`v-if="hasPerms('admin:report:export')"`）：**导出上课明细**（`type=detail`）、**导出趋势汇总**（`type=summary`）；与当前“当日/本周/本月/本季/全部/日期范围”一致；下载文件名由前端按同一规则生成（`LWT-上课明细-...` / `LWT-上课趋势汇总-...`）。

**错误示例**：
```json
{ "code": 400, "msg": "开始日期不能晚于结束日期", "data": null }
```

---

### 4.9 上课趋势汇总（Web 端按周 / 按月 / 按季 选项）
**GET** `/admin/stats/trend`

> **说明**：管理员数据看板顶部“上课趋势汇总”卡片的选项按钮（**按周 / 按月 / 按季**）数据源；与 `type=summary` 导出的按周/按月/按季/按日汇总共用 `ClassTrendCalculator`，数字一致。统计口径与看板一致（仅 `completed`、按 `booking.schedule_date` 过滤）；空档周期补 0、累计、环比。

**权限**：`admin:dashboard:view`（管理员角色拥有；`@RequireRole("admin")` + `@RequirePermission`）。

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| granularity | String | 否 | `week`（自然周，周一~周日）/ `month`（自然月，默认）/ `quarter`（自然季）/ `day`（自然日；Web 不显示按钮，导出/调试兼容）；其他值 → `code=400`（`granularity 只能为 week、month、quarter、day`） |
| startDate | String | 否 | 开始日期（`yyyy-MM-dd`）；不传 = 不限开始 |
| endDate | String | 否 | 结束日期（`yyyy-MM-dd`）；不传 = 不限结束；`startDate > endDate` → `code=400` |

**响应**（`code=200` + `data`）：
```json
{
  "granularity": "month",
  "granularityLabel": "按月",
  "note": "",
  "buckets": [
    {
      "period": "2026-09",
      "startDate": "2026-09-01",
      "endDate": "2026-09-30",
      "classCount": 6,
      "studentCount": 6,
      "coachCount": 2,
      "venueCount": 1,
      "totalMinutes": 720,
      "cumulativeCount": 6,
      "change": "—"
    }
  ],
  "totalClasses": 7,
  "totalStudents": 7,
  "totalCoaches": 3,
  "totalVenues": 2,
  "totalMinutes": 2159,
  "activeBuckets": 2,
  "peakBucket": { "period": "2026-09", "classCount": 6 }
}
```

| 字段 | 说明 |
|---|---|
| granularity / granularityLabel | week/month/quarter/day 与 按周/按月/按季/按日 |
| note | 补 0 超限或暂无数据说明；正常为空字符串 |
| buckets[] | 周期桶（升序）：`period`（`2026-W36` / `2026-09` / `2026-Q3` / `2026-09-06`）、`startDate`、`endDate`（自然周期起止）、`classCount`、`studentCount`、`coachCount`、`venueCount`（去重）、`totalMinutes`、`cumulativeCount`、`change`（环比字符串） |
| totalClasses / totalStudents / totalCoaches / totalVenues / totalMinutes | 筛选范围内合计（去重人数/场地；与其它粒度一致） |
| activeBuckets | 有 ≥1 节已上课的周期数（`buckets.length` 为含补 0 的输出周期数） |
| peakBucket | 已上课次数最高的周期（并列取最早；无数据 null） |

- 补 0 上限：日 366 / 周 104 / 月 120 / 季 40 个周期；超出时仅列有上课记录的周期并在 `note` 说明。无记录且未给日期 → `buckets=[]`、`note="暂无已上课记录"`；给了日期 → 按周期补 0。
- 环比：首期 `—`；上期 0 且本期 >0 → `新增`；上期 >0 且本期 0 → `-100.0%`；其余 `±x.x%` / `0.0%`。
- Web：数据看板筛选栏下方“上课趋势汇总”卡片 → 右上 `按周 / 按月 / 按季` 按钮（`el-radio-group`）；切换只重取 `/admin/stats/trend`，不影响看板其它数据。卡片展示：合计摘要（次数/学生/教练/场地/总时长/有课周期/峰值）、ECharts 柱线图（柱=已上课次数、线=上课学生数）、明细表（周期、起止日期、次数、学生、教练、场地、总时长、累计、环比）。日期筛选变化时按当前粒度同步刷新；默认按月。
- 说明：周期按自然周/月/季；首尾周期可能超出日期筛选范围，只统计范围内的已上课记录；`type=summary` 导出始终包含按周/按月/按季/按日四张表（不随 Web 选中项变化）。

---

### 4.10 管理端上课历史（按班课排列 + 按学生/教练搜索）
**GET** `/admin/class-history`

> **说明**：管理端直接查看已上课历史，不依赖导出；把同一 `schedule_date + start_time + end_time + venue_id + coach_id` 的 `completed` 预约合并为一个“班课”（同一班课的多名学生显示在一张卡片中，保留完整名单）。仅 `completed` 口径，与看板/导出/学生端上课历史一致。

**权限**：`admin:dashboard:view`（复用看板只读权限；`@RequireRole("admin")` + `@RequirePermission`）。

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| keyword | String | 否 | 搜索学生或教练的昵称/用户名（包含匹配、不区分大小写、忽略首尾空格；最多 50 字） |
| searchType | String | 否 | `all`（默认，学生或教练）/ `student`（仅学生）/ `coach`（仅教练）；其他值 → `code=400`（`searchType 只能为 all、student、coach`） |
| startDate / endDate | String | 否 | 上课日期范围（`yyyy-MM-dd`，按 `booking.schedule_date`）；`startDate > endDate` → `code=400`（`开始日期不能晚于结束日期`） |
| pageNum | Integer | 否 | 默认 1；`<1` → `code=400`；按**班课**分页，不是按预约条数 |
| pageSize | Integer | 否 | 默认 10；最大 100；超过 → `code=400` |

**响应**：`Result<PageHelper<ClassHistoryVO>>`（`data.pageNum/pageSize/total/pages/list`）：
```json
{
  "classKey": "2026-09-06|01:00|03:00|1|7",
  "scheduleDate": "2026-09-06",
  "weekday": "周日",
  "startTime": "01:00",
  "endTime": "03:00",
  "timeRange": "01:00-03:00",
  "venueId": 1,
  "venueName": "演示馆",
  "venueLocation": "演示地址",
  "coachId": 7,
  "coachName": "黄教练",
  "coachUsername": "coach4",
  "studentCount": 4,
  "durationMinutes": 120,
  "matchedStudentCount": 1,
  "coachMatched": false,
  "students": [
    { "studentId": 9, "studentName": "王小明", "username": "student3", "matched": true },
    { "studentId": 10, "studentName": "李小红", "username": "student4", "matched": false }
  ]
}
```

- **分组/排序**：`schedule_date DESC, start_time DESC, end_time DESC, venue_id, coach_id`；班课内学生按预约 ID 顺序去重；`students` 始终是整班完整名单。
- **搜索**：关键词对班课内任一学生（昵称/用户名）或教练（昵称/用户名）匹配；`searchType` 可限定仅学生/仅教练；命中的学生带 `matched=true`，教练命中 `coachMatched=true`；`matchedStudentCount` 为该班课命中学生数。未搜索时 `matched=false`、`coachMatched=false`。
- `weekday` 周一~周日；`timeRange` 为 `HH:mm-HH:mm`（缺失时单边或 `—`）；`durationMinutes` 按 `start_time~end_time` 计算（负数/缺失为 0）。
- Web：管理端菜单 **上课历史**（`/admin/class-history`）→ 筛选栏（搜索输入、范围 select、上课日期 range、查询/重置）+ 班课卡片列表（日期/星期、时间段/时长、场地/位置、`N 人班`、教练行、学生胶囊）+ 分页（10/20/50）。支持回车/清空输入查询；点击学生/教练名字可直接按该学生/教练搜索；搜索时整班名单保留、命中高亮。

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
| commentId | Long | 评语ID（仅已完成且已写评语时非空） |
| commentRating | Integer | 课堂表现评分 1~5（可空） |
| commentContent | String | 教练评语正文 |
| commentTags | String[] | 评语标签列表（如 `["技术动作","进步明显"]`） |
| commentTime | String | 评语最近更新时间（`updateTime`；无评语为 null） |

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
| WS 会话集合 | `user_ws_sessions:{userId}`（Redis Set）：每个 WebSocket CONNECT 写入 sessionId |
| 自动清除 | 仅当最后一个 WS 会话断开（Set 为空）时才删除 `user_online:{userId}` |
| 兜底策略 | 即使未调 `offline`，24h 后 TTL 到期自动清除 |
| 推送策略 | 所有通知始终推送并落库，**不依赖在线标记**；离线用户仍可在通知中心看到落库记录；`isUserOnline` 死代码已移除 |
| 多标签页 | 2 个标签页 / 2 个 WS 会话时关 1 个仍在线；关最后一个才离线；`/user/offline`、`/auth/logout` 清空全部会话 |

---

## 11. 通知中心

所有接口需要登录，只操作当前登录用户自己的通知：

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/notifications?limit=` | 通知列表（按 `createTime`、`id` 倒序；`limit` 默认 100、最大 200） |
| GET | `/notifications/page?pageNum=&pageSize=` | **Phase A：通知分页**（`PageHelper`，默认 10，`pageSize≤100`） |
| GET | `/notifications/unread-count` | **Phase A：未读数**（`data` 为数字） |
| PUT | `/notifications/read/{id}` | 单条标为已读；非本人通知返回 403 |
| PUT | `/notifications/read-all` | 本人全部标为已读（单条 UPDATE，无 body；重复调用幂等） |
| DELETE | `/notifications` | 清空本人全部通知 |

通知对象字段：`id, userId, type, title, content, bookingId, isRead(0/1), createTime`。
管理员会收到 `BOOKING_NEW`、`LEAVE_NEW`、`LEAVE_AUTO_APPROVED` 类型的通知（新预约 / 当天请假申请 / 提前请假）。

## 12. 错误码补充

- `401`：未登录，或 token 无效/过期/已登出（**统一返回 401**；旧码 `1004`、`1005` 仅保留兼容）。
- `403`：角色不匹配（`@RequireRole`）或无权操作他人资源。
- `1006`：已登录但缺少所需权限码（`@RequirePermission` / 静态角色权限）。
- `1001` 用户不存在（其他业务查询使用）、`1002` 用户名已存在、`1003` **登录失败统一**为“用户名或密码错误”（用户不存在也是 1003）。
- `429`：登录失败次数过多，账号短时锁定。
- `400`：参数校验失败/业务参数非法（中文消息）；`405`：请求方法不支持。
- 登录密码采用 BCrypt；旧 MD5 仅在兼容期内可登录并在成功后自动升级。
- 业务异常通常 HTTP 状态仍为 200，请以响应体 `code` 为准。
- 静态资源 `/uploads/**` 不存在时返回 HTTP 404。

## 13. 时段班课（学员分组 / 时段模板 / 意向报名 / 成班分配）

> 2026-12-28 从 Downloads 重构版 M12 移植；沿用老项目的用户名/密码 JWT、`Result{code,msg,data}`、`PageHelper{pageNum,pageSize,total,pages,list}` 包装与本地时间（Asia/Shanghai，`LocalDate` / `LocalTime` / `LocalDateTime` 的 ISO 字符串）。管理端要求 `admin`，学生端要求 `student`。写接口的并发控制使用 `version` 字段（更新时必传；不一致返回 `code=409`，请刷新重试）。新增通知类型会以 `title/content` 展示，WS 消息同时带 `message`。

### 13.1 管理端（`/admin/slotclass`）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/groups?pageNum=&pageSize=` | 学员分组分页 |
| POST | `/groups` | 新增分组，body `{name, description?, status:"ACTIVE"\|"DISABLED"}` |
| PUT | `/groups/{groupId}` | 修改分组，body 同上 + `version`（改名/改状态） |
| DELETE | `/groups/{groupId}` | 删除分组（有学员/历史报名或班课记录时拒绝，请改为停用） |
| GET | `/students?pageNum=&pageSize=&keyword=&groupId=&ungrouped=` | 学员+当前分组（用于分组分配） |
| PUT | `/students/{studentId}/group` | 学员归组，body `{groupId}`；`groupId:null` 表示取消分组 |
| GET | `/templates?pageNum=&pageSize=&status=` | 时段模板分页（含 `days`） |
| POST | `/templates` | 创建模板，body `{title,venueId,recurrence:"ONCE"\|"WEEKLY",activeFrom?,activeUntil?,signupCutoffHours,minGroupSize,days:[{dayOfWeek?,occurrenceDate?,startTime:"HH:mm:ss",endTime:"HH:mm:ss"}]}`；WEEKLY 填 `dayOfWeek`(1=周一..7=周日)+生效日期，ONCE 填 `occurrenceDate`；创建后立即展开/生成时段 |
| PUT | `/templates/{id}` | 修改模板（body 同创建 + `status` + `version`）；重复类型不可改；ONCE 已有报名时不可改 |
| POST | `/templates/{id}/disable` | 停用模板，body `{version}`；不再展开新实例，已有实例保留 |
| POST | `/templates/{id}/cancel-instances` | 批量取消该模板下 OPEN/CLOSED 未结算时段，返回 `{cancelled}` |
| POST | `/templates/expand` | 手工触发展开每周模板（未来 14 天），返回 `{created}` |
| GET | `/time-slots?pageNum=&pageSize=&templateId=&status=&dateFrom=&dateTo=` | 时段实例分页，含 `signupCount` |
| POST | `/time-slots/{id}/cancel` | 取消 OPEN/CLOSED 时段，body `{version}`；REGISTERED 报名置为 CANCELLED 并通知 |
| GET | `/classes?pageNum=&pageSize=&status=&timeSlotId=` | 成班列表（`FORMED` 待分配 / `ASSIGNED` 已成课 / `BLOCKED` 分配失败 / `DISMISSED` 已解散），每项带 `members` 成员清单 |
| POST | `/classes/{id}/assign` | 分配教练，body `{coachId,version}`；校验教练/场地冲突后为可入班成员生成 confirmed 预约并扣 1 课时；无人可入班则置 `BLOCKED`，返回班级视图 |
| POST | `/classes/{id}/dismiss` | 解散 `FORMED/BLOCKED` 班级，body `{reason?,version}`；相关报名 VOIDED 并通知 |
| GET | `/signups?pageNum=&pageSize=&status=&classId=&timeSlotId=` | 管理端报名/待处理查询 |
| POST | `/signups/{signupId}/retry` | 补录 `EXCLUDED` 学员，body `{version}`；仅已成课班级、课时充足、无时间冲突、课程未开始时允许；扣 1 课时并写 confirmed 预约 |
| DELETE | `/signups/{signupId}` | 退报 `EXCLUDED` 报名（状态改 CANCELLED，不扣课时） |

主要返回对象字段：

- 模板 `TemplateView`：`id,title,venueId,venueName,recurrence,activeFrom,activeUntil,signupCutoffHours,minGroupSize,status,days[{dayOfWeek,occurrenceDate,startTime,endTime}],version,createTime,updateTime`
- 时段实例 `TimeSlotView`：`id,templateId,title,venueId,venueName,scheduleDate,startTime,endTime,signupDeadline,minGroupSize,status,signupCount,groupSignupCount,version,createTime`
- 成班 `SlotClassView`：`id,timeSlotId,timeSlotTitle,groupId,groupName,venueId,venueName,scheduleDate,startTime,endTime,coachId,coachName,coachScheduleId,memberCount,status,version,members[{signupId,studentId,studentName,groupId,groupName,remainingHours,excludedReason,status,version}]`
- 报名 `SlotSignupView`：`id,timeSlotId,timeSlotTitle,venueId,venueName,scheduleDate,startTime,endTime,studentId,studentName,groupId,groupName,classId,classStatus,coachScheduleId,coachId,coachName,excludedReason,status,version,createTime`

### 13.2 学生端（`/student`）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/slotclass/profile` | 我的分组：`{groupId,groupName,grouped}`；未分组不能报名 |
| GET | `/time-slots` | 当前可报名时段（`OPEN` 且未过 `signupDeadline`），含 `signupCount` 与本人组 `groupSignupCount` |
| POST | `/time-slots/{timeSlotId}/signup` | 意向报名；报名时快照当前分组；不占名额、不扣课时；重复报名/未分组/已截止会被拒绝；结算前取消后仍在窗口内可重新报名（复用原记录并刷新分组快照） |
| GET | `/signups?pageNum=&pageSize=&status=` | 我的报名分页 |
| POST | `/signups/{signupId}/cancel` | 取消报名，body `{version}`；仅 `REGISTERED` 可取消；若已结算进班（`classId` 非空且班级 `FORMED`），班级人数减 1，人数归零自动 `DISMISSED`；分配成课后（`CONVERTED`）走既有预约/请假规则 |

### 13.3 状态、任务与通知

- 时段：`OPEN → SETTLED`（到期结算），`OPEN/CLOSED → CANCELLED`。
- 报名：`REGISTERED`（已报名/已入临时班待分配）→ `CANCELLED`（学生/管理员取消）｜`VOIDED`（未达最低开班人数或班级解散）｜`CONVERTED`（已成课）｜`EXCLUDED`（课时不足/时间冲突待补录，原因见 `excluded_reason`）；`EXCLUDED → CONVERTED`（补录）。
- 定时任务：每 60s 扫描 `OPEN AND signup_deadline <= now` 的时段并按分组结算（人数 ≥ `minGroupSize` 生成 `FORMED` 班；否则报名 `VOIDED` 并通知）；启动 20s 后先跑一次，之后每小时滚动展开未来 14 天每周模板（创建/修改模板时也立即展开）。到期结算的 `minGroupSize` 以时段实例快照为准。
- 通知类型：`SLOT_CLASS_FORMED`、`SLOT_VOIDED`、`SLOT_CANCELLED`、`CLASS_CONFIRMED`、`CLASS_CREDIT_SHORT`（含冲突等未入班原因）、`CLASS_ASSIGNED_TO_COACH`、`SLOT_CLASS_BLOCKED`（给管理员）。
- 适配差异：老项目没有 PRIVATE/GROUP 课程容量/修订表，分配成课写 `coach_schedule(status=1)` + `booking(status='confirmed',confirm_time=now)` 并原子扣 `sys_user.remaining_hours` 1；因此不再限制“1 人班不能补录”，任何已分配班均可对 `EXCLUDED` 学员补录（仍受时间冲突、余额、开课时间校验）。学生时间冲突检查与老预约一致：同一天 `pending/confirmed/leave_pending` 预约区间重叠即冲突；教练/场地冲突检查针对 `coach_schedule.status=1` 的重叠排课（端点相接不算冲突）。
- 已有库升级：`sql/migration_slot_class.sql` 可重复执行；新库初始化直接使用 `sql/schema.sql`。小程序“时段班课”页面：`pages/slots/slots`（学生端“我的预约”页入口卡片和“我的”菜单进入）。

## 14. Phase A：静态角色权限与头像存储（2026-12-28）

### 14.1 权限码（静态角色映射，`PermissionCatalog`）

| 角色 | permissions |
|---|---|
| 通用（三角色） | `notification:view`、`profile:view`、`profile:edit`、`avatar:upload` |
| student | `student:schedule:view`、`student:coach:view`、`student:booking:view`、`student:booking:create`、`student:booking:cancel`、`student:booking:leave` |
| coach | `coach:venue:view`、`coach:schedule:view`、`coach:schedule:manage`、`coach:booking:view`、`coach:booking:confirm`、`coach:booking:reject`、`coach:leave:handle` |
| admin | `admin:dashboard:view`、`admin:report:export`、`admin:venue:view`、`admin:venue:manage`、`admin:user:view`、`admin:user:manage`、`admin:recharge`、`admin:notification:view` |

- 后端：用户对象（`/auth/info`、`/auth/login` data）返回 `permissions`；Controller 使用 `@RequirePermission("码")` 校验（无权限 `code=1006`）。角色仍由 `@RequireRole` 粗粒度控制；若要按用户动态配置权限，后续把 `PermissionCatalog` 改为数据库 RBAC 查询。
- 前端：`hasPerms(code)` 读取登录后写入 `user-info` 的 `permissions`；数组按“全部满足”（`every`）判断；`v-perms`/`<Perms>` 组件生效；关键操作按钮按权限显示。

### 14.2 头像上传

`POST /user/avatar`（`Content-Type: multipart/form-data`，字段 `file`）：

- 校验：文件 ≤ `app.avatar.max-size-kb`（默认 2048KB=2MB）；文件头魔数仅允许 JPG/PNG/WebP；不信任文件名/MIME。
- 存储：
  - `AVATAR_STORAGE=oss`：阿里云 OSS（需 `OSS_ENDPOINT`、`OSS_BUCKET`、`OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET`，可选 `OSS_PUBLIC_BASE_URL`；缺配置启动失败）；
  - `AVATAR_STORAGE=auto`（默认）：OSS 四项配置齐全 → OSS，否则本地 `uploads/`（`AVATAR_LOCAL_DIR`，公开前缀 `AVATAR_PUBLIC_BASE_URL=/uploads`）；
  - `AVATAR_STORAGE=local`：强制本地。
- 返回 `data` 为头像 URL；同时写入 `sys_user.avatar_url`；`/auth/info` 返回 `avatarUrl`；替换/删除时删除旧对象。
- 本地静态：`GET /uploads/avatars/{userId}/{uuid}.{ext}` 公开访问（JWT 白名单排除）；不存在返回 HTTP 404。
- 数据库迁移：`sql/schema.sql` 已含 `avatar_url`；老库执行 `sql/migration_phase_a_20261228.sql`（可重复执行）。

### 14.3 相关配置（application.yml / 环境变量）

| 变量 | 默认 | 说明 |
|---|---|---|
| `AVATAR_STORAGE` | `auto` | auto / oss / local |
| `AVATAR_MAX_SIZE_KB` | `2048` | 头像大小上限（KB） |
| `AVATAR_LOCAL_DIR` | `uploads` | 本地存储目录（gitignore） |
| `AVATAR_PUBLIC_BASE_URL` | `/uploads` | 本地公开 URL 前缀 |
| `OSS_ENDPOINT` | 空 | 如 `https://oss-cn-guangzhou.aliyuncs.com` |
| `OSS_BUCKET` | 空 | Bucket 名（建议公共读或配 CDN） |
| `OSS_ACCESS_KEY_ID` / `OSS_ACCESS_KEY_SECRET` | 空 | 仅环境变量，不提交仓库 |
| `OSS_PUBLIC_BASE_URL` | 空 | 自定义 CDN 域名；留空为 `https://{bucket}.{endpoint-host}` |
