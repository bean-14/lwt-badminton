# LWT 微信小程序审查报告

- 审查对象：`C:\Users\Lenovo\Desktop\lwt-badminton-wechat`（原生微信小程序）
- 对照基准：`C:\Users\Lenovo\Desktop\lwt`（后端 lwt 仓库，含 `API.md`/`README.md`/`TODO.md`/`sql`）
- 审查方式：逐文件静态阅读（全部 JS、WXML、页面 JSON、`project*.json`、`request.js`/`websocket.js`/`util.js`），对照全部 Controller、Service 实现、拦截器、WebSocket/STOMP 配置、实体/VO、MyBatis XML、SQL 与文档。
- 已做的只读验证：对小程序 11 个 `.js` 执行 `node --check`，全部通过；未启动任何服务、未改任何源码、未执行 git。
- 行号说明：均为 UTF-8 文件的实际行号（`read`/编辑器口径）。下文：小程序文件默认相对 `lwt-badminton-wechat/`，后端文件默认相对 `lwt/`（Java 文件省略包路径，如 `AdminController.java` = `lwt-server/src/main/java/edu/scau/mis/lwt/controller/AdminController.java`）。
- 标记约定：**[确认]** = 代码可直接证明；**[高概率]** = 有明确平台/契约依据但未实机验证；**[疑似]** = 需联调确认；**【已知】** = `TODO.md` 已列，不计为新发现。
- 本次未在微信开发者工具/真机上运行，凡涉及平台行为、时序或实际 JSON 序列化的结论见第 6 节。

---

## 1. 总览

**一句话结论**：小程序页面骨架、多数接口 URL/方法/字段与后端基本对齐，WebSocket 端点/认证/频道也与后端一致；但存在 3 个会直接卡死主流程的 P0（教练无法新增排课、管理员新增用户无法登录、真机 BASE_URL 为 localhost），另有 8 个 P1（token 过期无法自愈、预约按钮被误禁用、统计日期筛选失效、看板口径错误等），当前状态**不能直接用于真机验收/答辩演示**。

**新发现问题数量**：**25 条** —— **P0 × 3**、**P1 × 8**、**P2 × 14**。
另有：已知 TODO 项 7 类（第 4 节，不计入上述数字）；跨端/后端根因问题 9 条（第 3.4 节，不计入上述数字，供 lead 归并）。

**已排除/核对通过的部分（要点）**：
- HTTP 方法、路径、请求体字段、角色注解与小程序调用基本一致（除第 2 节标 ❌/⚠️ 的项）；Result `{code,msg,data}` 解包与 `PageHelper.list` 解包在代码上匹配。
- `Authorization: Bearer <token>` 请求头正确。
- WebSocket：`/ws-native` 端点、STOMP CONNECT 的 `Authorization: Bearer` 原生 header、`/topic/coach/{id}` 与 `/topic/student/{id}` 订阅、6 种消息 `type` 均与后端一致。
- 状态枚举：学生/教练 `statusMap` 覆盖后端全部 7 种状态（旧 `leave` 未列，但后端已不使用）；学生端取消/请假按钮的显示条件与后端状态机一致。
- 所有 WXML 事件处理函数在对应 Page JS 中存在；所有页面组件/图片引用路径存在；`app.json` 已注册页面均存在。

**功能覆盖概览**

| 角色 | 入口/页面 | 可用能力 | 不可用/明显缺陷 |
|---|---|---|---|
| 学生 | `pages/login`、`pages/register`、`pages/index/index`（预约 / 我的预约 / 通知 / 我的 4 个自绘 Tab）、`pages/history/history` | 登录注册、按日期/教练浏览时段、预约、按日期看预约、取消待确认、已确认请假、通知已读/清空、剩余课时、改昵称、退出、上课历史 | 预约按钮存在被整体禁用风险（P1-2）；同时间多教练误判已预约（P1-3）；历史页日期徽标疑似空白（P2-2）；冷启动需重新登录（P1-5）；分页只取 10 条（已知） |
| 教练 | 登录后 `pages/coach/coach`（排课 / 预约 / 通知 / 我的 4 个自绘 Tab） | 排课列表、启停、删除、预约列表、接收/拒绝、请假审批、通知、改昵称、退出 | **新增排课完全不可用（P0-1，场地下拉永远为空）**；刷新按钮在预约 Tab 调错接口（P2-9）；WS 断线不恢复（P1-6） |
| 管理员 | 登录后 `pages/admin/admin`（看板 / 场地 / 用户 / 统计 / 通知 / 我的 6 个自绘 Tab） | 看板展示、场地增改删、教练/学生列表、课时充值、统计列表、改昵称、退出 | **新增用户无法登录（P0-2）**；统计日期筛选失效（P1-4）；看板数量口径错误（P1-8）；通知 Tab 永远为空（P1-7）；看板柱宽比例失真（P2-10） |

> 页面结构：`app.json:2-9` 只有 6 个页面，**没有 `tabBar` 配置**，底部导航全部是各页自绘的 `bottom-tab`；`pages/logs/logs` 存在但未注册（死代码）。`pages/login/login` 是app 首个页面。

---

## 2. API 调用清单

### 2.1 HTTP 接口

> “期望响应字段”= 小程序实际读取/展示的字段；“后端实际契约”= Controller/Service/VO 与 `API.md`。`PageHelper` 结构为 `{pageNum,pageSize,total,pages,list}`（`PageHelper.java:11-14`），`request.js:25-30` 会自动把 `data.list` 解包成数组并丢弃 `total/pages`。

| # | 文件:行 | 方法 + URL | 参数 / body | 期望响应字段 | 后端实际契约（位置） | 一致性 |
|---|---|---|---|---|---|---|
| 1 | `pages/login/login.js:18-24` | POST `/auth/login` | body `{username,password}`，`isAuth:false` | `token`、`userId`、`userType` | `AuthController.java:42-52`；`SysUserServiceImpl.java:37-55` 返回 `Map.of(token,userId,userType)` | ✅ 一致 |
| 2 | `pages/register/register.js:19-23` | POST `/auth/register` | body `{username,password,nickname,phone,userType:'student'}` | 仅 `code=200` | `AuthController.java:59-63`；`RegisterDTO.java:17-37`；`SysUserServiceImpl.java:58-74` | ✅ 字段一致（后端不限制 userType 值，见 3.4） |
| 3 | `index.js:57,74`；`coach.js:60`；`admin.js:81` | PUT `/notifications/read-all` | 无业务参数（`request` 默认 `data={}`，实际会带 `{}` body） | `code=200` | `NotificationController.java:31-39`，`@RequestBody(required=false) Map` 可为空；按登录用户批量置已读 | ✅ 一致（空 body 可接受） |
| 4 | `index.js:85,236`；`coach.js:61,67`；`admin.js:82,88` | GET `/notifications` | 无 | 列表元素：`isRead`（`!n.isRead` 判未读）、`type`、`title`、`content`、`time` | `NotificationController.java:20-23` 返回 `List<Notification>`；`Notification.java:13-25` 字段为 `id,userId,type,title,content,bookingId,isRead,createTime`（**无 `time`**）；`NotificationServiceImpl.java:135-140` 按 `createTime` 倒序 | ⚠️ 部分不一致：`time` 不存在（P2-1）；admin 永远为空（P1-7） |
| 5 | `index.js:247`；`coach.js:245`；`admin.js:99` | DELETE `/notifications` | 无 | `code=200` | `NotificationController.java:41-45`；`NotificationServiceImpl.java:150-155` 按 userId 删除 | ✅ 一致 |
| 6 | `index.js:92` | GET `/student/coaches` | 无 | `id`、`nickname` 等 | `StudentController.java:137-140`；`SysUserServiceImpl.java:108-113` 返回 `List<SysUser>` | ✅ 结构一致（响应含 `password` 哈希，见 3.4） |
| 7 | `index.js:104` | GET `/student/schedules` | query `date=yyyy-MM-dd`，可选 `coachId` | `id,coachId,coachName,venueId,venueName,scheduleDate,startTime,endTime,bookedCount,status` | `StudentController.java:45-52`；`CoachScheduleServiceImpl.java:116-133` 返回 `PageHelper<ScheduleVO>`；`ScheduleVO.java` 字段吻合 | ⚠️ 结构一致；默认 `pageSize=10`，无分页（【已知】，见第 4 节） |
| 8 | `index.js:113` | GET `/student/bookings` | query `date` | 用 `status,scheduleDate,startTime,endTime` 匹配时段 | `StudentController.java:83-90`；`BookingServiceImpl.java:448-458` 返回 `PageHelper<BookingVO>` | ✅ 一致（`pageSize=10`；用于映射的键缺 coachId，见 P1-3） |
| 9 | `index.js:165-167` | POST `/student/book/{scheduleId}` | 无 body | 只判断成功；忽略返回的 `bookingId` | `StudentController.java:71-75`，`Result.ok("预约请求已提交", bookingId)` | ✅ 一致 |
| 10 | `index.js:180-182` | GET `/student/bookings` | query `date` | `id,coachName,venueName,scheduleDate,startTime,endTime,status,leaveReason` | 同 #8；`BookingVO` 字段齐全 | ✅ 一致（`pageSize=10`） |
| 11 | `index.js:200-203` | POST `/student/cancel/{id}` | 无 body | `code=200` | `StudentController.java:112-116`；`BookingServiceImpl.java:247-261` | ✅ 一致（UI 仅对 `pending` 显示，安全） |
| 12 | `index.js:221-223` | POST `/student/leave/{id}?reason=...` | query `reason`（`encodeURIComponent`） | `code=200` | `StudentController.java:125-131`；`BookingServiceImpl.java:265-301` | ✅ 一致 |
| 13 | `index.js:259` | GET `/student/info` | 无 | `nickname,phone,remainingHours` | `StudentController.java:147-150`；`SysUserServiceImpl.java:77-84`（置空 password） | ✅ 一致 |
| 14 | `index.js:278`；`coach.js:268`；`admin.js:312` | POST `/auth/profile?nickname=...` | query `nickname`；body `{}` | `code=200` | `AuthController.java:82-96`（`@RequestParam`，无需 body） | ✅ 一致 |
| 15 | `coach.js:52`；`admin.js:109` | GET `/auth/info` | 无 | `nickname,username`（教练端另读 `remainingHours`） | `AuthController.java:70-73`；`SysUserServiceImpl.java:77-84`；`WebMvcConfig.java:20` 仅排除 login/register，**该接口需要 JWT** | ✅ 一致（前端带 token） |
| 16 | `coach.js:73` | GET `/admin/venues` | 无 | 数组 `{id,name}` | `AdminController.java:38-39` 类级 `@RequireRole("admin")`，`58-64` 仅管理员；仓库无其他 venue 查询接口 | ❌ **403 Forbidden → P0-1** |
| 17 | `coach.js:80` | GET `/coach/schedules` | query `date` | `id,startTime,endTime,venueName,status,bookedCount` | `CoachController.java:54-61`；`CoachScheduleServiceImpl.java:136-147` 返回 `PageHelper<ScheduleVO>` | ✅ 一致（`pageSize=10`） |
| 18 | `coach.js:87` | GET `/coach/bookings` | query `date` | `id,studentName,scheduleDate,startTime,endTime,venueName,status,leaveReason` | `CoachController.java:96-103`；`BookingServiceImpl.java:461-471` | ✅ 一致（`pageSize=10`） |
| 19 | `coach.js:135-144` | POST `/coach/schedule` | body `{coachId,scheduleDate,startTime,endTime,venueId}` | `code=200` | `CoachController.java:40-46` 用 JWT 的 coachId 覆盖 body；`ScheduleDTO.java:17-39` 字段吻合；`CoachScheduleServiceImpl.java:45-67` | ✅ 字段一致（因 P0-1 实际无法到达） |
| 20 | `coach.js:157-159` | PUT `/coach/schedule/{id}/toggle?enable=true/false` | query `enable`；body `{}` | `code=200` | `CoachController.java:81-88`；`CoachScheduleServiceImpl.java:176-205` | ✅ 一致（`id` 依赖 dataset 数值类型，见第 6 节） |
| 21 | `coach.js:173-175` | DELETE `/coach/schedule/{id}` | 无 | `code=200` | `CoachController.java:68-72`；`CoachScheduleServiceImpl.java:154-169`（无归属校验=【已知】TODO:117） | ✅ 一致（后端越权缺口见 3.4） |
| 22 | `coach.js:193` | POST `/coach/confirm/{id}` | 无 body | `code=200` | `CoachController.java:111-115`；`BookingServiceImpl.java:156-211` | ✅ 一致 |
| 23 | `coach.js:209` | POST `/coach/reject/{id}` | 无 body | `code=200` | `CoachController.java:123-127`；`BookingServiceImpl.java:215-243` | ✅ 一致 |
| 24 | `coach.js:227-229` | POST `/coach/handle-leave/{id}?action=approve/reject` | query `action` | `code=200` | `CoachController.java:136-142`；`BookingServiceImpl.java:305-343` | ✅ 一致 |
| 25 | `admin.js:117` | GET `/admin/dashboard` | 无（后端支持 `startDate/endDate` 未传=全量） | `totalBookings`、`venueStats`(Map 名称→次数)、`coachStats`(Map) | `AdminController.java:157-201`，返回 `{totalBookings,venueStats,coachStats}` | ⚠️ 结构一致；口径/排序问题 P1-8、P2-10 |
| 26 | `admin.js:198,205` | GET `/admin/coaches` | 无 | 数组 `SysUser`（`id,nickname,username,phone`） | `AdminController.java:104-112` 返回 `PageHelper<SysUser>` | ✅ 一致（`pageSize=10` 截断；含 password） |
| 27 | `admin.js:200,206` | GET `/admin/students` | 无 | 数组 `SysUser`（另读 `remainingHours`） | `AdminController.java:118-126` 返回 `PageHelper<SysUser>` | ✅ 一致（`pageSize=10` 截断；含 password） |
| 28 | `admin.js:232` | POST `/admin/user` | body `addUserForm = {username,password,nickname,phone,userType}` | `code=200` | `AdminController.java:133-137` 直接 `sysUserService.save(user)`；登录 `SysUserServiceImpl.java:46-49` 按 MD5 比较；仅 `register` 在 `:67` 做 MD5 | ❌ **新用户密码明文入库 → 无法登录（P0-2）** |
| 29 | `admin.js:260-263` | POST `/admin/recharge` | body `{userId,hours}` | `code=200` | `AdminController.java:144-148`；`RechargeDTO.java:17-22`；`SysUserServiceImpl.java:88-105` | ✅ 一致 |
| 30 | `admin.js:287` | GET `/admin/stats/venue` | query `start`、`end`（应 `startDate`/`endDate`） | `venueName,usageCount` | `AdminController.java:209-213` 接收 `startDate/endDate`；`BookingMapper.xml:6-19`；`API.md:490-493` | ❌ 参数名不匹配 → 过滤失效（P1-4） |
| 31 | `admin.js:288` | GET `/admin/stats/coach` | query `start`、`end` | `coachName,classCount` | `AdminController.java:222-226`；`BookingMapper.xml:22-35`；`API.md:527-530` | ❌ 同上 |
| 32 | `admin.js:289` | GET `/admin/stats/student` | query `start`、`end` | `studentName,classCount` | `AdminController.java:235-239`；`BookingMapper.xml:38-51`；`API.md:564-567` | ❌ 同上 |
| 33 | `history.js:16` | GET `/student/history` | 无 | `id,coachName,venueName,scheduleDate,startTime,endTime` | `StudentController.java:97-102`；`BookingServiceImpl.java:474-481` 返回 `PageHelper<BookingVO>` | ⚠️ 结构一致；`pageSize=10`；**分页重载没有 ORDER BY**（`API.md:218` 声称按时间倒序）；WXML `split` 见 P2-2 |
| 34 | `admin.js:131` | GET `/admin/venues` | 无 | 数组 `{id,name,location,status}` | `AdminController.java:58-64`，`PageHelper<Venue>` | ✅ 一致（`pageSize=10` 截断） |
| 35 | —（全项目无调用） | — | — | — | `POST /user/online`、`POST /user/offline`（`UserController.java:39-58`）、`PUT /notifications/read/{id}`（`NotificationController.java:25-29`）均**未被小程序调用** | ⚠️ 见 P2-13，`read/{id}` 未用无影响 |

**补充**：
- 所有 `POST/PUT` 请求的 `Content-Type` 未显式设置，`wx.request` 对对象 `data` 默认 `application/json`，与 `@RequestBody` 匹配；`POST /student/leave`、`POST /student/book`、`/coach/confirm` 等无 `@RequestBody` 的接口即使带 `{}` body 也不影响 `@RequestParam`/`@PathVariable`。
- 所有 GET 的查询参数会由 `wx.request` 拼到 URL；`request.js` 的 `data` 默认 `{}` 不会产生脏参数。
- 后端实际响应全部为 HTTP 200 + `Result.code`（`GlobalExceptionHandler.java:12-22` 无 `@ResponseStatus`），前端按 `res.data.code` 判断，方向正确。

### 2.2 WebSocket / STOMP 契约

| 项 | 小程序（`utils/websocket.js`） | 后端 | 结论 |
|---|---|---|---|
| 连接地址 | `BASE_URL.replace(/^http/,'ws') + '/ws-native'`（61-62）；`wx.connectSocket` 原生 WS，无 SockJS | `WebSocketConfig.java:66-67` 注册 `/ws-native` 原生端点；`/ws` 才带 SockJS（63-65） | ✅ 一致；`https` 时替换为 `wss` 正确 |
| CONNECT 认证 | `Authorization:Bearer <token>` 原生 header；`accept-version:1.2`、`host:localhost`（69-70） | `JwtChannelInterceptor.java:25-37` 读 `Authorization` native header，要求 `Bearer ` 前缀后解析 JWT，失败回 ERROR | ✅ 一致（仅 CONNECT 校验） |
| 订阅频道 | 教练 `/topic/coach/{userId}`；学生 `/topic/student/{userId}`；`userId` 来自 storage（158-200） | `NotificationServiceImpl.java:68,81,93,105,117,129` 向同名频道推送 | ✅ 一致；**admin 无订阅分支（P1-7）** |
| 消息类型/字段 | 6 种：`BOOKING_NEW/BOOKING_CONFIRMED/BOOKING_REJECTED/LEAVE_NEW/LEAVE_APPROVED/LEAVE_REJECTED`；读 `studentName`、`coachName`、`type`（164-181） | `NotificationServiceImpl.java:62-132` 生成同名 type；`studentName` 用于 NEW/LEAVE_NEW，`coachName` 用于 CONFIRMED | ✅ 一致 |
| 帧解析/分发 | 按 `\n` 拆帧、`\0` 分隔、按 `destination` 找回调；iOS 补 `\0`（73-83,103-124） | Spring STOMP 帧以 `\n` + `\0` 结束 | ✅ 基本一致；**未处理 `ERROR` 帧**（见 P1-6） |
| 心跳 | 每 10s 向服务端发 `\n`（108-110）；无服务端心跳超时判定 | simple broker；`CONNECTED` 的 `heart-beat` 头被客户端忽略 | ⚠️ 需实测（第 6 节） |
| 重连 | 仅 `onClose` 后固定 5s、最多 5 次；计数不重置、回前台不重连（8,87-98) | — | ⚠️ P1-6 |
| 在线状态 | 从不调用 `/user/online`、`/user/offline` | 登录写在线（`AuthController.java:46-50`），WS 断开清在线（`WebSocketEventListener.java:32-38`）；推送代码**未调用** `isUserOnline` | ⚠️ 与 `API.md:760-776` 不符，当前无功能影响（P2-13、3.4） |

---

## 3. 发现的问题

### 3.1 P0（必坏 / 越权 / 数据错误）

#### P0-1 教练端“新增排课”完全不可用：场地下拉永远为空（403）
- **现象**：教练登录后进入“排课”页，页面加载时会弹一次 `Forbidden`；点“+ 新增排课”，场地选择器没有任何选项，选定时间后提交只会提示“请填写完整信息”。
- **证据**：
  - `pages/coach/coach.js:39`（onLoad 调 `loadVenues`）、`72-76`（`GET /admin/venues`）、`118-122`（场地选择依赖 `this.data.venues`）、`126`（`!formVenueId` 直接 return）、`135-144`（提交）；
  - `pages/coach/coach.wxml:43-49`（场地 picker `range="{{venues}}"`）；
  - `AdminController.java:38-39`（类级 `@RequireRole("admin")`）、`58-64`（`/admin/venues` 仅管理员）；
  - `JwtInterceptor.java:43-52`（角色不匹配抛 `FORBIDDEN`）；`ErrorCode.java:14`（403）；`GlobalExceptionHandler.java:12-16`（HTTP 200 + `code:403,msg:"Forbidden"`）；`request.js:32`（默认 `showToast`，所以教练页会看到英文 Forbidden）。
  - 全仓库 Controller 只有 `AdminController` 提供 venue 查询，无教练可用接口。
- **影响**：教练**无法创建任何排课**（100% 必坏）；新库按后端 `README.md:80` 仅执行 `sql/schema.sql` 时没有 `coach_schedule` 种子数据（`sql/schema.sql:73-86` 只有用户与场地），因此**开箱后学生端必然“暂无可用时段”，完整预约闭环走不通**。教练已有排课的启停/删除/预约管理仍可用。
- **建议（不改代码）**：后端新增 `GET /coach/venues`（`@RequireRole("coach")`，可按 status=1 过滤）或对 `GET /admin/venues` 放宽为 `@RequireRole({"coach","admin"})`（**只放开读，不要放开写**）；`coach.js:73` 改调用该接口；补一条“教练登录→查场地→新增排课→学生可见”的联调用例。不建议前端硬编码场地 ID。

#### P0-2 管理员“新增用户”创建出的账号无法登录（密码未哈希）
- **现象**：管理员在“用户”页添加教练/学生/管理员，提示“添加成功”，但新账号用刚设置的密码登录始终失败（“用户名或密码错误”）；列表刷新后能看到新用户。
- **证据**：
  - `pages/admin/admin.js:226-236` 把 `addUserForm.password` 原样 POST 到 `/admin/user`；
  - `AdminController.java:133-137` 直接 `sysUserService.save(user)`，未做任何密码处理；
  - 登录 `SysUserServiceImpl.java:46-49` 对输入做 `DigestUtils.md5DigestAsHex` 后与库中比较；只有 `register` 在 `:67` 做 MD5；`sql/schema.sql:10` 也注明 `password` 为 MD5；
  - 重复用户名时 `save` 触发唯一键异常，被 `GlobalExceptionHandler.java:18-22` 变成 `code=500,"System error"`；
  - 新用户 `remainingHours/status` 未显式设置，依赖 DB 默认（`sql/schema.sql:14-15`），通常为 0/1，能充值但登录不了。
- **影响**：管理员新增用户功能**必坏**（教练/学生/管理员全部受影响），只能改用公开的 `/auth/register` 或直接改库；也顺便暴露后端密码存储路径不统一。
- **建议**：后端把“管理员创建用户”统一到一个服务方法：`register` 同款 MD5、用户名唯一校验（返回 1002 而非 500）、初始化 `remainingHours=0/status=1/userType`；`AdminController.addUser` 改调该方法，前端保持 `POST /admin/user`。不要用小程序端预先 MD5 来绕过（前端不可信）。补“新增→退出→新账号登录”的 E2E 用例。

#### P0-3 真机/体验版/正式版全部不可用：`BASE_URL` 固定为 `http://localhost:8080`
- **现象**：`utils/request.js:1` 写死 `http://localhost:8080`；`websocket.js:61-62` 由此推导 `ws://localhost:8080/ws-native`。
- **证据**：`utils/request.js:1,13`；`utils/websocket.js:61-62`；`project.private.config.json:6` `"urlCheck": false`；`project.config.json:39`（appid）；小程序 `README.md:29-35` 只说“改为实际后端地址：`http://你的IP:8080`”。
- **表现分析**：
  - **开发者工具模拟器**（与后端同机）：`localhost` 可解析，且 `project.private.config.json` 的 `urlCheck:false` 会跳过合法域名校验，因此能跑；若换一台机器/丢失 private config，工具默认会拦 `http://localhost`，需手动勾选“不校验合法域名”。
  - **真机预览/真机调试**：`localhost` 指手机自身 → 所有 HTTP 请求失败（“网络错误”）、WS 连接失败；即使关闭域名校验，也必须改成**电脑局域网 IP**并保证手机与电脑同网。
  - **体验版/正式版**：微信要求 `https://` 的 request 合法域名和 `wss://` 的 socket 合法域名（需在小程序后台配置，域名需备案），`http/ws + IP` 不能发布。
- **影响**：当前配置在真机上**所有接口与实时通知都不可用**；答辩若用真机演示会直接失败。
- **建议**：抽出 `config.js`/环境变量（dev/prod）；dev 用局域网 IP（必要时配合真机调试“不校验合法域名”）；体验/正式版切 `https://` 与 `wss://` 并配置合法域名；README 明确写“开发者工具/真机/发布”三套配置。`https` 下 `replace(/^http/,'ws')` 会自动得到 `wss`，这点无需改。

### 3.2 P1（功能不可用或明显不一致）

#### P1-1 token 过期/失效不会跳登录，只能手动退出或清缓存
- **现象**：登录 24h 后（或 token 被改坏），任何请求都只弹英文 `Token invalid`，页面保持空白/旧数据，不会回登录页；WS 还会带着失效 token 重连 5 次。
- **证据**：`utils/request.js:18-24` 只处理 `res.data.code === 401`；而 `JwtInterceptor.java:25-29` 仅在**完全没带 token** 时抛 `UNAUTHORIZED(401)`，过期/非法 token 在 `:56-60` 被统一转成 `TOKEN_INVALID(1005)`；`ErrorCode.java:19-20`（`TOKEN_EXPIRED=1004`,`TOKEN_INVALID=1005`）；`JwtUtils.java:28,67,120-123`（24h 过期）；`API.md:21` 却写“401 = 未登录/token失效”。`request.js` 没有处理 1004/1005，也没有处理 HTTP 状态码。
- **影响**：所有角色在 24h 后无法通过 UI 恢复会话；多请求并发会产生多条 `Token invalid` toast；WS 持续失败。错误码与文档不一致也会误导后续维护。
- **建议**：在 `request` 中统一识别 `401/1004/1005`（以及 HTTP 401）→ 清 `token/userId/userType`、`ws.disconnect()`、去重后 `wx.reLaunch('/pages/login/login')`（并发请求加一次性锁）；同步修正 `API.md` 的 401 说明。

#### P1-2 `_bookingStatus` 未初始化导致所有“预约”按钮被禁用（bookings 请求失败后永久禁用）
- **现象**：时段列表加载完成后按钮短暂变灰；若 `/student/bookings` 请求失败（网络抖动/500），整页时段按钮持续 `disabled`、文案仍是“预约”，点击无反应且没有说明。
- **证据**：`pages/index/index.js:104-111`：schedules 先返回时直接 `setData({schedules, loading:false})`（原始 `ScheduleVO` **没有 `_bookingStatus`**）；`113-118` bookings 请求失败时 `catch(()=>{})` 什么都不做，`enrichSchedules` 不会执行；只有 `132` 才补 `_bookingStatus: bs || ''`；WXML `pages/index/index.wxml:60` 用 `disabled="{{item._bookingStatus !== ''}}"`，在 JS 中 `undefined !== ''` 为 `true` → 全部禁用；`:61` 文案回退为“预约”，`:60` 的 `booked` class 因 `undefined` 为假不生效，看起来像可点。
- **影响**：学生无法预约（无任何提示）；即使请求成功，bookings 返回前也有短暂“全部不可点”的窗口。
- **建议**：两处一起修：JS 在 setData 前给所有 schedule 补默认 `_bookingStatus:''`（或 `enrichSchedules` 无条件跑一遍空 map）；WXML 改为 `disabled="{{!!item._bookingStatus}}"`；`/student/bookings` 的 catch 至少保留预约可用并给一次错误提示/重试。

#### P1-3 已预约标记的键不含 `coachId`，其他教练同一时段被误禁用
- **现象**：学生预约了教练 A 的 09:00-10:00 后，教练 B 若也排了 09:00-10:00，其时段会一起显示为“待教练确认/已确认”并禁用，无法预约。
- **证据**：`pages/index/index.js:126,130` 的 key 均为 `` `${scheduleDate}_${startTime}_${endTime}` ``，`:123-128` 只用 `b.status` 覆盖，没有比较 `coachId`；后端查重明确只按 `studentId + coachId + 日期 + 时间`（`BookingServiceImpl.java:94-103`），即不同教练同一时段本来允许预约；`ScheduleVO` 和 `BookingVO` 都带 `coachId`，前端未用。
- **影响**：多教练有相同时段时，学生被错误阻止预约；展示状态错误。另：同教练时间**重叠但不完全相同**的排课不会命中 key，按钮仍可点，提交后被后端以 400“您已预约该教练该时段的课程”拒绝（应在本地按区间重叠判断）。
- **建议**：key 加入 `coachId`（如 `` `${s.coachId}_${s.scheduleDate}_${s.startTime}_${s.endTime}` ``）；重叠判断改为 `s.coachId===b.coachId && s.scheduleDate===b.scheduleDate && s.startTime < b.endTime && s.endTime > b.startTime`（如后端愿意，返回 `scheduleId`/`bookingId` 更稳）。

#### P1-4 管理端“统计”的日期筛选完全失效，且改日期不触发查询
- **现象**：统计 Tab 默认显示本月 1 日至今天，但返回的是**全部历史**数据；修改起止日期后页面不刷新，必须切一次统计类型才会重新请求（且仍不按日期过滤）。
- **证据**：`pages/admin/admin.js:42` `statsDateRange:{start,end}`；`:279-280` 两个日期回调只 `setData`；`:283,287-289` 把 `statsDateRange` 原样作为 query 发出 → URL 为 `?start=...&end=...`；后端 `AdminController.java:209-213/222-226/235-239` 接收的是 `startDate`/`endDate`（未知参数被忽略）；`API.md:490-493,527-530,564-567` 也是 `startDate/endDate`；`admin.wxml:129-143` 无“查询”按钮、picker 仅绑定 `onStatsStart/onStatsEnd`。
- **影响**：统计结果与所选区间不符（数据错误），按日期对比/汇报会失真；改日期无反馈。
- **建议**：请求体改为 `{startDate: statsDateRange.start, endDate: statsDateRange.end}`；`onStatsStart/onStatsEnd` 里（或新增查询按钮）调用 `loadStats()`；`/admin/dashboard` 若需要区间同样传 `startDate/endDate`。

#### P1-5 冷启动不恢复登录态：已登录用户每次重开都落在登录页
- **现象**：登录成功后 token/userId/userType 已写入 storage，但关闭小程序重开（或冷启动）时总是先显示登录页，不会按角色进入学生/教练/管理首页；同时 `app.js` 已用旧 token 在后台连上了 WS。
- **证据**：`app.json:2-9` 第一页是 `pages/login/login`；`app.js:8-13` 只做了“有 token 就 subscribe+connect”，没有任何跳转；`pages/login/login.js:1-47` 没有 `onLoad/onShow` 检查 token 并 `reLaunch`；`login.js:24-37` 仅在登录成功时按 `userType` 跳转。
- **影响**：每次冷启动都要重新输入密码，token 持久化形同虚设；“登录页 + 旧账号 WS 在线”的组合还会放大 P2-4 的串号风险。
- **建议**：统一登录态恢复逻辑：`app.onLaunch`/登录页 `onLoad` 检查 token（可先本地按 `userType` 跳转，接口 1005 时按 P1-1 清理回登录），或把 `index` 设为入口并加全局守卫。若产品明确要求每次登录，则应删除 `app.js:9-12` 的旧 token 自动连接逻辑。

#### P1-6 WebSocket 断线 5 次后永久停止重连；计数不重置、回前台不重连、不处理 ERROR 帧
- **现象**：弱网/切后台/锁屏累计触发 5 次 onClose 后，WS 再也不会尝试连接，实时通知/弹窗/角标更新全部失效，直到重启小程序或重新登录；`reconnectAttempts` 成功连上后也不清零，属于“整个会话累计 5 次”。
- **证据**：`utils/websocket.js:8`（`MAX_RECONNECT=5`）、`66-71`（onOpen 只发 CONNECT，未重置计数）、`87-98`（onClose 自增，仅 `<=5` 时 5s 后 connect）、`105-113`（CONNECTED 未重置）、`146-156`（disconnect 未重置）、`103-124`（不处理服务器 `ERROR` 帧）；`app.js:8-13` 只有 onLaunch 调 `connect()`，没有 `App.onShow` 重连；无心跳超时/主动探活。
- **影响**：后台切回、网络切换几次后实时通知永久失效；过期 token 会触发 5 次无效重连且没有登录引导；用户无感知。后端通知仍落库，只能靠手动切页/重进刷新列表“补看”。
- **建议**：CONNECTED 时重置 `reconnectAttempts=0`；改为指数退避+更长/无上限重试；`onShow` 检测未连接且有 token 时重连；收到 `ERROR` 帧先判断是否认证失败→清会话跳登录，避免死循环；增加心跳超时（例如 30s 未收到任何帧主动 close 触发重连）；登录/切换账号前先 `disconnect()` 并清空旧状态。

#### P1-7 管理端“通知”Tab 永远为空（无 admin 通知来源、无 admin 订阅）
- **现象**：管理员登录后“通知”Tab 始终“暂无通知”，未读角标永远不亮；`/notifications` 对 admin 只会返回其 userId 下的空列表。
- **证据**：`utils/websocket.js:195-199` 只有 `coach`/`student` 两个分支，没有 admin 订阅；`app.js:10`、`login.js:28` 调用的 `subscribeNotifications` 对 admin 直接不订阅；`NotificationServiceImpl.java:62-132` 的 6 个 notify 方法只发给 coach/student；`NotificationService.java:48-79` 无 admin 通知方法；但 `pages/admin/admin.wxml:215-233` 有完整通知 Tab、`admin.js:80-91` 会拉取/判未读，小程序 `README.md:41` 还把“通知”列为管理员功能。
- **影响**：管理端可见功能空转，与 README 不一致；不构成数据泄露（`/notifications` 按 userId 过滤）。
- **建议**：确认产品需求：若管理员需要通知，后端在关键事件（新预约/请假/异常死信）写 admin 通知并考虑 `/topic/admin/{id}` 或轮询；若不需要，隐藏管理员的通知 Tab/角标并修正 README。

#### P1-8 看板“场地数 / 教练数 / 总预约数”口径错误
- **现象**：看板三张卡显示的不是总场地数/总教练数/总预约数：零预约的场地/教练不会被计入；“总预约数”不含待确认、拒绝、取消。
- **证据**：`pages/admin/admin.js:118-124` 用 `Object.keys(data.venueStats||{}).length`、`Object.keys(data.coachStats||{}).length` 作为 `venueCount/coachCount`；`AdminController.java:164-175` 先筛 `status in (confirmed,completed)` 再 `totalBookings=confirmedBookings.size()`；`:191-198` 按 `venueName`/`coachName` 分组，只有出现在已确认/完成预约里的名称才有 key；WXML `admin.wxml:9-21` 却标“总预约数/场地数/教练数”。
- **影响**：管理员看到的是“有成交的场地/教练数”，与“场地数/教练数”不符（例如 5 个场地只有 3 个有单时显示 3）；“总预约数”也被误读；统计结论失真。
- **建议**：后端 dashboard 直接返回总场地数（venue 表 count）、总教练数（coach 用户 count）、明确命名的 `confirmedBookings`/`totalBookings`；或前端另取 `/admin/venues`、`/admin/coaches` 的 `total`（需先解决分页解包丢 total）；卡片文案改为“已确认/完成预约”。

### 3.3 P2（文档 / 体验 / 健壮性）

#### P2-1 通知列表时间显示为空：WXML 用 `item.time`，后端返回 `createTime`
- **现象**：通知卡片只显示标题、内容和图标，时间行空白；WS 弹窗里的本地时间来自 `new Date().toLocaleString()`，与列表无关。
- **证据**：`pages/index/index.wxml:137`、`pages/coach/coach.wxml:160`、`pages/admin/admin.wxml:228` 均为 `{{item.time}}`；`Notification.java:22-25` 只有 `createTime`；`NotificationServiceImpl.java:34-43,135-140` 落库/返回 `createTime`；`NotificationController.java:20-23` 直接返回实体。
- **影响**：通知无法判断先后/时效；列表顺序实际正确（按 `createTime` 倒序），但用户看不到。
- **建议**：在 JS 中把服务端列表映射为 `{..., time: format(item.createTime)}`（注意 iOS 对 `"yyyy-MM-dd HH:mm:ss"` 解析不友好，需把 `-` 换成 `/` 或按字符串截取）；或后端额外返回格式化后的 `time` 字段。`createTime` 默认序列化是 ISO `2026-05-07T11:23:59`，直接展示需先格式化。

#### P2-2 历史页在 WXML 中对 `scheduleDate` 调用 `.split()`，日期徽标大概率空白
- **现象**：上课记录左侧日期徽标的“日/月”可能为空，只剩右侧教练/场地/时间；其余列表与统计正常。
- **证据**：`pages/history/history.wxml:49-50` 使用 `{{item.scheduleDate.split('-')[2]}}`、`{{item.scheduleDate.split('-')[1]}}`；`app.json:16` 启用 `"componentFramework": "glass-easel"`。微信官方“数据绑定表达式”文档说明：glass-easel 下调用非 WXS 函数时，参数与返回值只能是字符串/数字/布尔等简单类型，不能是对象/函数（[表达式文档 Function Call Limitations](https://developers.weixin.qq.com/miniprogram/dev/reference/wxml/expression.html)）；`split` 返回数组，属于对象。**[高概率]**
- **影响**：历史页日期徽标信息缺失；其他字段仍可读。
- **建议**：在 `history.js:16-22` 的 `then` 里预计算 `dateDay`、`dateMonth`（`item.scheduleDate.slice(8,10)`、`slice(5,7)`），或写 WXS 函数；不要依赖 WXML 内建方法。建议在开发者工具里实际确认一次。

#### P2-3 通知已读/未读不一致：从“我的 → 通知中心”进入不标已读；`read-all` 失败时列表不加载
- **现象 A**：学生从“我的”页点“通知中心”，列表出现但服务端并未标记已读，角标却被 `loadNotificationList` 清零；下次切 Tab `checkUnread` 又亮起。
- **现象 B**：通知 Tab 的 `read-all` 请求失败时（如网络抖动），`.then` 内嵌套的 `loadNotificationList` 不会执行，通知列表保持空/旧数据，也无错误提示。
- **证据**：`index.js:289-292` 的 `switchToNotification` 只 `setData+loadNotificationList`，没有 `read-all`；对比 `index.js:56-60`（onShow）和 `73-76`（switchTab）都有先 `read-all`；`loadNotificationList` 在 `235-239` 无条件 `hasUnread:false`；`coach.js:59-65`、`admin.js:80-86` 同样是 `read-all.then(load).catch(()=>{})` 的嵌套结构；`index.js:57-59,74-76` 同样。
- **影响**：角标与实际未读状态不同步；通知列表在失败场景下看起来“没有通知”。
- **建议**：统一 `openNotifications()`：先 `loadNotificationList()`（成功即展示），并行/之后 `read-all`，只有 `read-all` 成功才置 `hasUnread:false`；`switchToNotification` 调同一方法。`read-all` 失败可静默保留未读角标，不要阻断列表。

#### P2-4 WS 旧会话/旧订阅残留：账号切换或 401 后未先断开重连
- **现象/场景**：① 冷启动时 storage 里是旧账号 token，`app.js:9-12` 已连上旧账号 WS；登录页换账号登录时 `login.js:25-29` 不先 `ws.disconnect()`，`connect()` 因 `if (socketTask) return`（`websocket.js:58-59`）直接复用旧连接；`subscribe` 对同一 destination 直接 return（`133-140`），旧订阅/旧回调可能保留（`195-199` 仅按新 userId 追加）。② 401 路径 `request.js:18-23` 只删 `token/userInfo`，不删 `userId/userType`、不 `ws.disconnect()`，旧 WS 与旧订阅继续存活。③ 旧连接的 `onClose` 回调晚于新连接触发时，会把全局 `socketTask` 置空（`websocket.js:89`），使新 task 失去引用并可能触发额外重连。
- **影响**：共享设备/快速切换账号时，可能收到上一账号的 `wx.showModal` 通知（隐私）；新账号可能复用旧 token 的认证会话（后端只在 CONNECT 校验，见 3.4）；重复连接/重复订阅。
- **建议**：提供统一 `resetSession()`：清 storage（token/userId/userType/通知缓存）→ `ws.disconnect()`（同步置 `stompConnected=false`、重置 `reconnectAttempts`、清空 `subscriptions` 与 timer）→ 再登录/重连；`onClose` 回调用闭包捕获自己的 task，只有 `socketTask===task` 时才清理全局状态；`subscribe` 允许替换回调。

#### P2-5 WS 消息到达时，当前通知列表/排课统计不刷新；无轮询兜底
- **现象**：学生/教练停留在“通知”Tab 时收到 WS 消息，只弹 modal 并更新角标，列表不会新增该条；教练停在“排课”Tab 时收到 `BOOKING_NEW/LEAVE_NEW`，`bookedCount` 不刷新（只有切到“预约”Tab 才 `loadBookings`）；admin 无 `onWebSocketMessage`；全项目无任何定时轮询（仅 onShow/Tab 切换/WS 触发）。
- **证据**：`index.js:320-329` 只 `loadSchedules/loadMyBookings/checkUnread`，不调 `loadNotificationList`；`coach.js:297-302` 仅在 `activeTab==='bookings'` 时刷新，且不刷新 schedules；`admin.js` 无 `onWebSocketMessage` 定义；`coach.wxml:73` 的 `bookedCount` 来自 `schedules`；全局搜索无 `setInterval` 轮询（`websocket.js:108` 的 interval 仅心跳）。
- **影响**：实时性不完整；用户需切 Tab/下拉才能看到新通知或预约数变化；WS 失效期间只能切页刷新。
- **建议**：收到消息时若当前在通知 Tab 则 `loadNotificationList`；教练按当前 Tab 刷新 schedules/bookings；admin 如需通知加轮询或订阅；其余页面保持 `checkUnread`。可选：后端提供轻量未读数接口，避免每次 `GET /notifications` 拉全量。

#### P2-6 错误提示不准确：登录失败一律说“密码错误”，后端英文/SQL 异常直接外露
- **现象**：断网或后端 500 时在登录页会先弹“网络错误”再被“用户名或密码错误”覆盖；后端业务异常直接展示 `Forbidden`、`Token invalid`、`User already exists`、`System error` 等英文；管理员新增重名用户等异常无友好提示。
- **证据**：`login.js:38-41` catch 无条件提示“用户名或密码错误”，而 `request.js:36-39` 的 `fail` 无视 `showError:false` 仍弹“网络错误”；`ErrorCode.java:16-21` 全英文；`GlobalExceptionHandler.java:18-22` 未知异常固定 `"System error"`；`SysUserServiceImpl.java:61-62` 返回 1002 `"User already exists"`；`admin.js:232-236` 默认 `showError` 直接 toast `res.data.msg`。
- **影响**：用户无法区分输错密码、账号不存在、被禁用、网络故障、服务异常；答辩现场容易误判。
- **建议**：`login` 按 `code` 映射（1001 用户不存在/1003 密码错误/网络异常），`fail` 遵循 `showError`；`request` 增加统一错误码→中文文案表；后端业务消息中文化；`/admin/user` 重名返回 1002 或前端改走带校验的接口。

#### P2-7 历史统计对空时间/老数据不健壮；`sql/lwt.sql` 快照缺列有部署风险
- **现象**：若任一已完成记录 `startTime/endTime` 为 `null`（或不是字符串），`history.js` 的统计计算抛 `TypeError`，`stat` 停在 `{0,0,0}`（`records` 已 setData，页面有列表但统计全 0）；若按 `sql/lwt.sql` 建库，`booking` 表根本没有 `start_time/end_time` 列，相关预约查询/插入会直接报 SQL 错。
- **证据**：`history.js:24-41`（直接 `r.startTime.split(':')`，无空值保护）；`Booking.java:49-56`（`startTime/endTime` 为可空引用）；`sql/schema.sql:51-52`（`start_time TIME`、`end_time TIME` 均允许 NULL）；`sql/lwt.sql:24-38` 的 `booking` 表无这两列（`lwt.sql:58-59` 的 time 属于 `coach_schedule`）；`TODO.md:78` 称迁移已完成、`sql/migration_add_leave.sql:8-10` 确实存在；后端 `README.md:80` 指定用 `schema.sql`。
- **影响**：历史页在存在旧数据时统计错误/控制台异常；若误用 `lwt.sql` 建库，学生预约/历史、教练预约等功能大面积 500，小程序表现为“网络错误/System error”。
- **建议**：`computeStats` 对 `startTime/endTime` 做 `typeof === 'string'` 与正则校验、空值跳过，并在 `try/catch` 中保护；部署文档明确只使用 `schema.sql` + 迁移脚本、废弃/更新 `lwt.sql`，或在快照上补列。

#### P2-8 输入校验薄弱（前端几乎只判非空，超长字段会打到 DB 报 500）
- **证据**：`register.js:12-17` 只校验用户名/密码非空；手机号仅 `type="number" maxlength="11"`（`register.wxml:27`），无格式校验；用户名/昵称/密码无长度限制（DB：`schema.sql:9-12` username 50、nickname 50、phone 20）；`login.js:12-16` 不 `trim`；`index.js:212-231` 请假仅判 `res.content` 非空（纯空格可提交、>500 字超出 `leave_reason VARCHAR(500)` 会 500）；三处 `editNickname`（`index.js:270-287`、`coach.js:260-277`、`admin.js:304-321`）无长度/trim；`admin.js:254-258` 充值用 `parseInt`，`"1.5"` 变 1、`"1e3"` 变 1，无上限。
- **影响**：脏数据入库；超长/非法输入得到 `System error` 而非字段提示；充值课时可能被截断，金额/课时与管理员预期不符。
- **建议**：前端补 `trim`、长度、手机号正则、整数校验与上限（如 1–100）；`wx.showToast` 具体字段错误；后端同步加校验注解/业务校验兜底。

#### P2-9 教练端交互细节：刷新按钮用错接口；新增排课后列表/表单状态不同步
- **证据**：`coach.wxml:12` 的刷新按钮固定 `bindtap="loadSchedules"`，在“预约”Tab 点击刷新的是排课而不是预约（对比 `coach.js:103-107` 的日期切换会按 Tab 分流）；`coach.js:145-149` 新增成功后只 `loadSchedules()`（按 `currentDate`），若表单里选的 `formDate` 与 `currentDate` 不同，新排课不会出现在当前列表；`147` 重置了 `formStart/formEnd/formVenueId` 但没清 `venueNameDisplay`（`121`），再展开表单时场地显示上次名称而 `formVenueId` 为 0，提交会报“请填写完整信息”；`toggleAddForm`（`111-113`）也不重置。
- **影响**：教练以为刷新/新增失败；表单显示与实际提交不一致。
- **建议**：刷新按钮按 `activeTab` 分流（或直接绑定 `refreshCurrentTab`）；新增成功后把 `currentDate` 同步为 `formDate` 再加载，或按 `formDate` 拉取；成功/关闭时清 `venueNameDisplay` 并同步表单。

#### P2-10 看板柱状图以未排序的首项为 100% 分母，宽度可能超过 100%
- **证据**：`admin.wxml:29` 用 `venueStatsList[0].count`、`:41` 用 `coachStatsList[0].count` 作分母；`admin.js:118-119` 直接 `Object.entries(data.venueStats||{})`，未排序；后端 `AdminController.java:191-198` 使用 `Collectors.groupingBy`（默认 `HashMap`），遍历顺序不确定且不保证首项最大；`API.md:463-473` 响应示例也只是对象。
- **影响**：若首项不是最大值，柱宽按比例被放大（>100%）或压缩；各条顺序不稳定，同一数据刷新后可能变布局。
- **建议**：前端计算 `Math.max(...counts,1)` 作分母并限制 `Math.min(100, ...)`；或后端返回按 count 降序的数组（像 `/admin/stats/*` 那样）并改渲染结构。

#### P2-11 页面无角色守卫：错误角色直达会卡“加载中…”并弹英文 Forbidden；401 并发多次 redirectTo
- **证据**：`api` 无任何 `onLoad` 角色校验；例如学生直接打开 `pages/admin/admin`：`admin.js:57-60,115-127` 请求 `/admin/dashboard` → 403 → `catch` 仅置 `loading:false`，`dashboard` 仍为 `null`，`admin.wxml:7` 的 `wx:if="{{!dashboard}}"` 永久显示“加载中...”，同时 `request.js:32` toast `Forbidden`；学生打开 `pages/history` 会看到“还没有上课记录”（实际 403）；`index.onShow` 一次发 `checkUnread`+`loadSchedules`+`/student/bookings`，未登录时可能多次执行 `request.js:21` 的 `wx.redirectTo`（并发重定向，后续可能报 `redirectTo:fail`）。
- **影响**：异常入口体验差、看似死页；并发重定向产生控制台错误。后端 `@RequireRole` 已能阻止越权，**不是数据泄露**。
- **建议**：进入页面时按 `userType` 做路由守卫（错误角色 `reLaunch` 到自己的首页或给出“无权限”空态）；`request` 的重定向加一次性的锁/节流；403 显示中文说明而非原始 msg。

#### P2-12 文档与代码漂移、死代码
- **API.md**：未记录 `/notifications` 的 GET/PUT read-all/DELETE（`NotificationController.java:20-45`）；只写 `/ws`（SockJS，`API.md:712-718`），未写 `/ws-native`（`WebSocketConfig.java:66-67`）；`:36-41` 把 `GET /auth/info` 列在“无需登录”，实际 `WebMvcConfig.java:20` 只排除 login/register；`:21` 的 401 与 `ErrorCode.java:19-20` 的 1004/1005 不符；`:776` 称推送前检查在线，实际 `NotificationServiceImpl` 未调用 `isUserOnline`。
- **README（小程序）**：`README.md:8,27` 的目录 `miniprogram-2` 与实际仓库名不符；`:10-18` 列出的 `my-bookings/`、`profile/`、`notifications/` 页面不存在（实际是 `index` 内 Tab）；`:46` 后端仓库名 `lwt-badminton-master` 与实际 `lwt` 不符；`:41` 把“通知”列为管理员功能（实际为空，P1-7）。
- **TODO.md**：`:41` 与 `:118` 仍称“小程序前端 WebSocket 连接”未完成，但 `websocket.js` 已实现端点/认证/订阅/重连；`:116` 分页适配仍属实。
- **死代码**：`pages/logs/logs.*` 存在但 `app.json:2-9` 未注册；`utils/util.js` 只被 `logs.js:2` 引用；`websocket.js:202-209` 的 `getNotifications/clearNotifications` 与本地 `notifications` storage 从未被页面使用（通知页走服务端 `/notifications`）；`app.js:4-6` `globalData.userInfo` 未使用。
- **影响**：维护者/验收者按文档会走错路径、误判功能完成度；死代码增加误读。
- **建议**：同步更新 `API.md`/`README.md`/`TODO.md`；删除或注册 `pages/logs` 与未用工具；本地通知缓存要么接入列表要么移除，避免“两套通知数据”。

#### P2-13 小程序从未调用 `/user/online`、`/user/offline`，与 API.md 的在线状态流程不一致
- **证据**：全局搜索无 `/user/online`、`/user/offline` 调用；`API.md:760-767` 的流程要求“登录→POST /user/online→建 WS→…→关闭页面 POST /user/offline”；实际仅登录时后端写在线（`AuthController.java:46-50`），WS 断开时清在线（`WebSocketEventListener.java:32-38`）。
- **影响**：按文档，WS 重连后在线标记不会恢复（仍为离线）；但当前 `NotificationServiceImpl` 根本没有使用 `isUserOnline`（见 3.4），所以**目前没有实际推送影响**，只是契约不完整；若后端以后按文档“在线才推送”，小程序将收不到重连后的通知。
- **建议**：在 WS `CONNECTED`/重连成功后调用 `/user/online`，退出时 `/user/offline`；或后端明确不依赖在线标记并删除 `API.md` 的相关描述/接口，避免误导。

#### P2-14 通知列表 `wx:key="index"` 无效；`leave_pending` 预约按钮文案错误
- **证据**：`index.wxml:130`、`coach.wxml:153`、`admin.wxml:221` 对通知列表写 `wx:key="index"`，但通知项没有 `index` 属性（应 `id`），开发者工具会告警且动态增删时 key 不稳定；`index.js:123,132` 会把 `leave_pending` 写入 `_bookingStatus`，`index.wxml:61` 只判断 `confirmed/pending`，其余（含 `leave_pending`）回退为“预约”，同时 `:60` 因非空被 disabled 并加 `booked` 样式 → 按钮显示“预约”却不可点。
- **影响**：列表更新闪烁/告警；请假待审批的时段文案误导（学生以为还能预约）。
- **建议**：`wx:key="id"`；`index.wxml:61` 增加 `leave_pending` 分支（如“请假待审批”），必要时为 `no_confirm` 等状态给明确文案。

### 3.4 跨端/后端根因问题（不计入小程序问题数，建议 lead 归并给后端审查）

以下问题**不是小程序代码造成**，但会直接决定小程序的安全性与功能是否成立，且部分是小程序调用链必经：

1. **任意人可注册为管理员（严重越权）**：`POST /auth/register` 公开（`WebMvcConfig.java:20`），`SysUserServiceImpl.java:70` 直接采用请求里的 `userType`；后端 `README.md:47`、`API.md:122,130` 甚至明确允许 `admin`。小程序注册页固定传 `student`（`register.js:22`）不会触发，但攻击者可直接调接口创建 admin 并登录管理端。建议后端强制 `student` 或管理员创建白名单+审核。
2. **教练/学生列表接口泄露密码 MD5**：`/student/coaches`（`StudentController.java:137-140` → `SysUserServiceImpl.java:108-113`）、`/admin/coaches`（`AdminController.java:104-112`）、`/admin/students`（`118-126`）直接返回 `SysUser` 实体；`SysUser.java:32` 的 `password` 没有 `@JsonIgnore`，只有 `getUserInfo` 在 `SysUserServiceImpl.java:82` 置空。小程序未展示该字段，但网络响应已包含。建议出 VO/脱敏。
3. **WebSocket SUBSCRIBE 无授权**：`JwtChannelInterceptor.java:25-47` 只校验 CONNECT，后续 SUBSCRIBE 直接放行；simple broker 会把 `/topic/student/{id}`、`/topic/coach/{id}` 广播给任何订阅者。已登录用户可订阅他人频道窃听预约/请假通知；小程序侧 `userId` 来自可篡改的 storage（`websocket.js:159-160,195-199`）。建议在 SUBSCRIBE 时校验 principal 与目标频道归属，或改用 user destination。
4. **`PUT /notifications/read/{id}` 无归属校验**：`NotificationController.java:25-29` 只凭 id 置已读，`NotificationServiceImpl.java:143-148` 直接按 id 更新；任意登录用户可标记他人通知。小程序未调用该接口，故当前不影响小程序界面。
5. **`DELETE /coach/schedule/{id}` 无归属校验（【已知】TODO:117）**：`CoachController.java:68-72`、`CoachScheduleServiceImpl.java:154-169`；小程序教练端只展示自己的排课，正常点击不会越权，但接口可被直接调用删他人排课。
6. **Token 无服务端吊销/校验**：登录写入 `user:token:{id}`（`SysUserServiceImpl.java:52`）但 `JwtInterceptor` 完全不查 Redis；退出登录只清本地 storage（`index.js:303-317` 等）且无登出接口。旧 token 在 24h 内仍可用；禁用用户（status=0）也能登录（`login` 未校验 status，`SysUserServiceImpl.java:37-55`）。
7. **`getHistory` 分页重载无排序**：`BookingServiceImpl.java:474-481` 没有 `ORDER BY`，与 `API.md:218` “按时间倒序”不符；在只取第一页 10 条时，返回的可能不是最新完成记录，历史统计也会随之失真。
8. **微信订阅消息跳转页不存在**：`WeChatNotificationServiceImpl.java:141` 的 `page` 为 `pages/booking/detail?id=...`，而 `app.json:2-9` 没有该页面；`:139` 的 `touser` 仍为占位 `OPENID`（【已知】mock）。启用真实通知后点击会跳转失败。
9. **在线状态 `isUserOnline` 是死逻辑**：`NotificationService.java:29` 声明、`NotificationServiceImpl.java:46-49` 实现，但全仓库无调用；`API.md:776` 与 `AuthController` 注释却声称推送前判断在线。属文档/实现不一致。

---

## 4. 已知 TODO 项复核表

| TODO 项（`TODO.md`） | TODO 描述 | 复核结果（证据） | 结论 |
|---|---|---|---|
| `:41` / `:118` | 小程序前端 WebSocket 连接与微信服务通知对接（需真实 AppID）；小程序前端开发：WS 连接、微信订阅消息授权 | **WS 已完成**：`websocket.js` 实现 `/ws-native`、STOMP CONNECT `Authorization`、`/topic/coach|student` 订阅、6 种消息回调，均与后端一致（见 2.2）；**微信订阅消息未做**：无 `wx.requestSubscribeMessage`/`wx.login`/openId 获取；后端 `application.yml:45-48` 的 app-id/secret/template-id 为空，`WeChatNotificationServiceImpl.java:78-83` 走 mock。 | 部分完成；未完成部分【已知】，不计新发现 |
| `:115` | 微信服务通知真实对接 | 仍 mock（`application.yml:45-48`、`WeChatNotificationServiceImpl.java:78-83`）；`touser=OPENID`（`:139`）；模板跳转页 `pages/booking/detail` 不存在（`:141` vs `app.json:2-9`）。 | 已知未完成；开启前需补 openId/订阅授权/模板/页面 |
| `:116` | 前端分页适配：从 `data` 数组改为 `data.list` + 分页组件 | `request.js:27-29` **已解包 `data.list`**，但丢弃 `total/pages`；全部列表页均未传 `pageNum/pageSize`、无 `onReachBottom`/分页控件 → 仍只显示第一页 10 条；`getHistory` 分页版还无排序（3.4-7）；历史统计也只算第一页（`history.js:16-41`）。 | 【已知】部分完成：解包做了，分页没做 |
| `:117` | `deleteSchedule` 归属校验 | 仍缺失：`CoachScheduleServiceImpl.java:154-169`、`CoachController.java:68-72`；小程序 `coach.js:166-183` 直接调 DELETE。 | 【已知】未修复（后端） |
| `:119` | 接口级按钮权限（前端 `hasPerms` 恒 true） | 该条指 Vue 端；小程序无按钮权限体系，靠角色路由 + 状态条件控制（后端 `@RequireRole` 已覆盖接口）。 | 不适用于小程序 |
| `:78-79` | `booking` 新增 `start_time/end_time/leave_reason/leave_time`；`notification` 表；`recharge_record` 表 | 迁移文件存在（`sql/migration_add_leave.sql:8-19`、`sql/notification.sql:4-13`），实体已映射；但 `sql/lwt.sql:24-38` 是缺列的旧快照，后端 `README.md:80` 指向 `schema.sql`（有列但 NULL 允许、无排课样例）。 | 已完成但部署口径需统一（见 P2-7、第 6 节） |

---

## 5. 小程序自身问题专题

### 5.1 BASE_URL、真机/工具、AppID 与域名
- `utils/request.js:1` 的 `http://localhost:8080` 是**开发机本机地址**：开发者工具模拟器（同机 + `urlCheck:false`）可用；真机/体验版/正式版不可用（详见 P0-3）。
- `project.private.config.json:6` 的 `"urlCheck": false` 只对开发者工具生效，且 private config 通常不随仓库/换机共享；缺失时模拟器也会被合法域名校验拦截。
- `project.config.json:39` 的 `appid` 为 `wxe1ee3b6328d8d09f`，**不是 `touristappid`**，格式上是正式 AppID；但静态审查无法验证它是否属于本团队/当前开发者微信号。若不属于，真机预览/上传会因“不是该小程序开发者/无权限”失败。需确认归属，并确保与后端 `wechat.app-id` 一致（当前为空）。
- `project.config.json:3` / `project.private.config.json:21` 的 `libVersion: "3.16.1"` 与 `app.json:16` 的 `componentFramework: "glass-easel"`：需确认本机开发者工具支持该基础库；`app.json:15` `style: v2` 本身合法。
- **结论**：即使配置了 LAN IP，真机调试可用，但正式发布必须是 `https`/`wss` + 备案域名 + 小程序后台“request/socket 合法域名”；README 目前只提示改 IP。

### 5.2 token 过期、退出、登录态
- 仅处理 `401`，`1004/1005` 不处理（P1-1）；24h 过期后 UI 无法自愈。
- 退出登录（三处 `handleLogout`，如 `index.js:303-317`）只清 `token/userId/userType`、`ws.disconnect()`、`reLaunch` 登录页；**不调后端登出、token 不吊销、不清 `notifications` 本地缓存、不清 `userInfo`**；token 在 24h 内仍可用（3.4-6）。
- 401 清理路径只删 `token`/`userInfo`，不删 `userId/userType`、不断 WS（P2-4）。
- 冷启动不恢复登录态（P1-5）；`app.js:9-12` 却会用旧 token 自动建立 WS。
- `login.js:39` 对任何失败都提示密码错误（P2-6）。

### 5.3 WebSocket 连接与重连
- 端点/认证/订阅/消息类型与后端一致（2.2），**这是小程序做得最好的部分**。
- 重连：5 次上限、5s 固定间隔、计数不重置、无 onShow 重连、无 ERROR 帧处理、无心跳超时（P1-6）；切后台/锁屏后可能永久失联。
- 会话：登录切账号/401 后不先断开旧连接，存在旧会话/旧订阅/旧 onClose 竞态（P2-4）。
- 心跳：客户端每 10s 发 `\n`（`websocket.js:108-110`），`accept-version:1.2`；简单 broker 是否响应/是否会导致异常需实测（第 6 节）。iOS `\0` 过滤已用 buffer 兼容（`75-83`），方向正确。
- 帧解析：`parseStompFrame`（`33-47`）能正确处理 STOMP 1.2 的 `CONNECTED`/`MESSAGE`/body 含 JSON；对 `ERROR` 帧无分支，直接忽略。
- 本地通知缓存（`websocket.js:10-22,184-185,202-209`）只写不读，通知页实际走服务端接口；存在两套“通知列表”概念。

### 5.4 通知未读与轮询
- 未读判断：`!n.isRead`，后端 `isRead` 为 `Integer 0/1`（`Notification.java:22`、`NotificationServiceImpl.java:41`）→ 正确。
- 没有轮询：仅 `onShow`/Tab 切换/WS 消息时 `checkUnread`（`GET /notifications` 全量）；WS 断开期间角标可能滞后到切页。
- 已读入口不一致：`switchToNotification` 不 `read-all`（P2-3）；`read-all` 失败阻断列表加载（P2-3）。
- 收到 WS 消息时当前通知列表不刷新（P2-5）；本地缓存不用（P2-12）。
- 时间字段不显示（P2-1）；`wx:key="index"`（P2-14）；admin 通知为空（P1-7）。

### 5.5 页面路由与 tabBar
- 无 `tabBar`，全部底部导航为页面内 `activeTab` 条件渲染；页面切换用 `setData`，不产生路由栈；`reLaunch` 用于登录后/退出后；`navigateTo` 仅 `index → history`；`navigateBack` 仅注册页回登录。
- 首页为登录页 → 冷启动不恢复登录态（P1-5）；无角色守卫（P2-11）。
- `pages/logs` 未注册（`app.json:2-9`）；`pages/history` 只有学生“我的”入口可达，教练/管理员直达会 403 且显示“还没有上课记录”（P2-11）。
- `wx.hideHomeButton()` 在 `index/coach/admin` 的 `onLoad`（如 `index.js:39`、`coach.js:35`、`admin.js:46`）— 这些页面经 `reLaunch` 成为唯一页面时是合理的；若从其他入口 `navigateTo` 进入可能无效，无副作用。
- 注册页 `setTimeout(() => wx.navigateBack(), 1500)`（`register.js:26`）：若从分享/深链直接进入注册页（栈内无上一页），`navigateBack` 会失败且无兜底；建议 `getCurrentPages().length > 1 ? navigateBack : reLaunch(login)`。
- `wx.showModal({editable:true})`（改昵称/请假）要求基础库 ≥ 2.17.1；当前 `libVersion 3.16.1` 满足；真机需确认。

### 5.6 分页截断（【已知】TODO:116）
- 所有 `PageHelper` 列表均未传 `pageNum/pageSize`：`/student/schedules`（`StudentController.java:49-50`）、`/student/bookings`（`:87-88`）、`/student/history`（`:100-101`）、`/coach/schedules`（`CoachController.java:58-59`）、`/coach/bookings`（`:100-101`）、`/admin/venues`（`AdminController.java:60-61`）、`/admin/coaches`（`:106-107`）、`/admin/students`（`:120-121`）——默认 `pageSize=10`。
- `request.js:27-29` 解包后丢弃 `total/pages`，页面无法知道还有更多；也没有 `onReachBottom`、分页按钮、下拉“加载更多”。**超过 10 条的列表全部被静默截断**：学生同一天 >10 个时段、教练某天 >10 个排课、管理员场地/教练/学生 >10 条、消息/历史 >10 条；管理员新增的第 11 个学生可能不在列表里，看起来像“没添加上”。
- `history.js:16-41` 的“已上课时/教练数/总时长”只基于第一页 10 条 → 超过 10 条后统计数值错误（数据错误，非仅显示截断）。
- `BookingServiceImpl.java:474-481` 的 history 分页版无排序，第一页不一定是最新；与 `API.md:218` 不符。
- 非分页接口：`/student/coaches`（全量）、`/notifications`（全量）、`/admin/dashboard`、`/admin/stats/*`（后端 SQL 已排序）不受 pageSize 影响。
- 另：学生“我的预约”与教练“预约/排课”始终带 `date=currentDate`（默认今天，`index.js:99,113,180-181`；`coach.js:80,87`），**没有“全部日期”视图**；跨天预约需手动切日期，重进后只看到今天。属产品设计限制，建议确认是否接受。

### 5.7 状态枚举映射
- 学生 `statusMap`（`index.js:27-35`）与教练 `statusMap`（`coach.js:23-31`）覆盖后端 7 种：`pending/confirmed/completed/cancelled/rejected/no_confirm/leave_pending`。后端实际状态来自 `BookingServiceImpl`（含 `processExpiredBookings` 自动转换，`:346-390`）与 `API.md:596-623`；旧 `leave` 已不用，未映射无影响。
- 学生按钮条件：`cancel` 仅 `pending`（`index.wxml:116`），`leave` 仅 `confirmed`（`:117`）——与后端“confirmed 不可取消、仅 confirmed 可请假”一致（`BookingServiceImpl.java:255-257,273-275`）。
- 教练按钮条件：`pending` 显示拒绝/接收，`leave_pending` 显示拒绝/同意（`coach.wxml:108-113`）——与后端一致（`:171-173,223-225,313-315`）。
- `_bookingStatus` 只用于可预约列表：`pending/confirmed/leave_pending`（`index.js:123`），但 WXML 文案只映射前两种 → `leave_pending` 显示“预约”却 disabled（P2-14）。
- 时间字符串：`BookingVO.startTime/endTime` 默认 ISO `HH:mm:ss`（`API.md:639-640`），前端直接显示（带秒）且用于 `split(':')` 统计；建议确认实际 JSON 并统一 `HH:mm` 展示（体验项）。

### 5.8 输入校验、空值与竞态
- 校验薄弱见 P2-8。
- 空值：`_bookingStatus` undefined（P1-2）；`history` 的 `startTime/endTime` 可能 null（P2-7）；`scheduleDate` 在 WXML `split` 若 null 也会异常；`item.nickname[0]`、`studentName[0]` 已有三元保护（`index.wxml:21,149`；`coach.wxml:96`；`admin.wxml:108,118,190`）；`remainingHours` 用 `!== null && !== undefined` 保护（`index.js:262`）；`leaveReason` 用 `wx:if` 保护；`data.venueStats||{}` 有默认（`admin.js:118-119`）。`request.js:18` 在 `res.data` 为 `null` 时会直接抛异常且 Promise 不 settle（`res.data.code` 抛 TypeError，success 回调中断）——虽后端正常不会返回 null，但 502/网关空响应时会让 `loading` 卡死，建议 `res.data || {}` 兜底。
- 竞态：
  - `index.onLoad` 与 `onShow` 都调用 `loadSchedules()`（`index.js:44,49-50`），首次进入同页发两轮 schedules/bookings；`coach.onLoad`+`onShow` 同理（`coach.js:40,44`）。不致命，但多 2 个请求、`loading` 抖动。
  - `index.loadSchedules` 用模块级 `_lastSchedules` 与局部 `_lastBookings` 配对（`:104-118`）；快速切换日期时旧请求晚到会覆盖新日期数据；顺序交错时旧日期的 bookings 可能把新日期 schedules 的 `_bookingStatus` 重置为空（key 含日期导致不匹配）。建议给每次加载加 `requestSeq`/日期戳，只接受最新请求的结果。
  - 日期切换/`switchTab` 的 `setData` 回调后请求：正常；`loading` 可能被旧请求提前置 false。
  - `onPullDownRefresh` 在发起异步请求后立即 `wx.stopPullDownRefresh()`（`index.js:331-341`、`coach.js:304-309`、`admin.js:340-343`、`history.js:44-47`），下拉动画先结束、数据后到；体验小问题。
  - `coach.js` 的 `toggleSchedule` 用 `e.currentTarget.dataset.id` 与 `s.id` 做 `===`（`:154`），未 `parseInt`；若该基础库返回字符串则启停静默无效（`deleteSchedule:167` 用 URL 模板拼接，不受类型影响；第 6 节）。其他页面（`index.js:142,147,194,213`、`admin.js:146,175,243`）都 `parseInt` 了，建议统一。

---

## 6. 不确定 / 需联调确认的事项

1. **AppID 归属**：`wxe1ee3b6328d8d09f` 不是 touristappid，但是否为团队/当前开发者的小程序无法离线确认；真机预览/上传若提示无权限，需换成本人 AppID 并把后端 `wechat.app-id` 配成同一个。
2. **`libVersion: 3.16.1` + `glass-easel`**：本机开发者工具是否支持；是否触发 `history.wxml:49-50` 的 `split` 限制（P2-2）；`catchtap` 空绑定（`admin.wxml:281`）是否告警/是否阻止冒泡关闭充值弹窗，建议实测。
3. **`dataset` 数值类型**：`coach.js:154` 的 `===` 依赖 `data-id="{{item.id}}"` 保留 number。社区/文档对此说法不一；若返回字符串，教练端“启停”会静默无反应（会升级为 P1；删除用 URL 模板拼接不受影响）。`coach.wxml:70,74` 实测确认；建议无论结果都统一 `parseInt`。
4. **`PUT /notifications/read-all` 与 `@RequestBody(required=false)`**：`request` 默认 `data={}` 会带 JSON body `{}`，理论上能绑定为 Map；若 `wx.request` 实际不带 body/Content-Type 是否仍通过，建议用真实请求确认（否则 `read-all` 403/400，影响 P2-3）。
5. **时间 JSON 格式**：`LocalTime` 默认 ISO 为 `HH:mm:ss`，`LocalDateTime` 默认 `yyyy-MM-ddTHH:mm:ss`；需抓一次真实响应确认（`startTime` 是否 `"09:00:00"`、`createTime` 是否带 `T`），再决定展示/格式化逻辑（P2-1、5.7）。
6. **实际数据库版本**：部署的是 `schema.sql` 还是 `lwt.sql`/旧库 + 迁移；`booking.start_time/end_time` 是否存在、老数据是否 null（P2-7、3.4-7）。
7. **管理员新增用户确实无法登录**：代码路径已很明确（明文 save vs MD5 比较），仍建议实际走一遍“新增→退出→登录”确认无额外编码器/触发器。
8. **看板 venueStats 顺序与产品口径**：`HashMap` 顺序不确定（P2-10）；“场地数/教练数”是否本意就是“有成交数”（P1-8），需产品确认。
9. **WebSocket 心跳/前后台**：客户端每 10s 发 `\n`、`accept-version 1.2`，Spring simple broker 是否正常；真机切后台/锁屏/网络切换后 `onClose` 行为与重连次数；建议真机实测 P1-6。
10. **跨端安全项是否属实**：`/student/coaches` 的响应是否确实含 `password`（看 Jackson 是否被其他配置忽略）；WS 订阅越权、注册 admin、token 不吊销，建议后端用实际请求复现后修复。
11. **管理员通知是否为需求**：若产品确认不需要，P1-7 可按“隐藏入口+改 README”处理。
12. **“我的预约”是否要支持全部日期**：当前默认只展示当天（5.6），需确认是设计还是遗漏。
13. **微信订阅消息**：`touser=OPENID`、模板 `page=pages/booking/detail`（不存在）目前因 mock 不影响；启用真实微信通知前必须补 openId、模板字段、订阅授权与真实页面。
14. **`request` 对非 JSON/空响应**：网关 502 HTML 时 `res.data.code` 不报错（字符串无 code，走 else 提示“请求失败”）；`res.data` 为 `null` 会抛异常（5.8）；联调时可顺便加固。

---

## 7. 建议修复优先级清单（不改代码）

**第 1 批（演示/真机前必须，P0）**
1. **P0-1 教练场地接口**：后端加 `GET /coach/venues`（或放开 admin venues 的 GET 给 coach），`coach.js:73` 改调用；这是整个“教练排课→学生预约”闭环的前提；同时给新库补几条 `coach_schedule` 种子数据或明确初始化步骤。
2. **P0-2 管理员建用户**：后端统一走 MD5 创建（复用 register 逻辑）+ 唯一用户名友好校验；前端无需改字段。补“新增→登录”验证。
3. **P0-3 BASE_URL/域名**：抽环境配置；真机调试改局域网 IP；体验/正式版用 `https`/`wss` 域名并在小程序后台配置 request/socket 合法域名；README 写清三套环境；确认 AppID 归属。

**第 2 批（核心闭环/数据正确，P1）**
4. **P1-1 token 失效**：`request` 统一处理 401/1004/1005 + 清会话 + WS 断开 + 去重 reLaunch 登录；更新 API.md。
5. **P1-2 / P1-3 预约按钮**：默认 `_bookingStatus:''` + WXML `!!` + bookings 失败不锁按钮；映射 key 加 `coachId` 并改为区间重叠判断。
6. **P1-4 统计日期**：参数改 `startDate/endDate`；日期变化后重新查询（或加“查询”按钮）。
7. **P1-5 自动登录**：有 token 时按 `userType` 恢复首页，失效时回登录；或明确取消保持登录并删掉 `app.js` 旧 token 连接。
8. **P1-6 WS 重连**：CONNECTED 清零计数、指数退避、onShow 重连、ERROR 帧/认证失败处理、心跳超时；登录前断开旧会话。
9. **P1-7 管理端通知**：要么后端补 admin 通知+频道，要么隐藏入口并修正 README（二选一，先定需求）。
10. **P1-8 看板口径**：后端返回总场地/总教练/明确命名的预约数，前端按新字段展示并改文案。

**第 3 批（体验/健壮性/文档，P2）**
11. 通知时间用 `createTime` 并在 JS 格式化（三页）。
12. 历史页日期在 JS 预计算（替代 WXML `split`）。
13. 统一 `openNotifications()`（read-all 与列表加载解耦）；`switchToNotification` 走同一入口；WS 消息刷新当前列表/教练 bookedCount。
14. 账号切换/401 的 WS 会话清理（`resetSession`）；`subscribe` 可替换回调；`disconnect` 同步状态。
15. 错误提示统一中文映射；登录按 code 区分；修复 admin 重名 500；`request` fail 遵循 `showError`。
16. 历史统计空值保护；统一部署 SQL（废弃旧 `lwt.sql` 或补列）；确认 `getHistory` 分页版加 `ORDER BY create_time DESC`（后端）。
17. 输入校验（trim、长度、手机号、整数/上限）；注册/昵称/请假/充值。
18. 教练端刷新按 Tab、新增后同步 `formDate`/清 `venueNameDisplay`。
19. 看板柱宽用 `Math.max` 或后端有序数组；`wx:key="id"`；`leave_pending` 按钮文案。
20. 文档同步（`API.md` 补 `/notifications`、`/ws-native`、修正 401/1004/1005、`/auth/info` 需登录、在线状态说明；README 目录/后端路径/管理员通知；TODO 勾掉 WS）；清理 `pages/logs`、`util.js`、本地通知死代码。
21. 分页（【已知】）：`request` 返回 `{list,total,pages}` 或保留分页对象；页面加 `pageNum/pageSize` + 触底加载；历史统计改后端汇总或遍历全部；补“全部日期”视图（若产品需要）。
22. 逐项完成 3.4 的后端安全修复（注册 admin、password 脱敏、WS SUBSCRIBE 授权、read/{id} 归属、token 吊销），小程序端配合 `resetSession` 和角色守卫。

---

### 附：审查覆盖文件

- 小程序：`app.js`、`app.json`、`app.wxss`、`project.config.json`、`project.private.config.json`、`sitemap.json`、`README.md`；`pages/{login,register,index,history,coach,admin,logs}/*`（全部 JS、WXML、JSON，WXSS 仅按需）；`utils/{request,websocket,util}.js`；`images/tab/*.png`（8 张 48×48 图标存在）。
- 后端：`controller/*`（Auth/Student/Coach/Admin/Notification/User）、`service/impl/{Booking,CoachSchedule,Notification,SysUser,WeChatNotification,Venue}ServiceImpl`、`service/NotificationService`、`common/config/{WebSocketConfig,JwtChannelInterceptor,WebSocketEventListener,RabbitMQConfig}`、`common/interceptor/JwtInterceptor`、`common/config/WebMvcConfig`、`common/exception/{ErrorCode,GlobalExceptionHandler}`、`common/result/Result`、`common/utils/{JwtUtils,PageHelper}`、`pojo/{entity,vo,dto}/*`、`mapper/BookingMapper*`、`application.yml`、`sql/*.sql`。
- 文档：`API.md`、`README.md`、`TODO.md`（后端仓库）；小程序 `README.md`。
- 未修改任何源码；本报告仅为审查产出。
