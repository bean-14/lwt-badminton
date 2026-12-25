# LWT 羽毛球课程预约系统 · Web 前端审查报告

- **审查对象**：`C:\Users\Lenovo\Desktop\lwt-badminton-frontend`（Vue 3 + Vite + TS，pure-admin-thin，角色 student / coach / admin）
- **对照基准**：`C:\Users\Lenovo\Desktop\lwt`（后端仓库：Controller / ServiceImpl / 配置 / `API.md` / `README.md` / `TODO.md`）
- **审查方式**：只读静态审查。未修改任何源码、未执行 git 命令、未安装依赖、未启动后端/MySQL/Redis/RabbitMQ。仅执行了 `tsc --noEmit`，**通过（无输出）**——因此问题不在 TS 类型层，而在运行期契约与逻辑。
- **行号说明**：`lwt-server/.../Controller.java:行` 均为后端仓库实际行号；`src/...:行` 均为前端仓库实际行号。为压缩表格，Controller/Service 类名省略前缀 `lwt-server/src/main/java/edu/scau/mis/lwt/`（如 `AdminController:58-64` 即 `.../controller/AdminController.java:58-64`，`SysUserServiceImpl:46-49` 即 `.../service/impl/SysUserServiceImpl.java:46-49`）。
- **审查时间**：2026-12-24

---

## 1. 总览

**一句话结论**：23 个前端 API 封装的 URL、HTTP 方法与主要参数字段基本都能在后端找到对应实现，登录 / 角色跳首页 / 后台看板 / 充值等主干可用；但**列表接口已统一改为 `PageHelper` 分页对象而前端仍按数组消费（8 个接口）**，导致 8 个列表页与首页统计整体不可用；**教练排课页误调管理员专属的场地接口（403）**，教练无法新增排课；另有**新增用户密码未哈希、注册可自选 admin、用户列表泄露口令哈希** 3 个后端根因的越权/数据安全问题；实时通知、请假、拒绝、启停排课等功能后端已实现但前端完全未接入。

**问题统计（去重后 21 项）**

| 级别 | 数量 | 前端侧 | 后端根因 | 文档/契约 |
|---|---|---|---|---|
| P0（接口必坏 / 越权 / 数据错误） | 5 | 2 | 3 | 0 |
| P1（功能不可用或明显不一致） | 7 | 7 | 0 | 0 |
| P2（文档 / 体验 / 健壮性） | 9 | 8 | 0 | 1 |
| **合计** | **21** | **17** | **3** | **1** |

- **23 个 API 核对结果**：12 个完全一致；2 个基本一致但有保留（`book` 返回 `Long` 被声明为 `null`、`/student/coaches` 暴露 `password`）；9 个不一致（8 个分页结构 + 1 个新增用户密码行为）。
- **已知 TODO 单独复核**：`前端分页适配`、`hasPerms 恒 true`、`deleteSchedule 归属校验` 均仍然存在，见第 4 节，不计为新发现【已知】。
- `TODO.md:39-41` 声称“Vue 前端所有业务页面已接入真实后端 API”、`TODO.md:45-59` 声称请假“已完成”，与实际不符（仅后端完成）。

---

## 2. API 调用清单（23 个封装函数）

> 响应约定：后端统一 `Result{code,msg,data}`（`Result.java:13-28`）；HTTP 状态通常为 200，业务码在 body。前端 `http` 成功时只返回 `data`（`src/utils/http/index.ts:124-137`），下表“前端期望 data”即解包后的 `data`。
> 分页结构：`PageHelper{pageNum,pageSize,total,list,pages}`（`PageHelper.java:9-14,26-31`）。

| # | 前端文件:行（调用点） | 方法 + URL | 请求参数 / body | 前端期望 data | 后端实际契约 | 结论 |
|---|---|---|---|---|---|---|
| 1 | `src/api/user.ts:22-24`（`login/index.vue:56`、`store/modules/user.ts:43`） | POST `/auth/login` | body `{username,password}` | `{token,userId,userType}` | `AuthController:42-52`；`SysUserServiceImpl:54` 返回 `Map.of(token,userId,userType)` | ✅ |
| 2 | `src/api/user.ts:27-35`（`register/index.vue:68`） | POST `/auth/register` | body `{username,password,nickname?,phone?,userType}` | `null` | `AuthController:59-63`，`Result<Void>`；`SysUserServiceImpl:58-74` 直接采用 `userType` | ✅（越权风险见 P0-4） |
| 3 | `src/api/user.ts:38-40`（`store/modules/user.ts:55`、`coach/info:83`） | GET `/auth/info` | 无（Header JWT） | `UserInfo{id,username,nickname,phone,userType,remainingHours,status}` | `AuthController:70-73`，`SysUser`（`getUserInfo` 已置空 password，`SysUserServiceImpl:77-84`） | ✅ |
| 4 | `src/api/student.ts:51-56`（`student/schedules:150`） | GET `/student/schedules` | query `date?`,`coachId?` | `ScheduleVO[]` | `StudentController:45-52` → **`PageHelper<ScheduleVO>`**；还接收 `pageNum/pageSize`（默认 1/10） | ❌ P0-1 |
| 5 | `src/api/student.ts:59-61`（`student/schedules:185`） | POST `/student/book/{scheduleId}` | path `scheduleId` | `null` | `StudentController:71-75` → `Result<Long>`（bookingId，msg“预约请求已提交”） | ⚠️ 运行可用，仅 TS 类型过窄（忽略 data） |
| 6 | `src/api/student.ts:64-66`（`student/bookings:128`） | GET `/student/bookings` | query `date?` | `BookingVO[]` | `StudentController:83-90` → **`PageHelper<BookingVO>`** | ❌ P0-1 |
| 7 | `src/api/student.ts:69-71`（`student/history:46`） | GET `/student/history` | 无 | `BookingVO[]` | `StudentController:97-103` → **`PageHelper<BookingVO>`**（只返回 completed，仅前 10 条） | ❌ P0-1 |
| 8 | `src/api/student.ts:74-76`（`student/bookings:145`） | POST `/student/cancel/{bookingId}` | path `bookingId` | `null` | `StudentController:112-116`，`Result<Void>` | ✅ |
| 9 | `src/api/student.ts:79-81`（`student/schedules:160`） | GET `/student/coaches` | 无 | `CoachInfo[]` | `StudentController:137-140` → `List<SysUser>`（**含 password、deleted**） | ⚠️ 数组结构一致，但字段越界，见 P0-5 |
| 10 | `src/api/student.ts:84-86`（`student/info:97`、`welcome:301`） | GET `/student/info` | 无 | `StudentInfo` | `StudentController:147-150` → `SysUser`（password 置空） | ✅ |
| 11 | `src/api/coach.ts:33-41`（`coach/schedules:209`） | POST `/coach/schedule` | body `{coachId,venueId,scheduleDate,startTime,endTime}` | `null` | `CoachController:40-46`；`coachId` 被 JWT 覆盖（`ScheduleDTO` 的 coachId 被忽略） | ✅（前端多传 coachId，无副作用） |
| 12 | `src/api/coach.ts:44-46`（`coach/schedules:178`、`welcome:305`） | GET `/coach/schedules` | query `date?` | `ScheduleVO[]` | `CoachController:54-61` → **`PageHelper<ScheduleVO>`** | ❌ P0-1 |
| 13 | `src/api/coach.ts:49-51`（`coach/schedules:236`） | DELETE `/coach/schedule/{scheduleId}` | path `scheduleId` | `null` | `CoachController:68-72`，`Result<Void>`；归属校验缺失【已知】 | ✅（越权见第 4 节） |
| 14 | `src/api/coach.ts:54-56`（`coach/bookings:94`、`welcome:305`） | GET `/coach/bookings` | query `date?` | `BookingVO[]` | `CoachController:96-103` → **`PageHelper<BookingVO>`** | ❌ P0-1 |
| 15 | `src/api/coach.ts:59-61`（`coach/bookings:113`） | POST `/coach/confirm/{bookingId}` | path `bookingId` | `null` | `CoachController:111-115`，`Result<Void>`；同事务扣 1 课时（`BookingServiceImpl:156-211`） | ✅ |
| 16 | `src/api/admin.ts:30-32`（`admin/venues:117`、`coach/schedules:188`、`welcome:312`） | GET `/admin/venues` | 无（未传分页） | `Venue[]` | `AdminController:58-64` → **`PageHelper<Venue>`**；且类级 `@RequireRole("admin")`（`:37-40`） | ❌ P0-1 + P0-2 |
| 17 | `src/api/admin.ts:35-37`（`admin/venues:158`） | POST `/admin/venue` | body `{name,location}` | `null` | `AdminController:71-76`，`Result<Void>`，强制 `status=1` | ✅ |
| 18 | `src/api/admin.ts:40-42`（`admin/venues:150,184`） | PUT `/admin/venue` | body `{id,name,location,status}` | `null` | `AdminController:83-87`，`Result<Void>` | ✅ |
| 19 | `src/api/admin.ts:45-47`（`admin/users:161`、`welcome:314`） | GET `/admin/coaches` | 无 | `UserInfo[]` | `AdminController:104-112` → **`PageHelper<SysUser>`**（含 password） | ❌ P0-1（+P0-5） |
| 20 | `src/api/admin.ts:50-52`（`admin/users:163`、`admin/recharge:114`、`welcome:313`） | GET `/admin/students` | 无 | `UserInfo[]` | `AdminController:118-126` → **`PageHelper<SysUser>`**（含 password） | ❌ P0-1（+P0-5） |
| 21 | `src/api/admin.ts:55-63`（`admin/users:187`） | POST `/admin/user` | body `{username,password,nickname?,phone?,userType}` | `null` | `AdminController:133-137` 直接 `save(user)`，**未哈希密码**；登录却用 MD5 比对 | ❌ P0-3 |
| 22 | `src/api/admin.ts:66-68`（`admin/recharge:131`） | POST `/admin/recharge` | body `{userId,hours}` | `null` | `AdminController:144-148` → `SysUserServiceImpl:88-105`（仅 student，失败 400） | ✅ |
| 23 | `src/api/admin.ts:71-75`（`admin/dashboard:133`） | GET `/admin/dashboard` | query `startDate?`,`endDate?`（YYYY-MM-DD） | `{totalBookings,venueStats,coachStats}` | `AdminController:157-201`，`Map` 同三字段；统计 confirmed+completed | ✅ |

### 2.1 前端完全未封装 / 未使用的后端能力

| 能力 | 后端证据 | 说明 |
|---|---|---|
| 学生请假 | `StudentController:125-131` `POST /student/leave/{bookingId}?reason=` | 无 API、无按钮（P1-2） |
| 教练拒绝预约 / 审批请假 | `CoachController:123-127`、`:136-142` | 无 API、无按钮（P1-2） |
| 排课启用/禁用 | `CoachController:81-88` `PUT /coach/schedule/{id}/toggle?enable=` | 页面只展示状态、只能删除（P1-2） |
| 删除场地 | `AdminController:94-98` | 管理端无删除入口 |
| 场地/教练/学生统计 | `AdminController:209-240` `/admin/stats/*` | 无封装；看板只用 `/admin/dashboard` |
| 修改个人资料 | `AuthController:82-96` `POST /auth/profile` | 信息页只读，无编辑入口 |
| 通知中心 | `NotificationController:20-45`（GET、read、read-all、DELETE） | 无封装；铃铛为静态空数据（P1-3） |
| 在线状态 | `UserController:39-58` `/user/online`、`/user/offline` | 无封装（P1-3） |
| WebSocket 实时推送 | `WebSocketConfig:62-68` `/ws`(SockJS)、`/ws-native`；`JwtChannelInterceptor:25-45`；频道 `/topic/coach/{id}`、`/topic/student/{id}`（`NotificationServiceImpl:62-132`） | 无依赖、无连接、无订阅（P1-3） |

---

## 3. 发现的问题（P0 / P1 / P2）

> 每条均注明“归属”：**前端** = 可直接在前端仓库修复；**后端根因** = 前端调用链暴露、根因在 `lwt` 后端，供后端审查员合并去重。标注【已知】者为 `TODO.md` 已登记项。

### P0（接口必坏 / 越权 / 数据错误）

#### P0-1【已知】【前端】8 个列表接口返回 `PageHelper` 对象，前端按数组消费，列表页整体不可用

- **现象**：后端 8 个列表接口统一返回 `Result<PageHelper<T>>`，`data = {pageNum,pageSize,total,list,pages}`；前端 API 全部声明为 `T[]`，页面直接 `list.value = await api()` 后交给 `el-table :data`，既没有取 `.list`，也没有传 `pageNum/pageSize`。`el-table` 拿到对象，列表显示为空/渲染异常；即便能渲染也只有默认第 1 页 10 条。首页管理员统计对对象取 `.length` 得到 `undefined`，教练首页对对象调 `.filter` 抛 `TypeError` 且被静默 `catch`。
- **证据**：
  - 后端：`AdminController:58-64`（venues）、`:104-112`（coaches）、`:118-126`（students）；`CoachController:54-61`、`:96-103`；`StudentController:45-52`、`:83-90`、`:97-103`；`PageHelper.java:9-14`。
  - 前端：`src/api/admin.ts:30-32,45-47,50-52`；`src/api/coach.ts:44-46,54-56`；`src/api/student.ts:51-56,64-66,69-71`；消费点 `admin/venues:117`、`admin/users:161,163`、`admin/recharge:114`、`coach/schedules:178`、`coach/bookings:94`、`student/schedules:150`、`student/bookings:128`、`student/history:46`、`welcome:306-318`；全仓库无 `pageNum/pageSize/el-pagination/data.list` 适配（仅模板自带的图标选择器有分页，`ReIcon/src/Select.vue:189`）。
  - 文档：`API.md:164-183`、`:204-213`、`:215-220` 仍以数组示例；`TODO.md:96-109` 记后端分页已完成，`TODO.md:116` 明确遗留“前端分页适配”。
- **影响**：学生看不到可预约时段（无法发起预约）；教练看不到排课与预约（无法确认/删除）；管理员看不到场地/用户（无法充值、管理）；首页统计大面积错误。属于阻塞主流程的必坏问题。
- **建议修法**：新增通用 `PageHelper<T>` 类型与 `PageQuery`；8 个列表页面保存 `list/total/pageNum/pageSize`，请求时传入分页参数并加 `el-pagination`；`/student/coaches`、`/admin/venues` 等下拉数据可单独请求大 `pageSize` 或由后端提供不分页只读接口；同步更新 `API.md`。若产品决定后端回数组，则改 Controller 返回 `List`——但 `TODO` 已确认分页是后端既定方向，建议前端适配。

#### P0-2【前端】教练排课页的场地下拉调用管理员专属接口，403 导致无法新增排课

- **现象**：`coach/schedules` 页面为了给“新增排课”的场地下拉取数，直接 `import { getVenuesApi } from "@/api/admin"` → `GET /admin/venues`。该接口在 `AdminController` 类级 `@RequireRole("admin")`，coach 的 JWT `userType=coach` 会被 `JwtInterceptor` 判 403；`fetchVenues` 的 `catch` 为空（静默失败），下拉始终无选项，`venueId` 必填校验无法通过；后端也没有任何 coach 可访问的场地列表接口。即使分页问题修好，403 依然存在。
- **证据**：前端 `coach/schedules:76-89`（场地 `el-select`）、`:143`（从 admin 导入）、`:186-192`（静默 catch）；`src/api/admin.ts:30-32`。后端 `AdminController:37-40`（类级 `@RequireRole("admin")`）、`:58-64`；`JwtInterceptor:43-52`（按 JWT userType 判角色）；`ErrorCode.java:14`（FORBIDDEN=403）。
- **影响**：新教练（或任何教练）无法在 Web 端创建排课 → 学生无课可约，预约主流程从源头断裂；这是独立于分页的第二道必坏点。
- **建议修法**：后端新增 `GET /coach/venues`（或 `/venues`，登录即可读、仅返回 `status=1` 的 `Venue[]`）；前端 `coach/schedules` 改调该接口并保留类型。若希望学生端也能按场地筛选，可统一为任意登录角色可读的只读场地接口。

#### P0-3【后端根因】管理员新增用户密码未哈希，新建账号永远无法登录

- **现象**：前端“新增用户”提交明文 `password`；`AdminController.addUser` 直接 `sysUserService.save(user)`，没有 MD5（也没有调用 register）；而 `SysUserServiceImpl.login` 用 `MD5(输入密码)` 与库中 `password` 比较。通过注册接口创建的用户有 MD5（`:67`），通过管理员接口创建的用户是明文，两者不一致 → 管理员新建的教练/学生登录时稳定报 `1003 Password error`。
- **证据**：前端 `admin/users:187-193`、`src/api/admin.ts:55-63`；后端 `AdminController:133-137`、`SysUserServiceImpl:46-49`（登录 MD5 比对）、`:58-74`（register 哈希）、`:133`（save 无哈希）；`sql/schema.sql:10` 注释亦为 MD5 encrypted password。
- **影响**：管理员“新增用户”功能表面成功、实际产出的账号无法登录；且数据库保存了明文口令，形成口令泄露风险。`TODO.md` 未登记，属新发现。
- **建议修法**：后端 `addUser` 改为复用注册/统一的密码哈希方法（最小改动：与 login 相同 MD5；长期建议 BCrypt 并迁移）；补校验用户名重复（DB 有 UNIQUE，`sql/schema.sql:9`，否则抛 `System error`）。前端无需改动。需联调回归“新增用户 → 退出 → 新账号登录”。

#### P0-4【后端根因】注册接口允许自选 `userType=admin`（前端还公开提供“教练”自助注册），可越权成为管理员/教练

- **现象**：`/auth/register` 对 `userType` 无任何白名单或审批，`RegisterDTO.userType` 直接写入新用户；登录时该值被写入 JWT（`JwtUtils.generateToken`），`JwtInterceptor` 完全信任 JWT 的 `userType` 判角色。任何人直接 POST `{"userType":"admin"}` 即可自助获得管理员账号，进而调用 `/admin/**` 全部接口（场地、用户、充值、统计）；`userType:"coach"` 同理可自助成为教练。前端注册页虽只提供“学生/教练”两个选项（没有 admin），但“教练”已公开，admin 只需改请求体即可；`API.md:122-130` 还把 `admin` 写成合法值。
- **证据**：前端 `register/index.vue:25-32`（`userType:"student"` 默认）、`:68-74`（原样提交）、`:156-160`（公开教练单选）；`src/api/user.ts:27-35`。后端 `RegisterDTO.java:34-37`；`SysUserServiceImpl:58-74`；`JwtUtils.java:55-61`；`JwtInterceptor:40-52`；`API.md:122-130`、`README.md:47`。
- **影响**：整套角色权限模型可被绕过，任意访客可取得管理员权限；也可无审批成为教练后占用场地/排课。属于越权级问题。
- **建议修法**：后端注册强制 `userType="student"`（或白名单只允许 student；coach 需管理员创建/审批；显式拒绝 admin），不要信任请求体角色；前端注册页移除“教练”选项（改为“申请成为教练”说明或隐藏）；若业务确实允许教练注册，则必须加管理员审批与审计。同步修订 `API.md` / `README.md`。

#### P0-5【后端根因】用户列表接口原样返回 `SysUser`，把 `password` 哈希泄露给学生/管理员前端

- **现象**：`/student/coaches`、`/admin/coaches`、`/admin/students` 都直接返回 `SysUser` 实体，字段包含 `password`（MD5 哈希）与 `deleted`。其中 `/student/coaches` 是 `@RequireRole("student")` 的普通学生接口，学生端排课页加载教练下拉就会收到全部教练的密码哈希（浏览器网络面板可见）。`/auth/info`、`/student/info` 走 `getUserInfo` 时有 `setPassword(null)`，但列表接口遗漏。
- **证据**：后端 `StudentController:137-140`；`SysUserServiceImpl:107-113`（`getCoaches` 直接 `list(wrapper)`）；`AdminController:104-112`、`:118-126`；`SysUser.java:29-33`；对比 `SysUserServiceImpl:77-84`（单用户查询置空）。前端 `student/schedules:158-164`（调用 `getCoachesApi`）、`src/api/student.ts:79-81`。
- **影响**：口令哈希泄露给普通学生，弱口令可离线爆破；前端监控/日志若上报响应体则进一步扩散；前端类型未声明 `password` 不代表网络响应里没有。
- **建议修法**：后端为列表定义 VO（`id,username,nickname,phone,userType,remainingHours,status`）或对 `password/deleted` 加 `@JsonIgnore` + 置空；`register` 与 `addUser` 后统一处理。前端现有 `CoachInfo/UserInfo` 字段可直接兼容 VO。

### P1（功能不可用或明显不一致）

#### P1-1【前端】预约状态枚举只映射 3/7，其余状态原样显示英文且无颜色

- **现象**：学生端与教练端 `statusMap` 只有 `pending/confirmed/cancelled`；后端实际有 7 种状态（`pending, confirmed, completed, cancelled, rejected, no_confirm, leave_pending`），并且查询列表时会自动流转过期记录（confirmed→completed、pending→no_confirm、leave_pending→completed），确认后也可能转 completed；教练拒绝→rejected、请假→leave_pending。未识别状态在表格里 `statusMap[row.status]?.label || row.status` 直接显示 `no_confirm`、`rejected`、`leave_pending`、`completed` 原文，`el-tag` 的 `type` 为 `undefined`。
- **证据**：前端 `student/bookings:44-49,114-121`；`coach/bookings:38-43,80-87`。后端 `BookingServiceImpl:227`（rejected）、`:289`（leave_pending）、`:346-390`（自动流转）；`Booking.java:57`；`API.md:596-623`。
- **影响**：用户看到英文状态码，无法理解“未确认/已拒绝/请假待审批”；教练端 confirmed/completed 一律只显示 `--`，操作与状态语义对不上；属于接口契约明显不一致。
- **建议修法**：抽公共 `bookingStatusMap`，覆盖 7 种状态（label + tag type + 可用操作），按 `API.md:596-623` 对齐；历史页可保留“已完成”固定标签；未知状态兜底中文“未知状态”。

#### P1-2【前端】请假、拒绝预约、排课启停：后端已实现，前端无入口、无 API 封装

- **现象**：后端已提供 `POST /student/leave/{bookingId}?reason=`、`POST /coach/reject/{bookingId}`、`POST /coach/handle-leave/{bookingId}?action=approve|reject`、`PUT /coach/schedule/{id}/toggle?enable=`；前端 `api/student.ts`、`api/coach.ts` 没有任何对应封装，页面也没有按钮/弹窗：`coach/bookings` 只对 pending 提供“确认完成”，没有“拒绝”；`student/bookings` 只对 pending 提供“取消”，没有“请假”；`coach/schedules` 显示“可用/不可用”却只能删除，不能切换（`toggle` 权限还做了归属校验，`CoachScheduleServiceImpl:176-205`，反而没被用上）。`TODO.md:45-59` 将请假标为“已完成”，`TODO.md:39-41` 称 Vue 前端已接入全部真实 API，均与实际不符。
- **证据**：后端 `StudentController:125-131`；`CoachController:81-88,123-142`；`CoachScheduleServiceImpl:176-205`；`TODO.md:39-41,45-59`。前端 `src/api/coach.ts:33-61`（仅 5 个函数）、`src/api/student.ts:51-86`（7 个）；`coach/bookings:50-62`；`student/bookings:56-68`；`coach/schedules:52-58`。文档 `API.md:233-245,316-378`。
- **影响**：Web 端无法请假（提前请假退课时、当天请假审批均不可达）、教练无法拒绝预约（只能等到过期转为 no_confirm）、排课无法禁用；`rejected`/`leave_pending` 状态只能由外部工具触发后展示。请假相关的 `leaveReason/leaveTime` 也没有展示。
- **建议修法**：补齐 API 封装与交互：学生端“请假”按钮（已确认且未过期）+ 原因输入；教练端“拒绝”、`leave_pending` 的同意/拒绝；排课列表加启停开关；对应展示 `leaveReason`。若产品只要求小程序支持，也请在 `TODO.md` 明确“Web 端不支持”，避免“已完成”误导。

#### P1-3【前端】WebSocket 实时通知 / 通知中心 / 在线状态完全未接入

- **现象**：`package.json` 没有 `@stomp/stompjs`、`sockjs-client` 或任何 WS 依赖；全仓库无 `/ws` 连接、无 STOMP CONNECT（`Authorization: Bearer`）、无 `/topic/coach/{id}`、`/topic/student/{id}` 订阅、无断线重连；无 `/notifications` 列表/已读/清空调用；顶栏铃铛 `lay-notice` 使用 `noticeData` 静态三栏空列表，`noticesNum` 恒 0；无 `/user/online`、`/user/offline` 调用；退出登录只清本地（`useNav.ts:83-85` → `user.ts:67-77`），不通知后端离线。后端登录时已自动 `setUserOnline`（`AuthController:45-50`），WS 未连接则 `SessionDisconnectEvent` 永不触发 → 用户 24h 内一直被 Redis 判“在线”；`NotificationServiceImpl` 的推送实际上没有订阅者，消息直接丢失；通知记录会写入 DB（`saveNotification`），但前端没有展示入口。
- **证据**：前端 `package.json:50-79`；`layout/components/lay-notice/data.ts:18-37`；`lay-notice/index.vue:7-11`；`layout/hooks/useNav.ts:82-85`；`store/modules/user.ts:67-77`。后端 `WebSocketConfig:62-68`；`JwtChannelInterceptor:25-45`；`NotificationServiceImpl:62-132,135-155`；`UserController:39-58`；`NotificationController:20-45`；`AuthController:45-50`。文档 `API.md:676-705,708-776`；`TODO.md:39-41`（仅小程序 WS 待办）。
- **影响**：学生预约后教练端无实时提醒、不自动刷新，只能手动刷新；教练确认/拒绝/请假审批结果学生无感知；通知中心与未读红点永远为空；在线状态为脏数据（一直在线）。
- **建议修法**：①引入 STOMP 客户端（`/ws` + SockJS 或原生 `/ws-native`），CONNECT 帧设置 `Authorization: Bearer <token>`（`JwtChannelInterceptor:26-32` 读取 native header），按角色订阅频道，掉线指数退避重连并重新订阅；②登录/页面加载调 `/user/online`，退出/卸载调 `/user/offline`；③用 `GET /notifications` 驱动铃铛列表，接上 `PUT /read/{id}`、`PUT /read-all`、`DELETE`；④收到 WS 消息时同步刷新铃铛与对应列表数据。若本期不做，请在 `TODO.md` 显式登记并移除“所有页面已接入”的完成标记。

#### P1-4【前端】过期/无效 token（1005）不触发重新登录，只处理 401

- **现象**：`http` 只在 `body.code === 401` 时清 token 并跳登录；但后端只有“请求头没有 token”才抛 `UNAUTHORIZED(401)`；JWT 过期、签名错误、格式错误、旧 token 缺角色等都会在 `JwtInterceptor` 的 `catch (Exception)` 里统一映射成 `TOKEN_INVALID(1005)`，`TOKEN_EXPIRED(1004)` 并未实际使用。前端收到 1005 时仅 `reject(Error("Token invalid"))`，不清 token、不跳登录，页面停留且后续每个接口都报错；只能靠本地 cookie 的 `expires`（客户端时钟）兜底，一旦客户端时钟偏远、cookie 被保留、服务端密钥/时间变化或 token 被改写，用户就会卡在“所有操作报 Token invalid”的状态。
- **证据**：前端 `src/utils/http/index.ts:124-137`（仅 401 分支）；本地过期分支 `:83-95`。后端 `JwtInterceptor:25-60`（`:56-60` 映射 TOKEN_INVALID）；`ErrorCode.java:13-14,19-20`；`JwtUtils.java:77-83`（解析/过期抛异常）。
- **影响**：会话失效后用户得不到重新登录引导（需手动退出或清 cookie 等 24h）；所有页面只弹英文“Token invalid”；体验为“功能突然全部不可用”。
- **建议修法**：在响应拦截器统一处理 `401 / 1004 / 1005`（并兼容 HTTP 401）：`removeToken()` + 重置用户 Pinia store + `router.replace("/login")`；去掉对 `body.code===401` 的唯一依赖；可加“登录已过期，请重新登录”提示。

#### P1-5【前端】刷新任意业务页被强制跳回 `/welcome`（默认配置下）

- **现象**：路由守卫在 `_from.name` 为空（刷新 / 新开标签 / 直接输入 URL）时，若 `!getMultiTagsCache` 且角色存在且当前路径不在 `["/login","/register","/","/welcome"]`，直接 `next({path:"/welcome", replace:true}); return`。而默认 `MultiTagsCache` 为 `false`（`public/platform-config.json:6`，`responsive.ts:29`、`useLayout.ts:38` 同默认），只有用户在设置面板手动打开“标签页缓存”后该值才为 true。因此默认状态下刷新 `/student/bookings`、`/coach/schedules`、`/admin/venues` 等页面都会跳首页，当前页丢失；这不是 token 丢失（登录仍保持），但体验等同“刷新掉页面”。
- **证据**：前端 `router/index.ts:158-176`；`public/platform-config.json:6`；`utils/responsive.ts:22-31`（`:29`）；`layout/hooks/useLayout.ts:38`；`store/modules/multiTags.ts:33-40`。
- **影响**：所有业务页刷新、收藏链接、直接 URL 均回 welcome；用户以为数据丢失；与 `TODO.md` 未登记，属新发现。
- **建议修法**：刷新不应强制跳首页；删除该分支，或仅当路由确实无效时才回退；保持 `next()` 在 `initRouter()` 后调用一次（配合 P2-3）。若只是为了防循环，可改为 `router.replace(to.fullPath)` 后 return。

#### P1-6【前端】用 `toISOString()` 取“今天”（UTC），UTC+8 的 00:00–07:59 会查到昨天

- **现象**：学生排课页默认日期与重置日期用 `new Date().toISOString().slice(0,10)`（UTC 日期）；在 Asia/Shanghai 的 00:00–07:59，得到的是“昨天”。后端 `getAvailableSchedules` 只返回 `schedule_date > today OR (today AND end_time > now)` 的排课，查询 `date=昨天` 必然为空，学生凌晨打开页面看到“暂无可用时段”。教练首页的“今日预约”也用同一 UTC 写法，凌晨统计成昨天；`disabledDate` 用本地时间，口径不一致。
- **证据**：前端 `student/schedules:137-139,170-174`；`welcome:303-309`。后端 `CoachScheduleServiceImpl:116-133`（过滤过期排课 `:122`）；`CoachController:54-61`（date 解析）。
- **影响**：每天约 8 小时（UTC+8 凌晨）学生默认列表为空、教练“今日预约”统计错误；用户需手动改日期，且“重置”仍回错误日期。
- **建议修法**：统一用本地日期函数（如 `dayjs().format("YYYY-MM-DD")`）或自写 `formatLocalDate(new Date())`，替换所有 `toISOString().slice(0,10)`；`disabledDate` 保持同一时区口径；全仓库搜索 `toISOString` 一并处理。

#### P1-7【前端】预约列表未展示开始/结束时间（`startTime/endTime`），教练确认时无法区分同一日期的不同时段

- **现象**：后端 `BookingVO` 已返回 `startTime/endTime/leaveReason/leaveTime`（`BookingVO.java:58-66,83-91`，`API.md:625-645`）；前端 `BookingVO` 类型（`api/student.ts:18-30`、`api/coach.ts:18-30`）没有这些字段，学生“我的预约”和教练“预约列表”的表格只显示教练/场地/日期/状态/创建时间，没有上课时段。同一天同一教练可能有多节不同时间的预约（甚至同学生），列表行无法区分；教练点击“确认完成”即扣 1 课时，存在确认错行的风险。
- **证据**：前端 `student/bookings:41-55`、`coach/bookings:35-49`；`api/student.ts:18-30`、`api/coach.ts:18-30`；后端 `BookingVO.java:58-66`；`API.md:625-645`。
- **影响**：教练无法核对上课时间，可能确认/取消错误预约；学生无法核对具体时段；请假原因也无处展示。属明显的信息缺失。
- **建议修法**：两个 `BookingVO` 类型补 `startTime/endTime/leaveReason/leaveTime`，表格加“时间”列（`startTime.slice(0,5)-endTime.slice(0,5)`），并统一格式化 `createTime/confirmTime`；请假状态展示原因。

### P2（文档 / 体验 / 健壮性）

#### P2-1【前端】学生端“已满”状态语义错误，`bookedCount` 未使用

- **现象**：学生端把 `row.status !== 1` 文案写成“已满”并禁用预约；但 `/student/schedules` 只返回 `status=1` 的可预约排课（`CoachScheduleServiceImpl:121`），`status` 是教练启停标记（`ScheduleVO.java:63-65`），不是“满员”。`bookedCount` 已计算并返回（`ScheduleVO.java:57-60`；`CoachScheduleServiceImpl:227-233`）却未展示；后端也没有容量上限，同一时段可被多名学生预约。所以“已满”永远不会出现，`bookedCount` 白算。
- **证据**：前端 `student/schedules:55-63,70`；后端 `CoachScheduleServiceImpl:116-133,212-237`；`ScheduleVO.java:57-65`。
- **建议**：去掉“已满”文案或改为“可预约/不可预约”；展示 `已约 N 人`；若业务确有容量上限，由后端在 book 中校验并返回明确错误。

#### P2-2【前端】首页/看板统计口径与文案偏差

- **现象**：① 学生首页“待确认预约”`upcomingBookings` 初始化为 0 后从未赋值（`fetchData` 学生分支只取 `remainingHours`，`welcome:300-302`），永远显示 0；② 管理端看板“占比”列用 `count / max(count)`（`admin/dashboard:112-126`）而不是 `count / total`，实际是“相对最高值的百分比”，命名为“占比”易误导；③ 看板“已完成预约”实际统计 `confirmed + completed`（`AdminController:164-175`），包含尚未上课的已确认预约，`API.md:477-481` 也是该口径，文案建议改“已确认/已完成预约”。
- **证据**：前端 `welcome:100-101,146-160,296-319`；`admin/dashboard:23-35,48-57,112-126`；后端 `AdminController:164-175`；`API.md:477-481`。
- **建议**：学生首页补拉一次 `/student/bookings`（适配分页后）统计 pending 数量，或删除该卡片；看板改为按总量计算或改名“相对热度”；修正文案。

#### P2-3【前端】路由守卫在 403 / 首页重定向分支未 `return`，会重复调用 `next()`

- **现象**：`router.beforeEach` 中角色不足时 `next({path:"/error/403"})` 后没有 `return`，随后仍可能执行 `to.path === "/"` 分支、`VITE_HIDE_HOME` 分支或 `_from?.name` 分支再次 `next()`；`VITE_HIDE_HOME === "true"` 分支同样未 `return`。Vue Router 会警告“next callback called more than once”并忽略后续调用，导航目标可能变成先到先得，属潜在跳转异常。
- **证据**：前端 `router/index.ts:129-134`、`:146-148`、`:149-177`。
- **建议**：每个调用 `next(...)` 的分支后立即 `return`；把守卫拆成小函数并保证单一出口。

#### P2-4【前端】角色/权限完全取自可篡改的 localStorage；`hasPerms` 恒 true【已知】

- **现象**：`setToken` 把 `userType`、`roles` 写到 localStorage（`src/utils/auth.ts:55-61`）；路由守卫（`router/index.ts:114,129-144`）与菜单过滤（`router/utils.ts:81-91`）只读 localStorage 的 `roles`，不看 token 声明。用户手动把 `roles` 改成 `["admin"]` 即可进入 `/admin/*` 页面并看到菜单（但后端 `@RequireRole` 仍会拦截接口，不会真正拿到管理员数据，属于 UI 越权/信息暴露）。另 `hasPerms` 恒返回 `true`（`auth.ts:95-97`），`v-perms`/`Perms` 组件形同虚设（`TODO.md:119`【已知】），当前业务页面也未使用它们。
- **证据**：前端 `utils/auth.ts:55-61,95-97`；`router/index.ts:114,129-144`；`router/utils.ts:81-91`；`directives/perms/index.ts:4-14`；`components/RePerms/src/perms.tsx:15`；`TODO.md:119`。
- **建议**：角色/权限以 `/auth/info` 返回或 JWT 解析结果为准（刷新时重新拉取），不要信任 localStorage 的 roles；前端路由权限只是体验层，敏感操作仍以后端为准（现状后端会拦）；细粒度按钮权限若不做，删除 `hasPerms` 相关死代码或在 `TODO` 保留说明。

#### P2-5【前端配置】生产/预发布仍指向 `localhost:8080`，staging 缺少 `VITE_API_URL`，开发代理配置是死配置

- **现象**：`.env.production:5` 与 `.env.development:8` 均为 `http://localhost:8080`；`.env.staging` 没有 `VITE_API_URL`，而 `http/index.ts:19` 的回退值也是 `http://localhost:8080`，`--mode staging` 构建将请求用户本机 8080；HTTPS 页面调用 `http://localhost` 还会被混合内容/私有网络策略拦截。`vite.config.ts:27-34` 配置了 `/api → http://127.0.0.1:8081` 代理，但 axios `baseURL` 直接指向 8080、不使用 `/api` 前缀，代理配置实际无效（端口 8081 也与后端 8080 不符）。
- **证据**：`.env.production:5`；`.env.development:8`；`.env.staging:1-16`（无 VITE_API_URL）；`src/utils/http/index.ts:17-21`；`vite.config.ts:27-34`。
- **建议**：按部署环境配置 `VITE_API_URL`（生产用同源 `/api` 或实际域名），staging 必须显式配置；删除无用的 `/api → 8081` 代理或改为统一走后端 8080 并让 baseURL 用 `/api`；补充部署说明。

#### P2-6【前端】头像仅存浏览器 localStorage，2MB 上限可能导致配额异常且不跨设备

- **现象**：学生/教练信息页选择图片后转 base64 直接写入 localStorage（key `user-avatar-{userId}`），限制 2MB；base64 膨胀约 1.33 倍（≈2.7MB），加上其他配置接近/超过 localStorage 约 5MB 配额时 `setItem` 会抛 `QuotaExceededError`，`reader.onload` 内未 `try/catch`，用户看不到成功提示且头像丢失；头像只存在当前浏览器、不随账号同步，换设备/清缓存即消失。`student/info:77` 还导入了未使用的 `removeAvatar`。
- **证据**：前端 `student/info:77,92,110-128`；`coach/info:78,96-115`；`utils/auth.ts:76-92`；`layout/hooks/useNav.ts:42-45`。
- **建议**：优先走后端上传接口（当前后端无头像接口，需要新增）；短期改为限制更小（如 ≤300KB）并 `try/catch` 提示，或用 IndexedDB；在页面上注明“仅本机保存”；清理未使用导入。

#### P2-7【前端】token / 会话处理的若干健壮性问题

- **现象**：
  1. token 与过期时间存在 `authorized-token` Cookie（`auth.ts:45-48`），非 `HttpOnly`、无 `Secure`（前端 JS 必然可读；`sameSite:"strict"` 对“手动加 Authorization 头”的用法也无实际防护意义），XSS 即可窃取。
  2. `expires` 由前端 `Date.now()+24h` 计算（`auth.ts:39`），与服务端 JWT 24h 到期（`JwtUtils.java:28`）存在时钟差；本地判定过期后 `removeToken(); location.hash="#/login"; resolve(config)` 仍**放行该请求但不带 Authorization**（`http/index.ts:83-95`），产生一次多余 401 与重复提示；应直接拒绝该请求。
  3. 401 分支只 `removeToken()`，未清 Pinia 中的 `userId/userType/nickname`（`store/modules/user.ts`），当前页面标题用户名等仍显示旧值，直到刷新或重新登录。
  4. 退出登录只清本地（`useNav.ts:83-85` → `user.ts:67-77`），不调 `/user/offline`，后端 JWT 也不做黑名单校验（`JwtInterceptor:25-60` 不查 Redis；`SysUserServiceImpl:52` 写的 `user:token:{id}` 从未被校验）→ 已退出的 token 在 24h 内仍有效，在线标记残留。
  5. `http` 里的 token 刷新队列 `requests / isRefreshing / retryOriginalRequest`（`http/index.ts:39-59`）完全是死代码，项目没有 refresh 接口；不要误以为有自动续期。
  6. 刷新页面后不会调用 `/auth/info`：`username` 初始为 `""`，只有登录页调 `getUserInfo()`（`login/index.vue:61`），Navbar 靠 nickname 兜底（`useNav.ts:48-52`）；nickname 为空的新用户刷新后显示空白用户名。
- **证据**：`src/utils/auth.ts:24-69`；`src/utils/http/index.ts:39-59,83-95,124-137`；`src/store/modules/user.ts:16-25,42-77`；`src/layout/hooks/useNav.ts:48-52,82-85`；`login/index.vue:56-64`；后端 `JwtInterceptor:25-60`；`JwtUtils.java:28`；`SysUserServiceImpl:52`。
- **建议**：登录态统一由后端 `/auth/info` 初始化（刷新时补拉），过期/失效统一走 401/1004/1005 处理；token 存储方案如需防 XSS 应改为后端下发 HttpOnly Cookie 会话并做 CSRF（需后端配合）；退出时调 `/user/offline` 并考虑服务端黑名单；删除死代码；修正本地过期分支为 reject。

#### P2-8【前端】错误提示直接展示后端英文消息，403 不走 403 页，网络错误未本地化

- **现象**：各视图统一 `ElMessage.error(e?.message || "…失败")`；后端 `ErrorCode` 的 msg 多为英文（`Unauthorized`、`Forbidden`、`Password error`、`System error`、`User does not exist` 等），`GlobalExceptionHandler:18-22` 的兜底也是 `"System error"`；axios 网络错误则是 `"Network Error"` / `"timeout of 10000ms exceeded"`。用户会看到英文技术信息。业务 403（如 P0-2）只弹 `Forbidden`，没有跳转 `/error/403`；`http/index.ts:139-145` 对非 2xx 仅原样 reject。
- **证据**：`src/utils/http/index.ts:139-145`；各页面 `catch`（如 `student/schedules:151-152`、`coach/schedules:179-181`、`admin/venues:118-120`）；后端 `ErrorCode.java:10-21`；`GlobalExceptionHandler:18-22`；`views/error/403.vue:64`（返回首页按钮 `router.push('/')` 在有角色时又会被守卫重定向到角色首页，非真正历史返回）。
- **建议**：前端维护 `code → 中文文案` 映射并优先展示；`Error` 兜底统一为“网络异常，请稍后重试”；业务 403 可按需跳 `/error/403`；网络层对超时/断网给出友好提示。

#### P2-9【文档/契约】`API.md` / `README.md` 与后端实际行为不一致，前端按文档实现因而“踩坑”

- **现象**：
  1. 列表响应示例仍是数组（`API.md:164-183,204-213,215-220`），实际已为 `PageHelper`（P0-1 的直接诱因）；`README.md:52-74` 也未提分页/`pageNum/pageSize`。
  2. `API.md:190-196`、`README.md:113-119` 声称预约时会校验“学生是否已预约该教练该时段 + 该场地该时段是否已被占用”共 4 项；实际 `BookingServiceImpl:94-103` 只查“同一学生 + 同一教练 + 日期 + 重叠时段 + pending/confirmed”，既不查场地占用，也不查该学生与其他教练的重叠；`CoachScheduleServiceImpl:46-57` 的排课冲突查询同时带 `coachId` 与 `venueId`，也检测不到“其他教练已占同一场地”。详见第 6 节。
  3. `API.md:771-776` 称“推送前检查 `isUserOnline(coachId)`，在线才推送”；实际 `NotificationServiceImpl:62-70,74-84` 等直接 `convertAndSend`，从未调用 `isUserOnline`。
  4. `API.md:36-41` 把 `/auth/info` 归入“Auth 认证模块（无需登录）”，`README.md:45-48` 也归在 Auth(public)；但 `WebMvcConfig:18-20` 只排除 `/auth/login`、`/auth/register`，`/auth/info` 实际需要 JWT（前端带了 token 所以可用，文档读者会误判）。
  5. `TODO.md:39-41,45-59` 的 [x] 与前端实际未接入项矛盾（P1-2、P1-3）。
- **证据**：上述各 `API.md` / `README.md` / `TODO.md` 行；`WebMvcConfig:18-20`；`BookingServiceImpl:94-103`；`CoachScheduleServiceImpl:46-57`；`NotificationServiceImpl:62-84`。
- **建议**：以后端实现为准重写 `API.md` 的响应结构、分页参数、状态流转与冲突规则；`/auth/info` 移到需登录章节；`TODO` 完成项按端（后端/Web/小程序）拆分勾选；前端对应按 P0-1/P1-2/P1-3 修正。此条同时是对“文档是基准之一”的提醒：**当前 `API.md` 在列表结构上已过时，本报告以 Controller/ServiceImpl 实际行为为准**。

---

## 4. 已知 TODO 项复核表

| TODO 项 | 是否仍然存在 | 现状证据 | 说明 |
|---|---|---|---|
| 微信服务通知真实对接（`TODO.md:25,115`） | ✅ 仍存在 | `lwt-server/src/main/resources/application.yml:45-48` 三个配置为空；`WeChatNotificationServiceImpl:78-80` 命中空配置即 `[MOCK]` 跳过真实调用 | 与 Web 前端无直接关系；但意味着 WebSocket 之外唯一的离线兜底也未生效（P1-3 更严重） |
| 前端分页适配（`TODO.md:116`） | ✅ 仍存在 | 8 个 API 类型/调用点仍按数组消费，无 `pageNum/pageSize`、无 `el-pagination`；见 P0-1 全部证据；`TODO.md:96-109` 后端分页已完成 | **【已知】** 不计新发现，但其 P0 影响需在修复计划里最先处理 |
| `deleteSchedule` 归属校验（`TODO.md:117`） | ✅ 仍存在 | `CoachController:68-72` 只传 `scheduleId` 给 `CoachScheduleServiceImpl:154-169`；后者只查排课存在与 pending 预约，不看 `coachId`；对比 `toggleSchedule` 有归属校验（`CoachScheduleServiceImpl:181-183`） | **【已知】** 教练可枚举/删除他人排课（越权，建议后端补 `coachId` 入参比对）；前端只展示自己的排课 ID，不会主动触发 |
| 小程序前端开发（`TODO.md:118`） | ✅ 仍存在 / 不在本次范围 | 后端仓库与前端仓库均未见小程序代码；本次仅审 Web | 未审 |
| `hasPerms` 当前恒返回 `true`（`TODO.md:119`） | ✅ 仍存在 | `src/utils/auth.ts:95-97` 无条件 `return true`；`directives/perms/index.ts:8`、`RePerms/src/perms.tsx:15` 依赖它；业务页面当前未使用 `v-perms`/`<Perms>` | **【已知】** |
| “Vue 前端：所有业务页面已接入真实后端 API”（`TODO.md:39-41`，已勾选） | ❌ 与事实不符 | 请假/拒绝/启停/通知/在线状态均无 API 封装与 UI；见 P1-2、P1-3 与第 2.1 节 | 应改为未完成或补实现 |
| “学生请假功能 ✅ 已完成”（`TODO.md:45-59`） | ⚠️ 仅后端完成 | 后端接口齐全（`StudentController:125-131`、`CoachController:136-142`）；Web 前端无入口 | 需区分“后端完成 / Web 未接 / 小程序未做” |
| “分页功能 ✅ 已完成”（`TODO.md:96-109`） | ⚠️ 仅后端完成 | 后端 8 个接口已返回 `PageHelper`；前端未适配（同 P0-1） | 建议 TODO 中注明“前端待适配” |

---

## 5. 前端自身代码问题清单（按主题）

> 与第 3 节重叠处只给结论与定位，不重复展开。

| 主题 | 现状 / 结论 | 证据 |
|---|---|---|
| 登录后角色路由 | ✅ 基本可用：`login/index.vue:41-48` 按 `result.userType` 跳 `/student/schedules`、`/coach/schedules`、`/admin/dashboard`；守卫用 localStorage 的 `roles` 再校验 `meta.roles`。⚠️ 角色→首页映射在 `login/index.vue:41-48` 与 `router/index.ts:137-141` **重复两处**，新增角色易漏改；角色取自可篡改 localStorage（P2-4） | `login/index.vue:41-48,56-64`；`router/index.ts:129-144`；`router/modules/*.ts` 的 `meta.roles` |
| 刷新（掉登录/掉页面） | 登录态**不会掉**：token 在 Cookie、用户信息在 localStorage，守卫重新放行；但默认会**强制跳 `/welcome`**（P1-5）；刷新后 `username` 为空、不重新拉 `/auth/info`（P2-7.6） | `router/index.ts:114,129,158-176`；`utils/auth.ts:33-69`；`store/modules/user.ts:18-25` |
| token 存储 | Cookie `authorized-token`（含 JWT + expires）JSON，`sameSite:strict`，无 secure/HttpOnly；`userType/roles/nickname` 在 localStorage；`removeToken` 两处都清。细节见 P2-7.1 | `utils/auth.ts:24-69` |
| 401 处理 | 仅 `body.code===401`；1004/1005 未处理（P1-4）；HTTP 401/403 进入 error 分支仅 reject（P2-8）；401 未清 Pinia（P2-7.3）；`window.location.hash="#/login"` 与路由模式（当前 hash）耦合，硬编码 | `utils/http/index.ts:124-137,139-145`；`utils/auth.ts:65-69`；`router/index.ts` |
| 空值 / 可选链 | 多数已做保护：`row.createTime?.replace`、`confirmTime?.replace`、`info.remainingHours ?? 0`、`venueStats || {}`、`statusMap[...]?.label || row.status`。⚠️ `row.remainingHours` 未判空直接 `+=`（`admin/recharge:138`）；`register` 昵称/手机号可空；`UserInfo.nickname` 为空时表格空串；`student/info` 的 `avatarUrl` 可为空串（可接受） | `student/bookings:53`；`student/history:24`；`welcome:302,134-136`；`admin/recharge:138` |
| 硬编码 | `VITE_API_URL` 指向 localhost（P2-5）；角色首页映射重复（上）；`timeout:10000`（`http/index.ts:21`）；`welcome` 管理员问候写死“下午好”（`:121`）；`admin/users` 新增用户默认类型固定 `"student"`（`:173`），不跟随当前 tab；`admin/recharge` 默认 10 课时、上限 999（`:108,67-74`） | `http/index.ts:19-21`；`welcome:121`；`admin/users:172-179`；`admin/recharge:107-109,67-74` |
| WebSocket 重连 | **不适用：完全没有 WS 客户端**（P1-3）；不是“重连有 bug”，而是未实现。无重连退避、无心跳、无订阅恢复逻辑 | `package.json:50-79`；无 `/ws`、`stomp` 匹配 |
| 未使用的接口 / 死代码 | 第 2.1 节列出的 9 类后端能力前端未用；`http` 的 token 刷新队列死代码（`http/index.ts:39-59`）从未被调用；`student/info:77` 未使用 `removeAvatar`；`welcome:100-101` 的 `upcomingBookings` 从未赋值；`store/modules/user.ts:24-25` 的 `isRemembered/loginDay` 未使用 | 见各列 |
| 重复类型定义 | `ScheduleVO`、`BookingVO` 在 `api/student.ts` 与 `api/coach.ts` 各写一份；两处都缺 `startTime/endTime/leaveReason/leaveTime`（P1-7），后续改动易漂移 | `api/student.ts:4-30`；`api/coach.ts:4-30` |
| 错误提示 | 直接展示 `e.message`，后端英文消息透出（P2-8） | 各页面 catch；`ErrorCode.java:10-21` |
| 下拉/联动 | 教练排课场地依赖 admin 接口（P0-2）；学生筛选教练用 `/student/coaches`（正常）；学生端无场地筛选 | `coach/schedules:143,186-192`；`student/schedules:158-164` |
| 类型检查 | `tsc --noEmit` 通过（无输出），上述问题均在运行期/契约层，TS 未覆盖 | 本次执行结果 |

---

## 6. 不确定 / 需联调确认的事项

1. **列表契约最终以哪边为准（关键前置）**：`TODO.md:116` 写“前端列表页面需从 data 数组改为 data.list + 分页组件”，说明后端 `PageHelper` 是既定方向；但 `API.md:164-183` 等仍写数组。本报告按**后端实际行为**判定前端 P0-1。若产品/后端决定回退为数组，则前端 P0-1 可改为后端修改；需在开工前确认，避免双向返工。
2. **预约冲突检测缺口（后端业务逻辑，需产品 + 后端确认）**：`BookingServiceImpl:94-103` 只校验“同一学生 + 同一教练 + 日期 + 时段重叠 + pending/confirmed”，**没有校验场地占用**，也**没有校验该学生与其他教练的时段重叠**；`CoachScheduleServiceImpl:46-57` 的排课冲突查询同时限定 `coachId` 与 `venueId`，检测不到其他教练已占同一场地。与 `API.md:190-196`、`:647-662`、`README.md:113-119` 描述的 4 项检查不符。若按文档，应属后端 P0 数据错误（同一场地/同一学生可被重复预约，前端会显示“预约成功”）；若业务模型是“一个排课多人可约、场地不独占”，则需修订文档。**前端没有做任何预约前冲突提示**（`student/schedules:181-194` 直接调 book），实际行为完全依赖后端，建议联调时用并发/跨教练用例验证。
3. **`addUser` 明文口令是否还有未发现的哈希入口**：静态阅读 `AdminController:133-137` → `SysUserServiceImpl`（未重写 `save`）→ MyBatis-Plus 默认 insert，未见哈希/AOP/DB 触发器；仍需联调“新增用户→登录”确认，并关注 `sql/schema.sql:9` 的 UNIQUE 冲突会以 `System error` 形式返回。
4. **教练可读场地接口的后端方案**：当前后端没有任何 coach/student 可读的场地列表；P0-2 建议新增 `GET /coach/venues`，但接口名、是否返回全部/仅启用、是否要求分页需后端确认。
5. **WebSocket 订阅授权（后端安全）**：`JwtChannelInterceptor:25-47` 只校验 `CONNECT` 帧，未校验 `SUBSCRIBE` 的 destination 是否属于当前 Principal；前端按文档订阅 `/topic/coach/{coachId}`、`/topic/student/{studentId}` 后，任意登录用户可以猜 `userId` 订阅他人频道，窃听预约/请假通知（含学生姓名等）。建议后端在 SUBSCRIBE 时校验 destination 中的 ID 与 Principal 一致；联调 WS 时一并验证。
6. **在线状态判断与文档不一致**：`API.md:769-776` 称“推送前检查 isUserOnline”，实际 `NotificationServiceImpl:62-132` 未调用；请确认是有意始终推送还是遗漏。若前端始终不连 WS，此点不影响“收不到消息”的结论。另 `WebSocketEventListener:31-38` 的离线清理依赖 WS 连接，在 P1-3 修复前 Redis 在线标记会残留 24h（登录即写、登出不删）。
7. **微信通知链路**：`WeChatNotificationServiceImpl` 为 Mock（P0-1 之外的独立链路）、`booking.notify.queue` 只处理 `NEW_BOOKING` 消息（`BookingNotificationListener:68-99`），确认/拒绝/请假通知只走 WS + 落库，不走 MQ；若 WS 不可用则学生端将没有任何外部触达。联调时需确认预期。
8. **管理员新增用户后的初始状态**：`AdminController:133-137` 未显式设置 `status/remainingHours`，依赖 DB 默认值与 MyBatis-Plus 的 NOT_NULL insert 策略；静态推断为 `status=1, remainingHours=0`，建议联调确认；若实际为 null，则用户列表状态标签/充值逻辑会异常。
9. **`/auth/info` 与 `/student/info` 的差异**：学生信息页用 `/student/info`（`@RequireRole("student")`），教练信息页用 `/auth/info`（无角色注解）；两者都可用，但若未来 `/auth/info` 加角色限制，教练页需同步调整。当前不是问题。
10. **`StudentController.getHistory` 的 `completed` 来源**：依赖查询时 `processExpiredBookings()` 自动流转；`processExpiredBookings` 为同类内部调用（自调用不走 `@Transactional` 代理，`BookingServiceImpl:345-346`），在只读查询中触发批量更新。前端无感，但联调时需确认过期记录能及时进入“上课历史”。

---

## 7. 建议的修复优先级清单（不改代码）

**第 0 步（先定契约，1 次会议/半天）**
- 确认列表契约：`PageHelper` 是最终形态（依据 `TODO.md:116` 建议是）→ 前端适配；顺带更新 `API.md`（P0-1/P2-9）。
- 确认注册角色策略（P0-4）与 `addUser` 密码策略（P0-3）；确认场地是否由后端提供 coach 可读接口（P0-2）；确认冲突检测业务规则（U2）。

**P0 第一批（主流程阻断，建议 1–2 天）**
1. **P0-1** 前端适配 8 个列表的 `PageHelper`：统一类型、取 `.list`、传 `pageNum/pageSize`、加分页组件；同时修 `welcome:306-318` 的 `.length/.filter`。（工作量最大，但解锁所有列表页）
2. **P0-2** 后端加 coach 可读场地接口 → 前端 `coach/schedules` 改调用；否则教练端排课完全不可用。
3. **P0-3** 后端 `AdminController.addUser` 补密码哈希（与 login 对齐），回归新增用户登录。
4. **P0-4** 后端注册限制 userType（仅 student / 审批教练 / 禁止 admin）；前端注册页去掉 coach 选项或改为申请；更新 `API.md`/`README.md`。
5. **P0-5** 后端列表接口改 VO 或忽略 password/deleted；前端类型保持即可。

**P1 第二批（功能补齐与体验，建议 2–4 天）**
6. **P1-1** 统一 7 状态 `statusMap`（标签/颜色/可执行动作），学生/教练两端共用。
7. **P1-2** 补 API 封装与 UI：学生请假、教练拒绝、教练审批请假、排课启停。
8. **P1-3** 接入 STOMP WS（认证 header、按角色订阅、重连、通知落库展示）+ `/user/online|offline` + 通知铃铛读取 `/notifications`。（若 Web 端本期不做，`TODO.md` 明确并降级为“小程序/二期”）
9. **P1-4** 响应拦截器统一处理 `401/1004/1005`，清会话并 `router.replace("/login")`。
10. **P1-5** 删除“刷新强制跳 `/welcome`”分支；刷新保留当前页。
11. **P1-6** 统一本地日期函数替换 `toISOString().slice(0,10)`（`student/schedules:138,171`、`welcome:304` 及全仓库搜索）。
12. **P1-7** 预约列表补 `startTime/endTime/leaveReason` 展示（两个类型 + 两个页面）。

**P2 第三批（收尾与加固，可穿插）**
13. **P2-1/P2-2** 修正“已满”、首页待确认 0、看板“占比/已完成”口径。
14. **P2-3** 路由守卫补 `return`，消除重复 `next()`（与 P1-5 一起改）。
15. **P2-4** 角色以 `/auth/info` 为准，降低 localStorage 信任；`hasPerms` 按 TODO 处理或删除死代码。
16. **P2-5** 环境变量按部署配置（生产/staging 不要 localhost）；清理无效 proxy。
17. **P2-6/P2-7** 头像存储与配额；token 会话细节（本地过期 reject、401 清 Pinia、退出调 offline、删除刷新死代码、刷新拉 `/auth/info`、退出/令牌黑名单需后端配合）。
18. **P2-8/P2-9** 错误码中文化、403 走 403 页；同步更新 `API.md/README` 并拆分 `TODO` 完成状态。

**联调回归建议（按优先级）**
- 学生：登录 → 排课列表（默认凌晨/白天各一次）→ 预约 → 我的预约（含时间/状态）→ 取消。
- 教练：登录 → 场地加载 → 新增排课 → 排课列表 → 预约列表确认 → （修复后）拒绝/请假审批。
- 管理员：登录 → 场地列表 → 新增/编辑/启停 → 用户列表 → 新增用户并用新账号登录 → 充值 → 看板（带/不带日期）。
- 会话：等待/伪造过期 token 后任意请求 → 是否回登录；退出 → 旧 token 是否还能调接口（当前后端 24h 内仍可，属 P2-7.4 后端问题）。
- WS：两账号在线时预约/确认 → 是否收到（当前必失败，P1-3）。
- 分页：每类列表造 >10 条数据，验证翻页与 `total`。
