# LWT 羽毛球课程预约系统 — 后端接口契约、文档、鉴权、状态机、SQL 与通知链路审查

- **审查对象**：`C:\Users\Lenovo\Desktop\lwt` 后端仓库（`lwt-common`、`lwt-pojo`、`lwt-server/src`、`sql/*.sql`、`application.yml`、`API.md`、`README.md`、`TODO.md`）。
- **不在范围**：桌面前端目录、`lwt-server/target` 构建产物（仅在 P2-1/P2-11 单独说明）、运行中的中间件。
- **方式**：逐文件阅读源码 + 静态分析；仅用 PowerShell 计算了默认口令 MD5 与统计文件数；**未修改任何源码、未执行 git、未启动任何服务/数据库/中间件、未安装依赖**。除标注“未执行/疑似”的条目外，结论均可由源码或脚本直接证明。
- **审查时间**：2026-12-24。
- **证据约定**：下文 `路径:行号` 中行号以当前工作区文件为准；`API.md:122` 即仓库根 `API.md` 第 122 行。为便于阅读，源码文件使用下列缩写（均在 `lwt-server/src/main/java/edu/scau/mis/lwt/` 或 `lwt-common/src/main/java/edu/scau/mis/lwt/` 下）：

| 缩写 | 文件 |
|---|---|
| `AUC` | `lwt-server/.../controller/AuthController.java` |
| `SCC` | `lwt-server/.../controller/StudentController.java` |
| `CCC` | `lwt-server/.../controller/CoachController.java` |
| `ACC` | `lwt-server/.../controller/AdminController.java` |
| `UC` | `lwt-server/.../controller/UserController.java` |
| `NC` | `lwt-server/.../controller/NotificationController.java` |
| `BSI` | `lwt-server/.../service/impl/BookingServiceImpl.java` |
| `CSI` | `lwt-server/.../service/impl/CoachScheduleServiceImpl.java` |
| `SUI` | `lwt-server/.../service/impl/SysUserServiceImpl.java` |
| `NSI` | `lwt-server/.../service/impl/NotificationServiceImpl.java` |
| `WX` | `lwt-server/.../service/impl/WeChatNotificationServiceImpl.java` |
| `BC` | `lwt-server/.../mq/BookingNotificationListener.java` |
| `DLL` | `lwt-server/.../mq/DeadLetterListener.java` |
| `RMC` | `lwt-server/.../common/config/RabbitMQConfig.java` |
| `WSC` | `lwt-server/.../common/config/WebSocketConfig.java` |
| `JCI` | `lwt-server/.../common/config/JwtChannelInterceptor.java` |
| `WEL` | `lwt-server/.../common/config/WebSocketEventListener.java` |
| `JI` | `lwt-common/.../common/interceptor/JwtInterceptor.java` |
| `JU` | `lwt-common/.../common/utils/JwtUtils.java` |
| `WMC` | `lwt-common/.../common/config/WebMvcConfig.java` |
| `PH` | `lwt-common/.../common/utils/PageHelper.java` |
| `GEH` | `lwt-common/.../common/exception/GlobalExceptionHandler.java` |
| `EC` | `lwt-common/.../common/exception/ErrorCode.java` |
| `BMC` | `lwt-server/src/main/resources/mapper/BookingMapper.xml` |
| `SMC` | `lwt-server/src/main/resources/mapper/SysUserMapper.xml` |

> 说明：`lwt-common` 的公共包实际为 `edu.scau.mis.lwt.common`，上表省略前缀只是为了排版。

---

## 1. 总览与数量统计

### 1.1 规模与基线

| 项目 | 数量 | 备注 |
|---|---:|---|
| Java 源文件 | 59 | `lwt-common` 12、`lwt-pojo` 15、`lwt-server` 32（不含 `target`） |
| Controller | 6 | Auth、Student、Coach、Admin、User、Notification |
| 后端端点 | **38** | 见 §2；核对全部 `@*Mapping` 共 44 个注解（含类级 `@RequestMapping` 6 个） |
| SQL 脚本 | 4 | `lwt.sql`、`schema.sql`、`migration_add_leave.sql`、`notification.sql` |
| 文档 | 3 | `API.md`（776 行）、`README.md`（128 行）、`TODO.md`（119 行） |
| 自动化测试 | **0** | 未发现 `src/test` 或 `*Test.java`；全部结论为静态审查，未运行验证 |

### 1.2 端点分布

| 访问控制 | 数量 | 端点 |
|---|---:|---|
| 公开（无 JWT） | 2 | `POST /auth/login`、`POST /auth/register` |
| 仅需登录（无 `@RequireRole`） | 8 | `GET /auth/info`、`POST /auth/profile`、`POST /user/online`、`POST /user/offline`、`GET /notifications`、`PUT /notifications/read/{id}`、`PUT /notifications/read-all`、`DELETE /notifications` |
| 学生 `@RequireRole("student")` | 8 | `/student/**` 全部 |
| 教练 `@RequireRole("coach")` | 8 | `/coach/**` 全部 |
| 管理员 `@RequireRole("admin")` | 12 | `/admin/**` 全部 |
| **合计** | **38** | |

- `@RequireRole` 只标注在 3 个 Controller 类上：`SCC:27`、`CCC:26`、`ACC:39`；**没有任何方法级 `@RequireRole`**。`AUC`、`UC`、`NC` 无角色注解，依赖 `JwtInterceptor` 统一要求登录。
- 拦截器白名单只有两个精确路径：`WMC:18-20` 仅排除 `/auth/login`、`/auth/register`，其余全部（包括 `/auth/info`、`/user/**`、`/notifications/**`）都要求 JWT。
- 未发现端点无鉴权（除有意公开的 login/register）；但 `PUT /notifications/read/{id}` 无归属校验（P2-4），`/student/coaches` 向学生回显密码哈希（P0-2），`DELETE /coach/schedule/{scheduleId}` 无归属校验（P1-6）。
- **路径冲突**：未发现。`/notifications/read-all` 与 `/notifications/read/{id}` 段数不同；`/coach/schedule`（POST）与 `/coach/schedule/{scheduleId}`（DELETE）方法不同；`/admin/venue`（POST/PUT）与 `/admin/venue/{id}`（DELETE）方法不同；无重复映射。

### 1.3 返回类型分布

| `Result<T>` 的 `data` | 端点数量 | 端点 |
|---|---:|---|
| `PageHelper<T>`（`pageNum/pageSize/total/list/pages`） | **8** | `/student/schedules`、`/student/bookings`、`/student/history`、`/coach/schedules`、`/coach/bookings`、`/admin/venues`、`/admin/coaches`、`/admin/students` |
| `List<T>`（未分页） | 5 | `/student/coaches`、`/admin/stats/venue`、`/admin/stats/coach`、`/admin/stats/student`、`GET /notifications` |
| `Void` | 20 | register、profile、cancel、leave、addSchedule、deleteSchedule、toggleSchedule、confirm、reject、handleLeave、addVenue、updateVenue、deleteVenue、addUser、recharge、online、offline、markRead、markAllRead、clearAll |
| `Map` | 2 | `/auth/login`（token/userId/userType）、`/admin/dashboard`（totalBookings/venueStats/coachStats） |
| `Long` | 1 | `POST /student/book/{scheduleId}`（bookingId） |
| `SysUser` | 2 | `GET /auth/info`、`GET /student/info` |
| 合计 | 38 | |

- `PageHelper` 实际字段为 `pageNum`、`pageSize`、`total`、`list`，另由 `getPages()` 计算 `pages`（`PH:9-31`），**没有 `data` 数组的旧返回**。分页接口默认 `pageNum=1, pageSize=10`（如 `SCC:49-50`）。**`API.md` 完全没有记载分页**（§3.1 D2-D6）。
- 业务失败也返回 `Result`（HTTP 状态通常仍为 200），`code` 可能是 400/401/403/404/500/1001/1003/1005；详见 P1-12、P2-2。

### 1.4 关键结论（先看这五条）

1. **P0：任意匿名用户可通过 `POST /auth/register` 自选 `userType=admin` 获得管理员权限**（`SUI:65-73`，且 `README:47`、`API.md:122,130` 明确把 admin 列为可注册类型）。
2. **P0：密码安全链断裂**——`/student/coaches`、`/admin/coaches`、`/admin/students` 直接返回 `SysUser`，包含 `password` 的 MD5 哈希；`/admin/user` 又直接保存明文密码（且这样的用户实际上无法登录）；默认账号口令公开且 MD5 无盐。
3. **P0：JWT 密钥硬编码在 `JU:23`，`application.yml:41-43` 的 `jwt.*` 从未被绑定；Redis 中写入的 `user:token:{id}` 从不校验**。拿到源码即可伪造任意 `userId/userType=admin` 的 token；登出/改密/禁用均不能吊销 token。
4. **P0：预约冲突检测名不副实**。实际只检查“同一学生 + 同一教练 + 时间重叠”；**不检查同一排课被多人预约（无容量/无 scheduleId 维度锁）、不检查同一场地冲突、不检查学生同时段预约不同教练**。README/API 声称的场地冲突与“该学生同一时间是否已有其他预约”均未实现。
5. **P1：并发与状态机防护覆盖不全**。`booking_lock:{studentId}` 只锁学生且事务提交前就释放；`reject/cancel/leave/handleLeave` 完全无锁；状态更新是 `updateById` 无条件写；退款/充值用“读-改-写”；`leave/handleLeave` 的通知在事务提交前发送；`processExpiredBookings` 的 `@Transactional` 因自调用失效且仅由查询触发。`TODO.md:69-71` 的“高并发防护/过期自动结算已完成”不能成立。

> 完整问题清单见 §4，共 **28 条：P0 × 5、P1 × 12、P2 × 11**。

---

## 2. 端点总表（38 个）

> 角色说明：`公开`=白名单；`登录`=任意有效 JWT、无角色注解；`student/coach/admin`=类级 `@RequireRole`。返回均外层包 `Result<T>`，下表只写 `data` 类型。“分页”列标明是否 `PageHelper`。

### 2.1 Auth（`AUC`，`@RequestMapping("/auth")`，无类级角色注解）

| # | 方法 | URL | 参数 | `data` 返回 | 角色/鉴权 | 备注（文件:行） |
|---:|---|---|---|---|---|---|
| 1 | POST | `/auth/login` | Body `LoginDTO{username,password}` | `Map{token,userId,userType}` | 公开 | `AUC:42-52`；`SUI:37-55`。登录写 Redis `user:token:{id}` 并置 `user_online:{id}`；未检查 `status`；`password` 为 null 时 NPE→500；未限流 |
| 2 | POST | `/auth/register` | Body `RegisterDTO{username,password,nickname,phone,userType}` | `Void` | 公开 | `AUC:59-63`；`SUI:58-74`。`userType` 无白名单（可 admin/任意串）；密码 MD5 无盐；无参数校验；先 count 后 insert 有唯一键竞态 |
| 3 | GET | `/auth/info` | 无（`@RequestAttribute userId`） | `SysUser`（password 置 null） | 登录（无角色） | `AUC:70-73`；`SUI:77-84`（`setPassword(null)`）。**API/README 把它列为“无需登录”，实际需 Bearer**（`WMC:18-20`） |
| 4 | POST | `/auth/profile` | Query `nickname?`、`phone?`（不是 body） | `Void` | 登录（无角色） | `AUC:82-96`。**API/README 未记载**；无长度/格式校验 |

### 2.2 Student（`SCC`，`@RequireRole("student")`）

| # | 方法 | URL | 参数 | `data` 返回 | 角色/鉴权 | 备注（文件:行） |
|---:|---|---|---|---|---|---|
| 5 | GET | `/student/schedules` | Query `date?`(yyyy-MM-dd)、`coachId?`、`pageNum=1`、`pageSize=10` | `PageHelper<ScheduleVO>` | student | `SCC:45-52`；`CSI:116-133`。过滤过去时段与 `status=1`；不校验教练/场地状态；仅按 `startTime` 排序；`bookedCount` 为 N+1 且按教练+日期+起止时间统计 |
| 6 | POST | `/student/book/{scheduleId}` | Path `scheduleId` | `Long`（bookingId） | student | `SCC:71-75`；`BSI:68-152`。返回 msg“预约请求已提交”；冲突检测/锁问题见 P0-5、P1-1；不校验排课是否已过期 |
| 7 | GET | `/student/bookings` | Query `date?`、`pageNum=1`、`pageSize=10` | `PageHelper<BookingVO>` | student | `SCC:83-90`；`BSI:447-458`。查询时触发 `processExpiredBookings`；状态权重 SQL 排序（`BSI:455`） |
| 8 | GET | `/student/history` | Query `pageNum=1`、`pageSize=10` | `PageHelper<BookingVO>` | student | `SCC:97-103`；`BSI:473-481`。仅 `completed`；**分页版没有 ORDER BY**（与 API“按时间倒序”不符，P2-8） |
| 9 | POST | `/student/cancel/{bookingId}` | Path `bookingId` | `Void` | student | `SCC:112-116`；`BSI:245-261`。只禁止 `confirmed`；`completed/rejected/no_confirm/leave_pending` 均可被改为 `cancelled`，其中 `leave_pending` 不退课时（P1-2） |
| 10 | POST | `/student/leave/{bookingId}` | Path `bookingId`；Query `reason`（必填） | `Void` | student | `SCC:125-131`；`BSI:263-301`。仅 `confirmed` 可申请；`scheduleDate > today` 自动 `+1` 课时并 `cancelled`；否则（含今天/过去）`leave_pending` 并推教练；无结束时间校验；提前请假不发通知；退款非原子 |
| 11 | GET | `/student/coaches` | 无 | `List<SysUser>`（未分页） | student | `SCC:137-140`；`SUI:107-113`。仅 `status=1`，但**返回完整 `SysUser`，含 `password` 哈希、phone 等**（P0-2） |
| 12 | GET | `/student/info` | 无 | `SysUser`（password 置 null） | student | `SCC:147-150`；`SUI:77-84` |

### 2.3 Coach（`CCC`，`@RequireRole("coach")`）

| # | 方法 | URL | 参数 | `data` 返回 | 角色/鉴权 | 备注（文件:行） |
|---:|---|---|---|---|---|---|
| 13 | POST | `/coach/schedule` | Body `ScheduleDTO{coachId?,venueId,scheduleDate,startTime,endTime}` | `Void` | coach | `CCC:40-46`；`CSI:44-67`。`coachId` 强制取自 JWT；冲突只查“同教练+同场地”（P1-5）；无日期/起止时间/存在性校验；无事务/锁 |
| 14 | GET | `/coach/schedules` | Query `date?`、`pageNum=1`、`pageSize=10` | `PageHelper<ScheduleVO>` | coach | `CCC:54-61`；`CSI:135-147`。查自己全部排课（含禁用）；按日期+开始时间排序 |
| 15 | DELETE | `/coach/schedule/{scheduleId}` | Path `scheduleId` | `Void` | coach | `CCC:68-72`；`CSI:153-169`。**无归属校验**；仅查该教练该日 `pending`（不是该时段，也不查 `confirmed`）；硬删除（P1-6） |
| 16 | PUT | `/coach/schedule/{scheduleId}/toggle` | Path `scheduleId`；Query `enable`（boolean，必填） | `Void` | coach | `CCC:81-88`；`CSI:175-205`。有归属校验；仅启用时查同教练冲突，**不查场地**（P1-5） |
| 17 | GET | `/coach/bookings` | Query `date?`、`pageNum=1`、`pageSize=10` | `PageHelper<BookingVO>` | coach | `CCC:96-103`；`BSI:460-471`。触发过期处理；状态权重 SQL 排序 |
| 18 | POST | `/coach/confirm/{bookingId}` | Path `bookingId` | `Void` | coach | `CCC:111-115`；`BSI:154-211`。`booking_update:{id}` 30s 锁；`pending→confirmed`；CAS 扣 1 课时（`SMC:19-23`）；afterCommit 推学生；不校验时间/学生状态（P1-7） |
| 19 | POST | `/coach/reject/{bookingId}` | Path `bookingId` | `Void` | coach | `CCC:123-127`；`BSI:213-243`。`pending→rejected`；**无锁**、无条件更新；afterCommit 推学生 |
| 20 | POST | `/coach/handle-leave/{bookingId}` | Path `bookingId`；Query `action`（`approve`/`reject`，必填） | `Void` | coach | `CCC:136-142`；`BSI:303-343`。仅 `leave_pending`；approve 退 1 课时+`cancelled`，reject→`confirmed`；**无锁**；通知在事务内、`updateById` 之前（P1-2/P1-3/P1-4） |

### 2.4 Admin（`ACC`，`@RequireRole("admin")`）

| # | 方法 | URL | 参数 | `data` 返回 | 角色/鉴权 | 备注（文件:行） |
|---:|---|---|---|---|---|---|
| 21 | GET | `/admin/venues` | Query `pageNum=1`、`pageSize=10` | `PageHelper<Venue>` | admin | `ACC:58-64`。返回全部状态场地 |
| 22 | POST | `/admin/venue` | Body `Venue`（id/name/location/status/createTime 均可传） | `Void` | admin | `ACC:71-76`。强制 `status=1`；无校验/查重；实体直接绑定（mass assignment） |
| 23 | PUT | `/admin/venue` | Body `Venue` | `Void` | admin | `ACC:83-87`。`updateById` 任意字段；可改 id/status/createTime；无校验 |
| 24 | DELETE | `/admin/venue/{id}` | Path `id` | `Void` | admin | `ACC:94-98`。硬删除，不检查 booking/coach_schedule 引用；**API/README 未记载**；删后 dashboard 可能 NPE（P1-10） |
| 25 | GET | `/admin/coaches` | Query `pageNum=1`、`pageSize=10` | `PageHelper<SysUser>` | admin | `ACC:104-112`。`user_type=coach AND status=1`；**回显 password 哈希**（P0-2）；禁用的教练不可见 |
| 26 | GET | `/admin/students` | Query `pageNum=1`、`pageSize=10` | `PageHelper<SysUser>` | admin | `ACC:118-126`。同上（student）；回显 password 哈希 |
| 27 | POST | `/admin/user` | Body `SysUser`（非 DTO；可传 id/status/remainingHours/deleted/password 等） | `Void` | admin | `ACC:133-137`。`save(user)` **不 MD5** → 存明文，且按明文输入无法通过登录的 MD5 比对；可自设角色/课时（P0-3） |
| 28 | POST | `/admin/recharge` | Body `RechargeDTO{userId,hours}` | `Void` | admin | `ACC:144-148`；`SUI:86-105`。仅学生；**hours 可为负数/0/超大**；剩余课时“读-改-写”；写 `recharge_record`（amount=0、remark 空） |
| 29 | GET | `/admin/dashboard` | Query `startDate?`、`endDate?`（yyyy-MM-dd） | `Map{totalBookings,venueStats,coachStats}` | admin | `ACC:157-201`。统计 `confirmed+completed`；逐条查学生/教练/场地（N+1）；`groupingBy` 按昵称（null 则 NPE）；不触发过期处理（P1-10） |
| 30 | GET | `/admin/stats/venue` | Query `startDate?`、`endDate?` | `List<VenueStatsVO>`（未分页） | admin | `ACC:209-214`；`BMC:6-19`。SQL `GROUP BY`；`status IN ('confirmed','completed')`；`INNER JOIN venue`；不触发过期处理 |
| 31 | GET | `/admin/stats/coach` | Query `startDate?`、`endDate?` | `List<CoachStatsVO>`（未分页） | admin | `ACC:222-227`；`BMC:22-35`。同上；`INNER JOIN sys_user` 不滤 `deleted` |
| 32 | GET | `/admin/stats/student` | Query `startDate?`、`endDate?` | `List<StudentStatsVO>`（未分页） | admin | `ACC:235-240`；`BMC:38-51`。同上 |

### 2.5 User（`UC`，`@RequestMapping("/user")`，无角色注解）

| # | 方法 | URL | 参数 | `data` 返回 | 角色/鉴权 | 备注（文件:行） |
|---:|---|---|---|---|---|---|
| 33 | POST | `/user/online` | 无（`@RequestAttribute userId`） | `Void` | 登录（无角色） | `UC:39-43`；`NSI:52-54`。`SET user_online:{id}=1 EX 86400` |
| 34 | POST | `/user/offline` | 无（`@RequestAttribute userId`） | `Void` | 登录（无角色） | `UC:54-58`；`NSI:57-59`。`DEL user_online:{id}` |

### 2.6 Notification（`NC`，`@RequestMapping("/notifications")`，无角色注解）

| # | 方法 | URL | 参数 | `data` 返回 | 角色/鉴权 | 备注（文件:行） |
|---:|---|---|---|---|---|---|
| 35 | GET | `/notifications` | 无（`userId` 来自 JWT） | `List<Notification>`（未分页） | 登录（无角色） | `NC:20-23`；`NSI:134-140`。按 `create_time DESC` 取本人全部；无分页/上限；**依赖 `notification` 表，而 `schema.sql`/`lwt.sql` 未建该表**（P1-11） |
| 36 | PUT | `/notifications/read/{id}` | Path `id` | `Void` | 登录（无角色） | `NC:25-29`；`NSI:142-148`。**无归属校验，可标记任意用户的通知**（P2-4）；无存在性校验 |
| 37 | PUT | `/notifications/read-all` | Body 可选 `Map`（**未使用**） | `Void` | 登录（无角色） | `NC:31-39`。拉全量后逐条 `markAsRead`（N+1）；`n.getIsRead() == 0` 自动拆箱，null 时 NPE |
| 38 | DELETE | `/notifications` | 无 | `Void` | 登录（无角色） | `NC:41-45`；`NSI:150-155`。按 `user_id` 硬删除本人全部通知 |

### 2.7 鉴权覆盖核对结论

- **无缺 `@RequireRole` 的越权入口**（Student/Coach/Admin 均为类级注解，`JI:43-53` 先方法后类生效）；`AUC/UC/NC` 无角色注解属“任意登录”，不是匿名。
- **越权/归属缺口**：`DELETE /coach/schedule/{scheduleId}`（P1-6）、`PUT /notifications/read/{id}`（P2-4）；`DELETE /admin/venue/{id}` 无引用校验（P2-10）。
- **无路径冲突**；无公开的 `/admin/**` 绕过（除 JWT 伪造，P0-4）。
- `JwtInterceptor` 放行所有 `OPTIONS`（`JI:21-23`），配合 `WMC:24-30` 的 CORS（P2-3）。
- 未发现 SQL 注入点：统计 XML 全部 `#{}`，`wrapper.apply` 用 `{0}/{1}` 占位、`wrapper.last` 仅拼接静态常量（`BSI:455,468`）。

---

## 3. 文档—代码差异表

> 判定列：`差异`=文档与代码不符；`文档背书缺陷`=文档描述与代码一致但该行为本身是安全/业务缺陷；`一致`=已核对无误（仅列关键项）。

### 3.1 `API.md` 与代码

| # | 文档位置 | 文档说法 | 代码实际（证据） | 判定/影响 |
|---:|---|---|---|---|
| D1 | `API.md:36-41`、`145-148` | “Auth 认证模块（无需登录）”下含 `GET /auth/info` | `WMC:18-20` 只排除 login/register；`AUC:70-73` 取 `@RequestAttribute("userId")`，无 token 直接 401 | 差异。前端若按“公开”调用 `/auth/info` 会 401；README:45-48 同样错误 |
| D2 | `API.md:164-183` | `/student/schedules` 响应 `data` 为**数组**，无 `pageNum/pageSize` | `SCC:45-52` 返回 `PageHelper<ScheduleVO>`；`PH:9-31`；默认 `pageNum=1,pageSize=10` | 差异。分页契约未文档化，按旧示例解析会失败（P1-12） |
| D3 | `API.md:204-219` | `/student/bookings`、`/student/history` 只有 `date`，响应未提分页 | `SCC:83-103` 均分页；`BSI:447-481` | 差异（同上） |
| D4 | `API.md:291-299`、`332-341` | `/coach/schedules`、`/coach/bookings` 只有 `date` | `CCC:54-61,96-103` 均分页 | 差异（同上） |
| D5 | `API.md:385-387`、`410-415` | `/admin/venues`、`/admin/coaches`、`/admin/students` 无分页说明 | `ACC:58-64,104-126` 均分页 | 差异（同上） |
| D6 | `API.md:218` | 上课历史“按时间倒序” | 分页版 `BSI:473-481` **无任何 ORDER BY**；有排序的 `getHistory(Long)`（`BSI:438-445`）未被 Controller 调用 | 差异。分页/翻页顺序不稳定 |
| D7 | `API.md:225` | “取消 pending 状态的预约。已 confirmed 的预约不可取消” | `BSI:255-260` 只拦 `confirmed`；`completed/rejected/cancelled/no_confirm/leave_pending` 都能被改成 `cancelled` | 差异 + 数据完整性缺陷（P1-2） |
| D8 | `API.md:236-243` | 请假只分“日期 > 今天”“日期 == 今天” | `BSI:280-289` 的 `else` 覆盖 `<= today`（含过去日期）；不校验 `endTime`；未来自动取消时不发任何通知 | 差异/边界漏洞（P1-7、P1-4） |
| D9 | `API.md:250-252` | `/student/coaches` 取“状态正常的教练列表” | `SUI:108-113` 确实过滤 `status=1`，但 `SCC:137-140` 原样返回 `SysUser`，含 `password` 哈希与手机号 | 文档未提示泄漏；P0-2 |
| D10 | `API.md:266-276`、`657-662` | 设置排课时：同教练冲突、同场地冲突、时间重叠都要检测 | `CSI:46-57` 查询条件是 `coach_id = X AND venue_id = Y AND 时间重叠`；**同教练异场地、同场地异教练均检测不到** | 差异 + 业务缺陷（P1-5） |
| D11 | `API.md:302-314` | 删除“自己设置的时段”；“该时段已有 pending 预约不允许删” | `CCC:68-72` 未传 coachId；`CSI:154-169` 无归属校验；pending 按 `coachId+scheduleDate`（整天，不限时段）统计，不查 `confirmed`；`removeById` 硬删 | 差异 + 越权（P1-6）；TODO:117 自认 |
| D12 | `API.md:309-314`、`332-341`、`343-354` | 出现两个“### 3.3 删除排课时段”和两个“### 3.5”（预约列表/接收预约） | 纯文档重复/编号错乱；实际接口见 `CCC` 与 API 速查表 | 文档卫生（P2-9） |
| D13 | `API.md:391-404`、`385-387` | 场地新增/更新参数仅 name/location/status；未记载删除 | `ACC:71-87` 直接绑定完整 `Venue`（可传 id/createTime 等）；`ACC:94-98` 有 `DELETE /admin/venue/{id}` | 差异 + 未记录端点；mass assignment（P2-10） |
| D14 | `API.md:417-425`、`94` | 新增用户传 `password`，登录说明“明文，后端MD5加密” | `ACC:133-137` `save(user)` **不加密**；只有 login/register 做 MD5（`SUI:46-49,67`） | 差异 + P0-3。管理员用明文口令创建的用户无法登录；同时口令明文落库 |
| D15 | `API.md:518,555,592` | 三个统计的 `usageCount/classCount` 是“已确认的预约数” | `BMC:10,26,42` 都是 `status IN ('confirmed','completed')`；与 4.4 dashboard 的“confirmed + completed”（`ACC:166`）一致 | 差异（P1-10） |
| D16 | `API.md:644` | `leaveReason` “仅 leave_pending/leave 状态有值” | `BSI:277-287` 无论提前还是当天请假都先写 `leaveReason/leaveTime`；提前请假最终是 `cancelled` 也带值 | 差异（P2-9） |
| D17 | `API.md:650-655` | 预约冲突：学生同一时间是否已有其他预约；场地同一时间是否被其他学生预约 | `BSI:94-103` 只查 `student_id + 同一 coach_id + 日期 + 时间重叠 + pending/confirmed`；**无场地查询、无容量/同一 schedule 多人检查、无不同教练冲突检查**；`if (count>0)` 只限制“同学生同教练” | 差异 + P0-5（核心） |
| D18 | `API.md:657-662` | 设置排课冲突：教练冲突 + 场地冲突 + 时间重叠 | 同 D10（`CSI:46-57`）；`toggle` 也只查教练（`CSI:185-200`） | 差异 + P1-5 |
| D19 | `API.md:664-672` | 查询预约列表时自动处理过期；`confirmed→completed`、`pending→no_confirm`、`leave_pending→completed` | 条件与目标状态确实如此（`BSI:345-384`），但仅学生/教练列表触发；`dashboard`/三统计不触发（`ACC:157-240`）；无定时任务；`processExpiredBookings` 自调用导致 `@Transactional` 失效 | 文档描述“查询触发”成立，但覆盖不全/非事务（P1-8） |
| D20 | `API.md:712-718` | 端点只有 `http://localhost:8080/ws`（SockJS） | `WSC:62-67` 同时注册 `/ws`（SockJS）与 `/ws-native`（原生 WS，供小程序） | 差异；`/ws-native` 未记载 |
| D21 | `API.md:720-756` | WS 只有 2 个频道、2 种消息（`BOOKING_NEW`、`BOOKING_CONFIRMED`） | 实际 6 种：`BOOKING_NEW`、`BOOKING_CONFIRMED`、`BOOKING_REJECTED`、`LEAVE_NEW`、`LEAVE_APPROVED`、`LEAVE_REJECTED`（`NSI:62-132`），分布在同样的 2 个频道 | 差异；前端/文档遗漏 4 种事件 |
| D22 | `API.md:732,746,776` | 新预约“且教练在线”才推；“确认且学生在线”才推；“后端推送前检查 `isUserOnline`，在线才推送” | `NSI:62-132` 六个 notify 方法均**无条件** `convertAndSend` + 落库；`isUserOnline` 只有定义和实现（`NSI:46-49`），全项目无调用（grep 仅 3 处） | 差异（P2-5） |
| D23 | `API.md:17-24`、`21` | code：401=未登录/token失效、403=无权限、404=资源不存在、500=服务器错误 | 无 token→401（`JI:27-29`）；**JWT 无效/过期→1005**（`JI:58-60`、`EC:20`）；登录用户不存在→1001、密码错→1003（`EC:16-18`、`SUI:42-49`）；缺参/坏 JSON/日期格式错→通用 500（`GEH:18-22`）；**凡经 `GlobalExceptionHandler` 处理的业务/系统异常，HTTP 均为 200**（`GEH:12-22` 未设 `@ResponseStatus`/`ResponseEntity`；未映射 URL 的容器级 404 除外） | 差异（P1-12、P2-2） |
| D24 | `API.md:122,130`；`README:47` | 注册 userType 可为 student/coach/admin | `SUI:65-73` 原样写入，甚至任意字符串；`RegisterDTO:34-37` 无校验 | 文档背书缺陷（P0-1） |
| D25 | `API.md:272` | `coachId` “必填 是（从token获取）” | `CCC:41-43` 无条件用 JWT 的 userId 覆盖 body；body 中 coachId 非必填且被忽略（`ScheduleDTO:19`） | 差异/自相矛盾；无校验 |
| D26 | `API.md:163-164` 等 | 未记载 `/auth/profile`、`/notifications*`、`DELETE /admin/venue/{id}`、`/ws-native` | `AUC:82-96`、`NC:13-45`、`ACC:94-98`、`WSC:66-67` | 差异（未记录端点） |
| D27 | `API.md:1-32` | Base URL / `Authorization: Bearer <token>` / 统一响应 | `server.port: 8080`（`application.yml:1-2`）；`JI:25-33` 接受带或不带 `Bearer ` 前缀的 token；统一 `Result` 成立 | 基本一致（前缀容忍未记载，非风险） |

### 3.2 `README.md` 与代码

| # | 文档位置 | 文档说法 | 代码实际（证据） | 判定/影响 |
|---:|---|---|---|---|
| R1 | `README:45-48` | “Auth (public)”含 `GET /auth/info` | 实际需 JWT（`WMC:18-20`、`AUC:70-72`） | 差异（同 D1） |
| R2 | `README:47` | 注册可指定 `userType: student/coach/admin` | 实际允许且未限制（`SUI:65-73`） | 文档背书 P0-1 |
| R3 | `README:50-57` | Student 接口清单：coaches/schedules/book/bookings/history/cancel/info | 缺 `POST /student/leave/{bookingId}`（`SCC:125-131`，API 已列）；未提任何列表分页参数 | 差异（清单过时） |
| R4 | `README:59-64` | Coach 接口仅 schedule/schedules/delete/bookings/confirm | 缺 `PUT .../toggle`、`POST /coach/reject/{bookingId}`、`POST /coach/handle-leave/{bookingId}`（`CCC:81-88,123-127,136-142`）；未提分页 | 差异 |
| R5 | `README:66-74` | Admin 接口仅 venues/venue/coaches/students/user/recharge/dashboard | 缺 `DELETE /admin/venue/{id}`（`ACC:94-98`）与 `/admin/stats/venue|coach|student`（`ACC:209-239`）；未提分页 | 差异 |
| R6 | `README:76-95` | 快速开始只执行 `mysql -u root -p < sql/schema.sql`；配置只列 MySQL/Redis | `schema.sql` **不建 `notification` 表**（`schema.sql:1-86`，表定义只在 `notification.sql:4-13`）；未说明还需 `notification.sql`、也不应再跑 `migration_add_leave.sql`；未列 RabbitMQ（`application.yml:18-32`）；且登录本身依赖 Redis（`SUI:52`、`AUC:49`） | 差异 + 初始化不可用（P1-11） |
| R7 | `README:28`、`113-120` | 冲突检测覆盖 venue/coach/student time；预约时检查 4 项（含“场地该时段是否已被占用”） | 实际仅“同学生+同教练”一项（`BSI:94-103`）；场地冲突、同 schedule 容量、跨教练冲突均无；`README:119` 的第 4 步不存在 | 差异 + P0-5 |
| R8 | `README:124` | 技术栈 MyBatis-Plus **3.5.5** | 三个 pom 都是 **3.5.7**：`lwt-server/pom.xml:42`、`lwt-common/pom.xml:30`、`lwt-pojo/pom.xml:31`；Spring Boot 3.2.5 一致（`pom.xml:8`） | 差异（低） |
| R9 | `README:126` | Redis（token storage） | token 只写不读：`SUI:52` 写 `user:token:{id}`，全项目无读取方；鉴权只用 JWT 本地验签（`JI:36-41`）；Redis 实际用于 `user_online` 与锁 | 差异/误导；P0-4 |
| R10 | `README:104-111` | 默认账号 admin/admin123、coach1/coach2/coach123、student1/student2/student123 | 已用 PowerShell 计算 MD5 核对：admin123=`0192023a…f18b500`、coach123=`0521f0…fddb419`、student123=`ad6a28…167e1a0`，与 `schema.sql:74-79`、`lwt.sql:117-121` 完全一致 | **一致（可登录）**；但也说明默认口令是公开的（P0-2） |
| R11 | `README:32-41` | Admin “Manage users (add coaches/students)” | 只有 `POST /admin/user`，且明文入库、不能登录；**没有更新/禁用用户、重置密码接口**；`status` 字段实际不可管理（只能改库） | 差异/功能缺口（P0-3、P2-10） |

### 3.3 `TODO.md` 与代码

| # | 文档位置 | TODO 说法 | 代码实际（证据） | 判定/影响 |
|---:|---|---|---|---|
| T1 | `TODO:21` | `BookingNotificationListener` 处理多种通知类型（`NEW_BOOKING`、`BOOKING_CONFIRMED` 等） | 只监听 `booking.notify.queue` 并调用 `sendBookingNotification`（`BC:69-99`）；MQ 只在“新预约”发送（`BSI:130-139`）；实际类型是 `BOOKING_NEW`（`NSI:64`），不是 `NEW_BOOKING`；确认/拒绝/请假无 MQ | 差异（P2-6） |
| T2 | `TODO:28` | 重试“最多 3 次，指数退避 3s→6s→10s” | `application.yml:28-31`：`max-attempts: 3`、`initial-interval: 3000`、`multiplier: 2`、`max-interval: 10000`。含义是**总尝试 3 次（首次 + 2 次重试）**，间隔 3s、6s；10s 上限永远到不了 | 差异（P2-7） |
| T3 | `TODO:35` | 事务提交后才触发通知（`afterCommit`） | 只有 book（`BSI:118-142`）、confirm（`186-205`）、reject（`231-242`）用 afterCommit；**leave（`BSI:291-297`）与 handleLeave（`BSI:324-337`）在事务内、`updateById` 之前**发送并吞异常 | 差异（P1-4） |
| T4 | `TODO:66-67` | 请假退课时（提前/同意）自动退 1 课时；“原子性”只写 deductHours | 退课时是 `student.getRemainingHours() + 1` 后 `updateById`（`BSI:282-285,318-321`），**不是原子 SQL**；只有扣减有 CAS（`SMC:19-23`、`BSI:179-182`） | 部分差异；退款并发丢失更新（P1-3） |
| T5 | `TODO:70` | 预约锁 `booking_lock:{studentId}` 3s；确认锁 `booking_update:{bookingId}` 30s | 键与 TTL 正确（`BSI:71-72,157-158`）；但 book 的锁在 `finally`（`BSI:149-151`）——**早于 `@Transactional` 提交**释放；confirm 用 afterCompletion（`BSI:200-203`）正确；**reject/cancel/leave/handleLeave 无锁** | 部分成立但防护不足（P1-1、P1-2） |
| T6 | `TODO:71` | `processExpiredBookings()` 查询时自动结算 | 仅学生/教练列表调用（`BSI:394,413,439,449,462,475`）；`@Transactional` 标注在 `BSI:345`，但由同类方法调用（如 `BSI:449`）→ 代理不生效、无事务；dashboard/三统计不调用；无调度 | 部分成立；P1-8 |
| T7 | `TODO:78` | `booking` 新增 `start_time/end_time/leave_reason/leave_time`（`migration_add_leave.sql`） | `schema.sql:50-57` 已包含这四个字段；`lwt.sql:24-38` 已含 `leave_reason/leave_time`、但不含 `start_time/end_time`；`migration_add_leave.sql:8-15` 试图加四列 → 对 `schema.sql` 立即重复列报错；对 `lwt.sql` 第一段成功、第二段重复 `leave_reason` 报错 | 差异（P1-11） |
| T8 | `TODO:86` | JWT 携带角色；`JwtInterceptor` 解析 `userType` 校验 | 成立（`JU:55-61`、`SUI:51`、`JI:40-51`）；但角色来自 token 且不查库，改角色/禁用后旧 token 仍有效；且可自注册 admin（P0-1、P1-7） | 成立但不充分 |
| T9 | `TODO:89` | `addSchedule` 的 coachId 从 JWT 获取 | 成立（`CCC:41-43`，覆盖 body） | 一致 |
| T10 | `TODO:90-92` | Admin/Student/Coach 均标注 `@RequireRole` | 成立（`ACC:39`、`SCC:27`、`CCC:26`）；但 `/auth/register` 可造 admin（P0-1） | 一致但不充分 |
| T11 | `TODO:99` | `PageHelper<T>` 字段 `pageNum/pageSize/total/pages/list` | 实际 `pages` 是计算 getter（`PH:26-31`），不是字段，但 Jackson 会输出 `pages`；其余成立 | 基本一致 |
| T12 | `TODO:100-108` | 8 个列表接口已分页，默认 1/10 | 8 个确实分页（见 §2）；但 `API.md` 完全未同步；`/student/coaches`、统计、通知未分页（TODO 未声称） | 成立；文档未同步（P1-12） |
| T13 | `TODO:109` | 预约列表状态权重排序下沉到 SQL（`ORDER BY CASE status`） | 学生/教练预约分页 SQL 有（`BSI:455,468`）：`leave_pending=0 < pending=1 < confirmed=2 < 其他=3`；**history 没有**（`BSI:479`）；非分页重载仍在 Java 里排序（`BSI:402-407,421-426`，`weight` 定义 `BSI:430-435`，权重一致），但 Controller 不再调用 | 部分成立（P2-8） |
| T14 | `TODO:117` | 待办：`deleteSchedule` 归属校验缺失 | 确实仍缺失（`CCC:68-72`、`CSI:154-169`）；且 pending 检查范围/confirmed 检查也有问题 | 一致（自认）；P1-6 |
| T15 | `TODO:25` | 微信 Mock，`touser` 写死 `OPENID`，未对接真实 openId | 成立（`WX:78-83,139`）；`sys_user`/`notification` 也没有 openId 字段 | 一致；P2-6 |
| T16 | `TODO:51` | 当天请假→`leave_pending` 并推教练 | 成立（`BSI:289-297`）；提前请假（`281-288`）不发任何通知 | 部分成立（P2-6） |
| T17 | `TODO:58` | 推送 `LEAVE_APPROVED` / `LEAVE_REJECTED` | 成立（`NSI:99-120`、`BSI:326,334`） | 一致（但事务时机错，P1-4） |
| T18 | `TODO:77` | 完整状态枚举 | 代码/API/schema 基本一致（`schema.sql:53`）；`leave` 已不再产生；`lwt.sql:30` 注释仍是旧枚举 | 基本一致；SQL 旧注释（P1-11） |
| T19 | `TODO:28` 后半 | 重试耗尽转死信队列 | DLX/DLQ 配置成立（`RMC:78-117`）；但 `DeadLetterListener` 消费并正常返回→自动 ACK，仅打日志，消息不保留（`DLL:27-39`） | 部分成立；P2-7 |
| T20 | `TODO:27` | Redis 幂等 `notify_record:{bookingId}` | 成立（`BC:72-97`，TTL 24h，成功后写入）；仅覆盖 MQ/微信；WS/DB 通知无幂等 | 一致但不覆盖全部（P2-7） |
| T21 | `TODO:41`、`116` | 小程序 WS/微信待接；前端分页待适配 | 属前端范围，未审查；后端分页已上、API 文档未更新（与 T12 一致） | 不判定 |

### 3.4 差异汇总

- **契约级差异（会直接导致前端对接失败）**：8 个分页接口的返回结构与参数在 `API.md` 完全缺失（D2-D5）；`/auth/info` 鉴权描述错误（D1）；`history` 排序（D6）；错误码/HTTP 状态（D23）；`/student/coaches` 安全语义（D9）。
- **文档背书的安全缺陷**：注册可 admin（D24/R2）。
- **文档与实现的业务规则不一致**：取消状态（D7）、预约冲突四项（D17）、排课冲突（D10/D18）、统计口径（D15）、在线才推送（D22）。
- **初始化文档不可执行出完整环境**：R6、T7、P1-11。

---

## 4. 问题清单（P0 / P1 / P2）

> 每条包含：等级、判定（确认/疑似）、证据、影响、建议。编号与 §1.4、§8 一致。除非特别说明，均为**确认**（源码可直接证明）；SQL 运行结果为**静态推断**（未执行数据库）；WS/MQ 运行期行为在“不确定项”单列。

### P0 — 阻断级（上线/交付前必须修复）

#### P0-1 公开注册可自选 `admin`（垂直提权）
- **判定**：确认。
- **证据**：`AUC:59-63` 公开 `/auth/register`；`SUI:58-74` 直接把 `registerDTO.getUserType()` 写入 `SysUser.userType`，无白名单、无 `student` 默认值；`RegisterDTO:34-37` 无校验；`README:47`、`API.md:122,130` 明示 admin 可注册；`JI:40-51` 仅信任 token 中的 `userType`。
- **影响**：任何匿名请求 `POST /auth/register {"username":"x","password":"x","userType":"admin"}` 成功后登录即获得 admin token，可访问全部 `/admin/**`（任意充值、创建用户、改场地、看统计），并可通过 `/admin/user` 继续造号；整套 `@RequireRole` 被绕过。
- **建议**：注册仅允许 `student`（教练/管理员由受控流程创建），服务端白名单校验并拒绝其他值；`RegisterDTO.userType` 改为服务端固定或枚举校验；补充“匿名注册 admin 必须失败”的集成测试。

#### P0-2 密码哈希通过列表接口泄漏；默认口令为公开 MD5 无盐
- **判定**：确认（泄漏）；口令破解难度为推断。
- **证据**：
  - `/student/coaches`：`SCC:137-140` → `SUI:108-113` 返回 `List<SysUser>`，**无 `setPassword(null)`**（对比 `SUI:82` 的 `/auth/info` 和 `/student/info` 有置空）。
  - `/admin/coaches`、`/admin/students`：`ACC:104-126` 直接返回分页 `SysUser` 实体，同样含 `password`。
  - 默认账号与口令公开在 `README:104-111`；`schema.sql:74-79`、`lwt.sql:117-121` 存的是无盐 MD5；登录算法 `SUI:46-49` 也是无盐 MD5。
- **影响**：任意学生即可拿到全部教练的密码哈希与手机号；管理员还能从 `/admin/coaches`、`/admin/students` 拿到全部教练/学生的哈希。MD5 无盐 + 默认口令公开，hash 可直接撞库/离线爆破；默认 `admin123` 等若未改，任何读者可登录管理员。属于凭据泄漏 + 弱口令存储的组合风险。
- **建议**：所有对外返回用户对象改为专用 VO（字段白名单：id、username、nickname、phone、userType、remainingHours、status、createTime），**永不返回 password/deleted**；实体 `SysUser.password` 加 `@JsonIgnore` 兜底；升级为 BCrypt/Argon2 加盐哈希并迁移种子数据；强制首次改密；立即轮换默认口令。

#### P0-3 `/admin/user` 明文保存口令，且新建用户无法登录；实体直接绑定（mass assignment）
- **判定**：确认。
- **证据**：`ACC:133-137` `sysUserService.save(user)`，`SysUser` 的 `password` 原样入库；无 `DigestUtils`、无 `@Transactional`、无重复用户/角色校验；登录 `SUI:46-49` 对输入做 MD5 后与库中值比较。请求体直接是 `SysUser`（`SysUser:16-75`），可传 `id`、`userType`、`remainingHours`、`status`、`deleted`、`createTime`。
- **影响**：① 管理员按 API 文档传明文口令（如 `123456`）创建的用户，库中保存 `123456`，登录时比较 `md5("123456")` → **永远登录失败**（只能由管理员直接填 MD5 才能用）；② 口令以明文落库，DBA/备份/泄漏即暴露；③ 可批量创建 admin、任意设定课时/状态/逻辑删除标记；④ 用户名重复时依赖 DB 唯一键抛 SQL 异常 → 500。
- **建议**：`addUser` 改用 `AdminUserCreateDTO`（username/password/nickname/phone/userType、`@Valid`），服务端强制 `userType ∈ {student, coach}`（或明确受控），统一走 `register` 的加密逻辑；禁止客户端传 id/remainingHours/status/deleted；重复用户名返回 400；密码策略与加密升级同 P0-2。

#### P0-4 JWT 密钥硬编码、`jwt.*` 配置未绑定、Redis token 只写不校验
- **判定**：确认（代码）；token 伪造利用为明确路径、未实际运行验证。
- **证据**：`JU:23` `private static final String SECRET = "lwt-secret-key-2026-very-long-string-for-security";`；`JU:28` 过期时间硬编码 24h；`application.yml:41-43` 的 `jwt.secret/expiration` 全项目无任何 `@Value`/`@ConfigurationProperties` 引用（grep 仅 yml 与 `JwtUtils` 类名）；`SUI:52` 写 `user:token:{id}`，全项目无读取（grep 仅此一处）；`JI:35-41` 只做 JWT 本地验签，不比对 Redis、不查 `sys_user`；`JI:40-51` 的 `userType` 直接取自 token。
- **影响**：① 任何能看到源码/仓库的人可自行签发 `{userId:任意, userType:"admin"}` 的 HS256 token，直接访问 `/admin/**` 与任意 `/student|coach/**`，无需注册/登录；② 修改 `application.yml` 的 `jwt.secret` 完全无效，误以为已轮换；③ 登出、改密、禁用、删除用户、改角色后旧 token 24h 内全部有效；④ `user:token:` 是“看似有会话管理、实际没有”的死代码。
- **建议**：密钥移入环境变量/密钥管理（`${JWT_SECRET}`，无默认值启动失败）；绑定 `@ConfigurationProperties("jwt")`，启动校验最小长度；`JwtInterceptor` 至少校验 `user:token:{id}` 与当前 token 一致，或引入 `jti` + Redis 黑名单/版本号；禁用/改角色/改密时删除 token；缩短有效期 + 刷新机制；立即更换当前已暴露的密钥并强制所有已签发 token 失效。

#### P0-5 预约冲突检测核心规则缺失：同一 schedule 可多人预约，场地/跨教练/学生冲突不检查
- **判定**：确认（源码）；未运行并发/业务验证。
- **证据**：`BSI:94-103` 唯一冲突查询为：
  `student_id = ? AND coach_id = 当前排课教练 AND schedule_date = ? AND status IN ('pending','confirmed') AND start_time < 排课end AND end_time > 排课start`。
  - **无 `schedule_id` 维度、无容量/人数限制**：同一 `scheduleId` 可以被任意多个学生 `save` 成功（`BSI:105-113` 直接 insert；`bookedCount` 之后可 >1，`CSI:227-233`）。
  - **无场地冲突**：从未用 `venue_id` 做冲突查询（仅 `booking.setVenueId`，`BSI:108`）；同一场地同一时段被别的教练/学生占用仍可预约。
  - **无同学生跨教练冲突**：查询强制 `coach_id = schedule.coachId`；学生同一时间可约不同教练。
  - **无教练时间冲突**：`addSchedule` 允许同教练同时段不同场地（`CSI:46-57` 同时要求 coach+venue），因此同一教练可被两个 schedule 同时占用并都被确认。
  - `README:28,113-120`、`API.md:650-655` 声称的“场地冲突/学生其他预约”均未实现；`README:119` 的第 4 项不存在。
  - 此外 `book` 不校验排课日期是否已过、不校验教练/场地 `status`（`BSI:78-92`）；`confirm` 也不复核这些。
- **影响**：核心业务“1 对 1 时段预约”不成立——同一时段/场地/教练可被重复确认，多个学生被扣课时而教练无法同时授课；`bookedCount` 与统计被放大；与 README 宣传的冲突检测完全不符；前端/测试若按文档验收会失败。
- **建议**：先明确业务模型（1 对 1 还是容量 N）：
  - 若 1 对 1：对 `(coach_id, schedule_date, start_time)` 或 `schedule_id` 建唯一约束/容量字段；预约时以 `scheduleId` 加锁（Redis 锁键含 scheduleId 或 DB `SELECT ... FOR UPDATE`/唯一索引），在锁内检查该 schedule 已有有效预约数；同时在 DB 层约束 `(venue_id, schedule_date, start_time)`、`(coach_id, schedule_date, start_time)` 的占用；
  - 学生维度检查应覆盖所有教练与场地（`student_id + 日期 + 时间重叠 + 有效状态`，不限定 coachId）；
  - 补上 `leave_pending` 是否占用时段的产品决策；
  - 为冲突规则写并发集成测试（两学生抢同一 schedule、同学生抢不同教练、同教练两场地）。

### P1 — 高优先级（核心正确性/安全/可靠性）

#### P1-1 预约锁作用域过窄、释放早于事务提交、无 owner 校验
- **判定**：确认（并发语义为标准推断，未压测）。
- **证据**：`BSI:71-75` 锁键只有 `booking_lock:{studentId}`，TTL 3s；`BSI:149-151` `finally` 中 `redisTemplate.delete(lockKey)`；方法 `@Transactional` 在 `BSI:69`，Spring 事务代理在**方法返回后**才提交 → **锁在提交前释放**；`BSI:146-148` 异常路径也先删锁再等事务回滚；释放用无 owner token 的裸 `delete`，TTL 过期后可能误删他人新锁。
- **影响**：① 同一学生并发下单：请求 A 释放锁但事务未提交，B 进入后 `count` 读不到 A 的未提交数据（RR 隔离）→ 重复预约；② 不同学生并发抢同一 schedule 完全无互斥（叠加 P0-5）；③ 3s TTL 可能在慢事务中提前过期；④ 仅锁学生，不锁 schedule/venue。
- **建议**：锁粒度至少覆盖 `scheduleId`（以及学生/场地维度），或直接依赖 DB 唯一索引/行锁；加锁用 `SET key token NX PX`，释放用 Lua 比对 token；把“删除锁”放到事务 `afterCompletion`（参考 confirm 的 `BSI:200-203` 写法）；评估 TTL 与业务耗时；异常路径不要提前删锁。

#### P1-2 状态机无并发保护：只有 confirm 有锁；`updateById` 无条件写；`cancel` 允许非法状态流转
- **判定**：确认。
- **证据**：
  - 锁：`confirm` 有 `booking_update:{bookingId}`（`BSI:157-161`）；`reject`（`BSI:213-243`）、`cancel`（`245-261`）、`leave`（`263-301`）、`handleLeave`（`303-343`）均无锁；`confirm` 的锁也不会排斥这些操作。
  - 更新：全部 `updateById(booking)`（`BSI:177,228,260,300,342`），WHERE 只有主键，不带 `status` 条件；先 `getById` 再判断状态，存在 TOCTOU。
  - `cancel`：`BSI:255` 只排除 `confirmed`，可把 `completed/rejected/no_confirm/cancelled` 改为 `cancelled`；尤其是 `leave_pending` 改为 `cancelled` 时**不退课时**（学生已扣 1 课时）。
  - `handleLeave`：`BSI:313-315` 只判断 `leave_pending`；approve/reject 并发时两分支都可能读到 `leave_pending`。
  - 幂等：顺序重复调用 confirm/reject 第二次会因状态不符返回 400（非幂等成功语义，可接受但 API 未说明）；并发下无锁且条件更新，重复通知、重复退款计算、状态覆盖都可能发生。
- **影响**：① `confirm` 与 `reject` 并发：confirm 已扣课时后 reject 后写 → 最终 `rejected` 但课时已扣；或 confirm 后写 → 拒绝丢失；通知两边都发。② `confirm` 与 `cancel` 并发：最终 `cancelled` 但课时已扣（无退款）或取消丢失。③ `handleLeave` 的 approve 与 reject 并发：可能“退了课时但最终 confirmed”（免费课）或“cancelled 但未退课时”。④ 学生可把历史 `completed` / `rejected` 改成 `cancelled`，篡改历史与统计。⑤ 重复 reject/handleLeave 可重复通知。
- **建议**：所有状态迁移使用条件更新（`UPDATE booking SET status=新 WHERE id=? AND status=旧` 或 MyBatis-Plus 乐观锁/版本号），影响行数=0 则失败；统一对 `booking_update:{bookingId}` 或 DB 行锁串行化 confirm/reject/cancel/leave/handleLeave；`cancel` 只允许 `pending`（如产品允许 `leave_pending` 则须同时退款）；定义并测试状态迁移表。

#### P1-3 退款/充值“读-改-写”非原子；充值可传负数/0
- **判定**：确认。
- **证据**：`leave` 提前退款 `BSI:282-285`：`selectById → setRemainingHours(old+1) → updateById`；`handleLeave` approve `BSI:318-321` 相同；`recharge` `SUI:97-98` 相同；`updateById(user)` 写回整行（含旧密码/状态等）。无版本号/条件 SQL；`RechargeDTO.hours` 无 `@Min/@Positive`（`RechargeDTO:19-22`），`SUI:97` 直接 `+`。
- **影响**：① 并发确认扣减 + 请假退款/充值会丢失更新：例如余额 10，confirm 扣到 9，同时 leave 读旧值 10 写 11 → 最终 11（少扣 1）；② 同一学生两笔并发退款/充值只生效一笔；③ 管理员可传 `hours=-100` 把学生课时扣成负数/任意值（当前 `SUI:97` 无校验），或 `hours=0` 产生无意义记录；④ `remainingHours` 为 null 时 NPE→500。
- **建议**：退款/充值改为原子 SQL：`UPDATE sys_user SET remaining_hours = remaining_hours + #{delta} WHERE id=#{id} AND ...`（退款可加 `remaining_hours >= 0` 保护并限制上界）；`recharge` 校验 `hours > 0` 且设合理上限、`userId` 非空；退款与状态更新同事务；`remaining_hours` 设 `NOT NULL DEFAULT 0`。

#### P1-4 请假/审批通知在事务提交前发送且异常被吞（与 TODO “afterCommit”不符）
- **判定**：确认。
- **证据**：`leave`：`BSI:291-297` 在 `setStatus` 之后、`updateById(booking)`（`300`）之前，事务内调用 `notifyCoachLeaveRequest`，`catch(Exception)` 仅 warn；`handleLeave`：`BSI:324-337` 同理，通知在 `updateById`（`342`）之前；对比 book/confirm/reject 的 `TransactionSynchronization.afterCommit`（`118-142,186-205,231-242`）。
- **影响**：① 若随后 `updateById`/提交失败回滚，WS 通知已经发出（“幽灵通知”），教练/学生收到不存在的状态；② DB 通知写入参与当前事务，回滚时一并消失，但 WS 无法撤回；③ 通知异常被吞，DB 通知缺失无告警/重试；④ `leave` 提前请假分支（`281-288`）完全不通知教练/学生，教练不会知道学生已请假；⑤ 与 `TODO:35` 的“事务提交后才触发通知”明确不符。
- **建议**：与 book/confirm 一致，统一在 `afterCommit` 中发送 WS + 落库（或 outbox 表）；通知失败重试/告警；明确提前请假的业务通知对象（至少通知教练课时/排课变化）；`leave_pending` 的 `updateById` 应先于通知注册。

#### P1-5 排课冲突检测条件错误（coach AND venue），toggle 不查场地；缺时间/存在性校验；禁用资源仍可预约
- **判定**：确认。
- **证据**：`CSI:46-57` 与 `CSI:186-200` 都带 `.eq(coachId).eq(venueId)`（toggle 仅 `coachId`）。因此：同教练不同场地不冲突；同场地不同教练不冲突；只有“同教练 + 同场地”才冲突。`addSchedule` 无 `@Transactional`/锁、无 DB 唯一约束；不校验 `scheduleDate >= today`、`startTime < endTime`、`venueId` 存在且 `status=1`、时间是否合法。`CSI:45-67` 直接 `save`；`toggleSchedule` 启用时不查场地占用、不查日期。`getAvailableSchedules`（`CSI:116-129`）只过滤 `CoachSchedule.status=1`，不检查教练 `sys_user.status` 与 `venue.status`；`book`（`BSI:78-92`）同样只查 schedule.status 和剩余课时；`confirm` 不复核。`login` 不检查 `user.status`（`SUI:37-54`）。
- **影响**：① 教练可在同一时间被排到两个场地；② 同一场地同一时间可被多个教练占用；③ 可创建过去日期、`start>=end`、指向不存在/已停用场地的排课；④ 管理员把场地 `status=0` 或把教练禁用后，学生仍能在可预约列表看到并成功预约（禁用无效果）；⑤ 并发添加可能双双通过检查。
- **建议**：拆成两个独立检查：同教练任意场地重叠 + 同场地任意教练重叠（或按业务：场地 1-on-1 唯一）；增加 `startTime < endTime`、日期不早于今天、venue 存在且启用、教练启用校验；加 DB 约束/事务锁；`getAvailableSchedules`/`book`/`confirm` 校验教练与场地状态；`login` 与每次鉴权校验 `status=1`（见 P1-7）。

#### P1-6 `deleteSchedule` 无归属校验（越权）；删除条件按整天 pending 而非时段，且不查 confirmed
- **判定**：确认。
- **证据**：`CCC:68-72` 只传 `scheduleId`；`CSI:154-169` 未接收 `coachId`，`getById` 后直接删；`CSI:160-166` 的 pending 查询条件为 `coachId = schedule.coachId AND scheduleDate = schedule.scheduleDate AND status = 'pending'`（**不含 start/end/venue/scheduleId**）；`removeById`（`168`）硬删。`TODO:117` 自认归属校验缺失。
- **影响**：① 任意教练可删除其他教练的排课（越权、破坏排课）；② 同一天只要有任何 pending 预约（哪怕别的时段/场地），就会挡住删除（过度拦截）；③ 有 `confirmed` 预约的时段仍可被删除（学生已确认/已扣课时，教练排课却消失）；④ 检查与删除之间无锁/事务，`book` 可与删除交错，产生“排课已删但预约已建”；⑤ 删除后 `booking` 仍保留 coach/date/time 快照，但 `schedule` 不存在，后续展示/对账语义混乱。
- **建议**：`deleteSchedule(scheduleId, coachId)` 做归属校验（`getById` 后比较 `coachId`，或带 `coach_id` 条件删除）；删除条件按该 `scheduleId` 对应的 `date+start+end(+venue)` 检查，且同时覆盖 `pending/confirmed/leave_pending`（或改为逻辑删除/禁用，保留历史）；与 `book` 统一加锁；确认产品语义（已确认是否允许删）。

#### P1-7 时间/账号状态/角色失效校验缺失：可预约/确认已过期课程、禁用账号仍可登录、JWT 不查库
- **判定**：确认。
- **证据**：`book`（`BSI:78-92`）不校验 `scheduleDate/endTime` 与当前时间；`confirm`（`BSI:164-182`）不校验排课时段是否已结束（课时是否足够由 `deductHours` 的 CAS 兜底），`pending` 只要没被 `processExpiredBookings` 扫到就能确认并扣课时；`leave`（`BSI:280-289`）只比较日期、不比较 `endTime`（当天课程结束后仍可进入 `leave_pending`）；`login`（`SUI:37-54`）不检查 `user.status`；`JI:35-51` 不查 `sys_user` 的 status/角色/是否存在；`getCoaches` 过滤 status=1 但已签发 token 的禁用教练仍可调用 `/coach/**`；`getAvailableSchedules`/`book` 不校验教练/场地状态（见 P1-5）；`SMC:19-23` 的 `deductHours` 只带 `id` 与 `remaining_hours >= ?`，不检查 `deleted=0/status=1`，`@TableLogic` 逻辑删除的学生仍可被扣课时。
- **影响**：① 学生可用排课 ID 预约早已过去的时段；② 教练可对已结束且尚未被列表查询结算的 `pending` 确认，白扣学生课时；③ 禁用账号仍可登录并继续操作（`status` 字段形同虚设）；④ 改角色/删用户后旧 token 24h 内仍可越权（叠加 P0-4）；⑤ 当天课程结束后请假按 `leave_pending` 处理，随后查询即 `completed` 且不退款（与 `handleLeave` 审批时序相关，见 P1-8）。
- **建议**：`book`/`confirm`/`leave`/`handleLeave` 统一校验：排课/预约 `scheduleDate+endTime` 与当前时间的关系、`status`；`login` 与 `JwtInterceptor` 校验 `status=1` 且角色与 token 一致（或 token 版本号）；过期状态由定时任务/DB 条件更新兜底；补充过去时段、禁用账号、改角色等负向测试。

#### P1-8 `processExpiredBookings`：`@Transactional` 自调用失效、GET 触发写、覆盖不全、无调度、`leave_pending` 过期不退课时
- **判定**：确认（事务代理语义为标准行为；未运行）。
- **证据**：`BSI:345-346` 标注 `@Transactional`，但只由同类 `getStudentBookings/getCoachBookings/getHistory`（`BSI:394,413,439,449,462,475`）内部调用，Spring 代理不拦截 → 无事务；每次调用 `updateBatchById`（`360,372,384`）分批执行，中途失败会部分更新。`getStudentBookings(...page)` 等 3 个分页方法（`BSI:448,461,474`）本身无 `@Transactional`；`getStudentBookings` 的写操作发生在 **HTTP GET** 请求中（`SCC:83,97`、`CCC:96`）。覆盖：只在这些列表触发；`AdminController` dashboard/stats（`ACC:157-240`）不调用；无 `@Scheduled`/启动任务。`leave_pending` 到期 `BSI:374-384` 直接 `completed`，**不退课时**（`API.md:622,672` 确实如此描述，但与“请假未获批准”的直觉/资金公平冲突，且取决于是否先有人查询）。
- **影响**：① 过期结算依赖“有人打开列表”；管理员看统计/看板时数据可能是旧的（`confirmed` 过期仍计入使用次数，`pending` 过期仍 pending）；② GET 产生写副作用，幂等/缓存/只读副本不友好；③ 事务失效 → 三类状态部分成功部分失败；④ `leave_pending` 过期不走退款：教练未处理时学生被扣课时且状态 `completed`（按文档是设计，但产品风险高）；⑤ 与 `handleLeave` 存在竞态：先查询→`completed`（不退）；先审批→`cancelled`（退），结果取决于是否有人刷新列表。
- **建议**：把过期结算做成独立 Bean 的 `@Transactional` 方法 + `@Scheduled` 定时任务（如每分钟），或 DB 条件更新；GET 只读；`leave_pending` 过期策略明确（建议自动退款→`cancelled`，或至少通知）；`handleLeave` 与过期任务用同一状态条件更新互斥；统一 `LocalDate.now()` 的时区（`ZoneId` 显式）。

#### P1-9 WebSocket 仅校验 CONNECT，未授权 SUBSCRIBE/SEND；可订阅/伪造他人通知
- **判定**：确认（SUBSCRIBE 无授权）；SEND 伪造为潜在风险（Spring simple broker 行为，需运行验证）。
- **证据**：`JCI:25-48` 只在 `StompCommand.CONNECT` 校验 JWT 并设置 Principal；其它命令（SUBSCRIBE/SEND/UNSUBSCRIBE）直接 `return message`（`47`）；`WSC:46-49` `enableSimpleBroker("/topic")`，且没有 `setUserDestinationPrefix`/目的地权限拦截；`JCI:31-32` 只验 JWT、不查 role/status/Redis。
- **影响**：① 任意已登录用户（如学生）可订阅 `/topic/coach/{任意id}`、`/topic/student/{任意id}`，实时窃取其他用户的预约/请假通知（IDOR；ID 为自增可枚举）；② 若 simple broker 接受客户端直接 SEND `/topic/...`，任意登录用户可向他人伪造 `BOOKING_CONFIRMED`/`LEAVE_APPROVED` 等推送（前端据 `type` 弹窗/刷新）；③ CONNECT 后角色/禁用状态变化不能撤销；④ 只校验 CONNECT 的 `Authorization` 头，无 token 时返回 ERROR 帧的实际断连效果需集成验证（见 §7）。
- **建议**：在 `preSend` 中对 `SUBSCRIBE` 校验目标 destination 属于当前 Principal：`/topic/coach/{id}` 仅 `id == userId` 且角色 coach，`/topic/student/{id}` 仅 `id == userId` 且角色 student；或改为 `convertAndSendToUser` + user destination 点对点；拦截/禁止客户端 SEND 到 `/topic/**`；CONNECT 时查库校验 status/role；写 WS 安全测试（学生订阅教练 topic 必须被拒）。

#### P1-10 统计口径/一致性：文档说 confirmed，实际 confirmed+completed；未来预约/过期未结算/leave_pending 过期被计入；dashboard 与 SQL 统计不一致且可 NPE
- **判定**：确认。
- **证据**：
  - `BMC:10,26,42` 与 `ACC:166` 都统计 `confirmed + completed`；`API.md:518,555,592` 写成“已确认的预约数”（与 4.4 的 confirmed+completed 自相矛盾）。
  - 未过滤 `scheduleDate/endTime < now`，也未调用过期处理：未来已确认预约、当天尚未上的课都计入“使用次数/上课次数”；过期未结算的 `confirmed` 仍计入；`leave_pending` 过期后被置为 `completed`（`BSI:381-384`）也计入，尽管学生未上课。
  - `ACC:174-188`：逐条 `getById` 查学生/教练/场地（N+1）；`ACC:191-198` 用 `Collectors.groupingBy(BookingVO::getVenueName/CoachName)`，若 `venue` 已被 `DELETE /admin/venue/{id}` 硬删（`ACC:94-98`）、教练逻辑删除（`@TableLogic`，`SysUser:74-75`）或昵称/名称为 null，会得到 null key → **NPE**（`GEH` 返回 500）；而 SQL 统计用 `INNER JOIN`（`BMC:9,25,41`）直接排除这些记录，且不滤 `sys_user.deleted`，两套口径结果不同。
  - dashboard 按昵称分组（同名合并），SQL 按 `coach_id/student_id/venue_id` 分组（`BMC:17,33,49`），同名教练/学生结果也不同。
- **影响**：看板/三个统计不能反映真实“已上课”数据：未来/未上/过期未结算都被算作使用；客户/管理员决策误导；删场地后看板 500；两个入口数据对不上；数据量大时 N+1 性能差；同名用户被合并。
- **建议**：先定义统计口径（建议仅 `completed`，或 `confirmed` 且已过结束时间；明确退款/过期/请假）；统一用一套 SQL 聚合（按 id group，`LEFT JOIN`/过滤 deleted）或统一 service；dashboard 改为 SQL `GROUP BY` 或至少处理 null 并去 N+1；在统计前执行过期结算（定时任务）；`API.md` 同步口径；补空数据/删场地/同名测试。

#### P1-11 SQL 初始化脚本不一致，按 README 无法一键得到完整可运行环境
- **判定**：确认（脚本内容核对）；运行结果未实测，见 §5。
- **证据**：`schema.sql:1-86` 只有 5 张表（sys_user/venue/coach_schedule/booking/recharge_record），**无 `notification`**；`lwt.sql:1-145` 同样只有 5 张表且 `booking` 无 `start_time/end_time`（`lwt.sql:24-38`）、状态注释陈旧（`lwt.sql:30`）；`notification.sql:1-13` 是唯一建 `notification` 的脚本，却无 `USE lwt`/`IF NOT EXISTS`；`migration_add_leave.sql:8-15` 加 4 列，但 `schema.sql:50-57` 已有 4 列、`lwt.sql:33-34` 已有 leave 两列 → 迁移与两张基础脚本都不兼容；`README:78-81` 只让跑 `schema.sql`。
- **影响**：① 按 README 初始化：登录与主预约流程可跑（前提 Redis 运行），但 `/notifications` 必然 500，所有通知落库失败（多数被 catch 吞掉，WS 仍发）→ 通知中心/历史通知不可用；② 若改用 `sql/lwt.sql`：`booking` 缺 `start_time/end_time`，MyBatis-Plus 查询 `Booking` 全部字段时 SQL 报 `Unknown column`，预约相关接口全部 500（登录不受影响）；③ 执行迁移：schema 路径第一句就报重复列；lwt.sql 路径第一段加 start/end 成功、第二段因 `leave_reason` 已在 lwt.sql 中而报错（前半已生效）；④ `notification.sql` 按 `mysql < sql/notification.sql` 会因未选库报错（需 `mysql lwt < ...`）；⑤ `schema.sql` 无 `DROP/IF NOT EXISTS`，重复执行失败；⑥ 默认账号口令哈希验证正确（§5），但默认口令公开（P0-2）。
- **建议**：统一为一份幂等、完整的 `schema.sql`（含 `notification`、全部列、`CREATE DATABASE IF NOT EXISTS`、`DROP TABLE IF EXISTS` 或 `CREATE TABLE IF NOT EXISTS`）；或拆分为 `schema.sql` + 按序执行且幂等的 `migration_*.sql`；删除/重写已过时的 `lwt.sql` 或明确标注为“仅历史样例数据”；`notification.sql` 加 `USE lwt` + `IF NOT EXISTS`；README 写清执行顺序与 Redis/RabbitMQ 前置；增加 CI 用干净 MySQL 跑一遍脚本 + 登录/预约/通知 smoke test。

#### P1-12 API 契约文档严重落后：分页、鉴权、错误码、状态行为与实现不符
- **判定**：确认（详见 §3.1）。
- **证据**：8 个列表接口在 `API.md` 中仍是数组示例、无 `pageNum/pageSize`（D2-D5）；`history` 声称倒序但分页实现无 ORDER BY（D6）；`/auth/info` 标“无需登录”（D1）；`cancel` 描述（D7）；统计口径（D15）；错误码/HTTP 状态（D23）；`API.md` 仍把 admin 列为可注册（D24）；重复 3.3/3.5 章节（D12）；未记载 `/auth/profile`、`/notifications*`、`DELETE /admin/venue/{id}`、`/ws-native`（D26）；README 接口清单缺 leave/toggle/reject/handle-leave/admin delete/stats（R3-R5）；`TODO:116` 自己承认前端还需从 `data` 数组改 `data.list`。
- **影响**：前端、测试、小程序按 `API.md`/`README` 对接会直接失败（把 `data` 当数组、不传分页、调 `/auth/info` 不带 token、按 confirmed 口径断言统计、按旧状态机断言取消/请假），是本次交付最可能的联调阻塞源；文档还公开背书 admin 自注册与默认口令。
- **建议**：以代码为准重写 `API.md`（或生成 OpenAPI/Swagger 并以此为唯一契约）：补全 38 个端点、分页结构 `data{pageNum,pageSize,total,pages,list}`、默认值、角色、错误码（含 1001/1003/1005、HTTP 200）、WS 6 类消息与 `/ws-native`、通知/个人资料/删场地；删除重复章节；README 接口清单与启动步骤同步；加“文档-代码一致性”检查（如 springdoc + 契约测试）。

### P2 — 中低优先级（加固、体验、可维护性）

#### P2-1 凭据与配置卫生：构建产物含明文 DB 密码；源码默认 root/123456；登录无限流/用户枚举
- **判定**：确认（文件内容）；`target/` 是否入库不确定（`.gitignore:2` 忽略，见 §7）。
- **证据**：`lwt-server/target/classes/application.yml:10-11` 为 `username: root` / `password: Shb…`（明文，与 `src` 的 `${DB_USERNAME:root}/${DB_PASSWORD:123456}` 不同，见 §7）；`application.yml:10-11` 默认 `root/123456`；`SUI:37-54` 无失败次数限制/锁定/验证码；用户不存在（1001）与密码错（1003）返回不同 code → 可枚举用户名；`SUI:46,67` 用平台默认字符集 `getBytes()` 做 MD5（非 ASCII 口令可能随平台/部署漂移）。
- **影响**：本地构建产物泄露真实数据库口令；默认弱口令可能被沿用到部署；暴力破解/撞库无阻力；用户名枚举便于定向攻击；非 ASCII 口令存在跨环境不一致风险。
- **建议**：清理/轮换 `target/classes/application.yml` 中真实口令（并确认历史提交/制品中无残留）；源码默认值改为空并强制环境变量；登录失败统一提示、限流/锁定；MD5 换 BCrypt（`BCryptPasswordEncoder`，显式 UTF-8）；全仓库 secret 扫描。

#### P2-2 输入校验与错误响应不统一：无 `@Valid`/validation 依赖，缺参/坏 JSON/错误日期/空密码→500；分页无边界
- **判定**：确认。
- **证据**：三个 pom 均无 `spring-boot-starter-validation`/`jakarta.validation`；DTO 无任何约束注解（`LoginDTO:12-22`、`RegisterDTO:12-37`、`ScheduleDTO:14-39`、`RechargeDTO:12-22`）；Controller 无 `@Valid`；`SUI:46,67` 对 `password` 直接 `getBytes()`；`@DateTimeFormat` 解析失败、缺 `@RequestParam`、`@RequestBody` 非法 JSON 均抛非 `BusinessException` → `GEH:18-22` 返回 `code=500,msg="System error"`；`pageNum/pageSize` 无 `@Min`/上限，MyBatis-Plus 对 `size<0` 可能不分页（全表返回，需确认版本行为）。
- **影响**：客户端参数错误被报成服务器错误，排障困难；null 密码/空 body 导致 500；大 `pageSize`/负值可能拖垮数据库；与 API 的 400 参数错误约定不符。
- **建议**：引入 validation starter，DTO 加 `@NotBlank/@Size/@Pattern/@Positive` 等；Controller 加 `@Valid`；增加 `MethodArgumentNotValidException`/`MissingServletRequestParameterException`/`HttpMessageNotReadableException`/`MethodArgumentTypeMismatchException` 处理器映射 400；分页参数 `@Min(1)` + `pageSize` 上限（如 100）；异常响应统一错误码。

#### P2-3 CORS / WebSocket 来源全开且允许凭据
- **判定**：确认。
- **证据**：`WMC:24-30` `allowedOriginPatterns("*")` + `allowCredentials(true)` + 全部方法/头；`WSC:63-67` 两个端点均 `setAllowedOriginPatterns("*")`。
- **影响**：任意站点可带凭据跨域调用 API（当前 token 在 Header 通常由 JS 显式带，风险取决于前端存储方式；若用 Cookie 则直接 CSRF/跨站读取）；WS 允许任意 Origin 建连，放大 P1-9（跨站页面可借用户 token 连接并订阅他人 topic）。
- **建议**：配置白名单 Origin（前端域名/小程序），生产禁用通配；`allowCredentials(true)` 仅在确需 Cookie 时开启；WS 端点同样限定 Origin。

#### P2-4 通知接口：`markRead` 越权、无分页/上限、`read-all` 自动拆箱风险
- **判定**：确认。
- **证据**：`NC:25-29` 只传 `id`，`NSI:142-148` 直接 `updateById`，不校验 `user_id`；`NC:20-23` 返回全部通知、无分页/limit；`NC:31-39` 先查全部再逐条更新（N+1），`n.getIsRead() == 0` 自动拆箱（虽然写入路径 `NSI:41` 置 0，DB 默认 0，但历史/手工数据 null 时 NPE）；`NC:31-33` 接收未使用的 `body`。
- **影响**：任意登录用户可把他人通知标已读（低危 IDOR）；通知量大时列表/已读全量操作性能差；空 `isRead` 可能 500。
- **建议**：`markRead(id, userId)` 带 `user_id` 条件更新或先查归属；通知列表分页/限制条数；`read-all` 用单条 `UPDATE ... SET is_read=1 WHERE user_id=? AND is_read=0`；移除无用 body；`is_read` 设 `NOT NULL DEFAULT 0`。

#### P2-5 在线状态与推送：`isUserOnline` 是死代码，文档“在线才推”不成立；多标签页/登录自动在线带来状态偏差
- **判定**：确认（死代码/always push）；多标签页为疑似。
- **证据**：`NSI:46-49` 实现 `isUserOnline`，但 `NSI:62-132` 六个 notify 均直接 `convertAndSend` + `saveNotification`，未调用；grep 全项目调用点为 0；`AUC:45-50` 登录即置在线（不区分角色）；`WEL:31-38` 任一 session 断开即 `setUserOffline`，无连接计数；`API.md:776` 声称以 `isUserOnline` 为判断依据。
- **影响**：离线用户也会收到 WS 帧（无订阅者时被 broker 丢弃，但 DB 通知会落库，这正是通知中心需要的）；文档误导“在线才推”；多标签页关一个就把在线标记清掉（当前因未使用 `isUserOnline` 无实际影响，一旦启用会误判）；登录即在线使“在线”语义失真。
- **建议**：要么删除 `isUserOnline` 及其文档/清理在线机制，要么在推送前真正使用并定义“在线”的用途（如仅在线才推 WS、离线发微信）；WebSocket 会话计数（`user_online:{id}` 计数或 Set）后再清除；登录不直接置在线，由 WS CONNECT 置在线、DISCONNECT 清除。

#### P2-6 MQ 通知覆盖面与微信实现：只覆盖新预约；文案/目标对象矛盾；`OPENID` 占位；无超时/缓存
- **判定**：确认（代码）；微信返回格式为外部行为、推断。
- **证据**：仅 `BSI:130-139` 发 MQ（`ROUTING_BOOKING_NEW`）；`BC:69-99` 只处理 `BookingMessage` 并调用 `sendBookingNotification`；confirm/reject/leave/approve 无 MQ；`TODO:21` 声称处理 `NEW_BOOKING`、`BOOKING_CONFIRMED` 等多种；`WX:139` `touser="OPENID"`；`WX:144-146` 文案“您有一个新预约 / 等待教练确认”（学生视角），但接口注释（`WeChatNotificationService:21-24`）说“发送新预约的通知给教练”，`BookingMessage` 同时含 coachId/studentId，目标对象不明确；`sys_user`/`notification` 无 openId 字段（`schema.sql:7-19`、`notification.sql:4-13`）；`WX:78-83` 配置为空时直接 return（mock 成功，不触发重试）；`WX:60` `new RestTemplate()` 未设置连接/读取超时；`WX:110-118` 每次发送都重新取 access_token、不缓存；`WX:93` 用 `response.contains("\"errcode\":0")` 判断成功（空格/字段顺序变化会误判失败）。
- **影响**：离线学生/教练只能依赖 DB 通知（且当前 schema 缺表），确认/拒绝/请假无微信兜底；微信真实对接后需要额外开发（openId 存储/绑定、touser、模板字段）；无超时会阻塞 MQ 消费线程，重试机制无法及时触发；token 频繁获取易触发微信限流；成功判断脆弱导致重复发送/误重试。
- **建议**：明确通知矩阵（事件 × 接收人 × WS/DB/微信）；为 `sys_user` 增 `open_id` 并在微信侧真实绑定；MQ 按事件类型或独立路由扩展；消息体带通知类型；`RestTemplate` 配超时（如 3s/5s）；access_token 缓存 Redis（提前刷新）；用 JSON 解析判断 `errcode`；mock 模式下明确返回“未真实发送”并通过配置开关隔离。

#### P2-7 重试/死信语义与可靠性：`max-attempts=3` 是总尝试 3 次；DLQ 被消费后仅打日志即 ACK 丢弃；无 outbox/发布确认
- **判定**：确认（配置/代码）；RabbitMQ 死信路由行为按 Spring AMQP 标准语义推断，未运行。
- **证据**：`application.yml:24-32`：`retry.enabled=true, max-attempts=3, initial-interval=3000, multiplier=2, max-interval=10000, default-requeue-rejected=false`；`RMC:78-84` 为 `booking.notify.queue` 配 DLX/DLQ；`DLL:27-39` 监听 `booking.notify.dlq` 且正常返回 → 自动 ACK，消息从 DLQ 删除，只留下日志；`TODO:28` 称“最多 3 次，3s→6s→10s”；`BSI:130-139` 在 afterCommit 内发 MQ，`catch` 仅 `log.error`（无重试/落库/补偿）；无 publisher confirms、无本地消息表/outbox。
- **影响**：① 实际是“首次 + 2 次重试”，与 TODO 的“3 次重试”不一致，间隔只有 3s、6s；② 死信只存在于日志，无法按文档“管理员人工处理/重新投递”；③ 若 RabbitMQ 暂时不可用，新预约的微信通知永久丢失（WS/DB 不受影响）；④ `afterCommit` 中 MQ 发送成功但 DB 通知已失败等组合无补偿。
- **建议**：把重试语义写清（`max-attempts` 总次数 vs 重试次数），按需调整；DLQ 不要自动 ACK 消费——保留消息（或转发到持久化表/告警），另设人工重放工具；生产开启 publisher confirms + returns，或引入 outbox 表（同事务写，定时投递）；监控 DLQ 数量与发送失败日志。

#### P2-8 查询/代码质量：历史分页无排序；可预约列表只按 `startTime` 排；非分页重载是死代码；`getStudents` 未使用；N+1
- **判定**：确认。
- **证据**：`BSI:474-481` 无 `ORDER BY`；`BSI:438-445`、`BSI:392-409`、`BSI:411-428`、`CSI:75-94`、`CSI:102-113` 的非分页重载未被 Controller 调用（`SCC/CCC` 调 3 参/4 参版本）；非分页版 Java 排序 `BSI:402-407,421-426` 与 SQL 排序 `BSI:455,468` 重复维护；`CSI:129` 可预约列表仅 `orderByAsc(startTime)`，跨日期时不是按日期排序；`SUI:115-121` `getStudents()` 无调用；`BSI:483-505`、`CSI:212-237`、`ACC:178-188` 存在 N+1。
- **影响**：历史翻页顺序不稳定/可能与“倒序”不符；预约列表跨天顺序奇怪（前端可能自行排序）；死代码增加后续改动误改风险；列表性能随数据量线性下降。
- **建议**：分页历史加 `orderByDesc(createTime/scheduleDate)`；可预约列表按 `scheduleDate, startTime` 排序；删除未用重载/`getStudents` 或明确保留用途；VO 组装改批量查询（`IN`）或 SQL JOIN 映射。

#### P2-9 文档完整性与卫生：重复章节、未记录端点/字段、README/TODO 过时
- **判定**：确认。
- **证据**：`API.md` 重复 3.3（`302-314`）与 3.5（`332-354`）；`API.md` 无 `/auth/profile`、`/notifications*`、`DELETE /admin/venue/{id}`、`/ws-native`、`LEAVE_NEW/LEAVE_APPROVED/LEAVE_REJECTED/BOOKING_REJECTED` 消息格式；`BookingVO.leaveReason` 描述（D16）；`README` 接口清单缺 leave/toggle/reject/handle-leave/delete venue/stats（R3-R5），技术栈版本错（R8），Redis token 描述错（R9）；`TODO` 的 `NEW_BOOKING`、重试次数、afterCommit、多类型通知均与实现不符（T1-T3、T19）；`API.md:607` 仍列 `leave` 状态（schema 仍保留，代码不产生）。
- **影响**：维护者/前端/测试容易被误导；交付文档与实现可信度下降。
- **建议**：见 P1-12；另建议在 CI 中校验端点清单与 `API.md`/OpenAPI 同步，清理重复章节与过时 TODO 勾选项。

#### P2-10 管理员/场地/用户管理健壮性：删场地无引用检查；无禁用/编辑用户接口；`status` 字段不可管理
- **判定**：确认。
- **证据**：`ACC:94-98` `removeById` 无 booking/coach_schedule 引用检查；`ACC:71-87` 直接绑定 `Venue`，可改 id/createTime/status；无 `PUT /admin/user`、无禁用/重置密码/改角色接口；`ACC:104-126` 列表只查 `status=1`，被禁用用户从列表消失且无法管理；`ACC:71-76` 新增场地不校验 name 非空/重复；`ACC:58-64` 场地列表不滤 status（admin 可看，合理）；`README:32-41` 却称 Admin 可 “Manage users”。
- **影响**：删除有预约的场地 → 历史预约/看板异常（P1-10）；管理员无法在系统内禁用违规用户/改角色/重置密码（只能改库），`status` 与 `deleted` 的登录/鉴权检查又缺失（P1-7）；运营能力与文档不符。
- **建议**：场地删除改为逻辑删除或先校验无有效预约；补用户管理接口（列表可按 status、更新 status/角色/重置密码），并与登录/鉴权校验闭环；对请求体使用 DTO + 字段白名单。

#### P2-11 工程性：零自动化测试；`target` 构建产物与源码不同步；README 未列中间件前置
- **判定**：确认。
- **证据**：无 `src/test`/`*Test.java`（三个模块）；`lwt-server/target/classes/application.yml` 与 `src` 的 datasource 账号密码不同（target 10-11 行明文 `root`/`Shb…`，src 10-11 行为 env 占位）；target `controller/*.class` 时间戳早于/不同于源（如 AuthController.class 2026-06-29，部分 2026-08-09），说明构建产物陈旧；README “Quick Start”仅列 DB/Redis 配置，未提 RabbitMQ 与启动前置（`application.yml:18-32`）；`.gitignore:2` 忽略 `target/`。
- **影响**：无回归/并发/契约测试，P0/P1 问题无法被自动发现；直接运行旧 `target` 可能行为与源码不一致或带旧凭据；新环境按 README 起不来或功能不全。
- **建议**：补最小集测试：鉴权/角色（含注册 admin 负例）、预约冲突（同一 schedule 并发、跨教练/场地）、状态机并发（confirm/reject/cancel/leave/approve）、SQL 初始化与登录/通知 smoke、WS 订阅授权；`mvn clean` 重建并清理含密钥的 target；README 明确 MySQL/Redis/RabbitMQ 版本与启动顺序、初始化脚本顺序；把密钥扫描/依赖扫描纳入 CI。

---

## 5. SQL 脚本一致性结论（含初始化可运行性判断）

> 未执行任何数据库命令；以下“报错/失败”为按脚本内容与 MySQL 8 语法推断（标注“静态”），建议在干净 MySQL 8.0 上实测确认。

### 5.1 表/字段与实体对照

| 表 | 实体（字段） | `schema.sql` | `lwt.sql` | `migration_add_leave.sql` | `notification.sql` | 结论 |
|---|---|---|---|---|---|---|
| `sys_user` | `SysUser`：id/username/password/nickname/phone/userType/remainingHours/status/createTime/updateTime/deleted（`SysUser:21-75`，含 `@TableLogic deleted`） | `schema.sql:7-19` 完整（含 deleted） | `lwt.sql:98-112` 完整（含 deleted） | 无 | 无 | **一致** |
| `venue` | `Venue`：id/name/location/status/createTime（`Venue:21-43`） | `schema.sql:22-28` 完整 | `lwt.sql:127-134` 完整 | 无 | 无 | **一致** |
| `coach_schedule` | `CoachSchedule`：id/coachId/venueId/scheduleDate/startTime/endTime/status/createTime（`CoachSchedule:23-60`） | `schema.sql:31-42` 完整 | `lwt.sql:53-65` 完整 | 无 | 无 | **一致** |
| `booking` | `Booking`：id/studentId/coachId/venueId/scheduleDate/startTime/endTime/status/createTime/confirmTime/leaveReason/leaveTime（`Booking:23-80`） | `schema.sql:45-60` **完整**（含 start/end/leave_*） | `lwt.sql:24-38` **缺 `start_time`、`end_time`**；已有 `leave_reason`/`leave_time`；状态注释旧 | `migration_add_leave.sql:8-15` 加四列 | 无 | **不一致（关键）**：lwt.sql 与实体/MyBatis-Plus 不兼容 |
| `recharge_record` | `RechargeRecord`：id/userId/hours/amount/remark/createTime（`RechargeRecord:14-26`） | `schema.sql:63-71` 完整 | `lwt.sql:83-92` 完整 | 无 | 无 | **一致** |
| `notification` | `Notification`：id/userId/type/title/content/bookingId/isRead/createTime（`Notification:10-26`） | **无此表** | **无此表** | 无 | `notification.sql:4-13` 唯一建表 | **不一致（关键）**：按 README 初始化后 `NotificationMapper` 全部失败 |

补充：
- `schema.sql:53` 状态注释含全部状态（含已废弃 `leave`）；`lwt.sql:30` 只有 `pending / confirmed / cancelled / leave`，是旧注释，不影响 DDL 但会误导。
- `lwt.sql` 的 booking 数据（`lwt.sql:43-47`）没有 start/end 值（因为列不存在）；即使后续补列，这些历史行 `start_time/end_time` 为 NULL → `processExpiredBookings` 对“当天”记录的条件要求 `end_time IS NOT NULL`（`BSI:354,366,378`），同日旧记录永远不会自动过期；冲突查询的时间比较也不匹配。新 schema 新建的数据不受影响（`book` 会写 times，`BSI:110-111`）。
- `notification.sql` 的 `type` 注释（`:7`）只列 5 种，缺代码实际会写入的 `BOOKING_REJECTED`（`NSI:125,130`）；`notification` 无 `user_id/booking_id` 索引（列表按 `user_id` 查，`NSI:136-139`）。
- `schema.sql` 与 `lwt.sql` 排序规则不同（`utf8mb4_unicode_ci` vs `utf8mb4_0900_ai_ci`）；`lwt.sql` 使用 MySQL 8 专有 collation，README 已要求 MySQL 8.0，可接受但需统一。

### 5.2 四个脚本的定位/问题

| 脚本 | 内容 | 问题 |
|---|---|---|
| `schema.sql` | `CREATE DATABASE IF NOT EXISTS lwt` + `USE lwt`；5 张表；默认 5 账号、5 场地 | **缺 `notification` 表**；无 `DROP/IF NOT EXISTS`，重复执行报错；`notification` 需另跑 `notification.sql` |
| `lwt.sql` | Navicat 导出的 2026-05-08 快照：5 张表 + 样例数据；含 `SET FOREIGN_KEY_CHECKS` | **不是当前完整 dump**：无 `notification`；`booking` 无 `start_time/end_time`；不 `CREATE DATABASE/USE`；booking 状态注释旧；含过期样例数据；与 `schema.sql` 的列/注释/collation 不一致 |
| `migration_add_leave.sql` | `USE lwt`；给 `booking` 加 `start_time/end_time`（第一句）、`leave_reason/leave_time`（第二句）、改状态注释 | 非幂等；**与两张基础脚本都不兼容**：对 `schema.sql` 第一句就重复 `start_time`；对 `lwt.sql` 第一句成功、第二句重复 `leave_reason` 失败；无 `IF NOT EXISTS`；被 `TODO:78` 当作“当前变更”引用，但 `schema.sql` 早已包含 |
| `notification.sql` | 仅建 `notification` 表（无 `USE`） | 无 `USE lwt`（`mysql < sql/notification.sql` 报未选库；需 `mysql lwt < ...` 或在 `lwt` 库内执行）；无 `IF NOT EXISTS`；无 `ENGINE/CHARSET` 声明；`type` 注释缺 `BOOKING_REJECTED` |

### 5.3 初始化路径与“可登录环境”判断

> 默认账号 MD5 已实测核对（PowerShell 计算）：`admin123` → `0192023a7bbd73250516f069df18b500`、`coach123` → `0521f0f22ec9cd2d9ad48d070fddb419`、`student123` → `ad6a280417a0f533d8b670c61667e1a0`，与 `schema.sql:74-79`、`lwt.sql:117-121` 完全一致；登录逻辑 `SUI:46-49` 正是 `MD5(输入)` 比对。**5 个默认账号的凭据链正确。**

| 路径 | 数据库结果 | 应用可用性（静态判断） | 结论 |
|---|---|---|---|
| **A. README 路径**：`mysql -u root -p < sql/schema.sql` | 建库 + 5 表（sys_user/venue/coach_schedule/booking/recharge_record）+ 5 默认账号 + 5 场地；**无 notification** | 需 Redis 运行（`SUI:52`、`AUC:49` 登录写 Redis）；否则登录 500。**默认账号可登录**；预约主流程（列表/预约/确认/拒绝/取消/请假/审批）可跑，但 `notification` 写入失败被 catch 吞掉（`BSI:126-128` 等），`GET /notifications`、`read-all` 等因表不存在 500；`/admin/dashboard`、统计可跑（不依赖 notification） | **仅“可登录 + 主流程大体可用”；通知中心不可用，不算完整环境**。README 未提 Redis 前置 |
| **B. `mysql < sql/lwt.sql`（或 `mysql lwt < ...`）** | 若未选库：`No database selected`；若选 `lwt`：建 5 表 + 旧样例数据，**booking 缺 start/end**、无 notification | 登录可跑（sys_user 完整）；`Booking` 任何查询/插入都因缺 `start_time/end_time` 报 SQL 错（MyBatis-Plus 选全字段）；`/student/bookings`、`/coach/bookings`、`/history`、`book`、`confirm` 等 500；通知中心同样不可用 | **不可用**；需补列 + notification，且需处理半迁移 |
| **C. `schema.sql` + `notification.sql`** | 6 表齐全（`notification.sql` 需选 `lwt` 库或补 `USE`） | 默认账号可登录；通知中心可用；主流程（在 Redis 运行前提下）可用；**不要**再跑 `migration_add_leave.sql` | **这是唯一接近完整的可运行组合**，但不是 README 写的命令；且 `notification.sql` 需注意库选择 |
| **D. `schema.sql` + `migration_add_leave.sql`** | `migration` 第一句 `ADD start_time/end_time` 即因重复列失败（静态） | 与 A 同；migration 无意义且报错 | **不可按此顺序执行** |
| **E. `lwt.sql` + `migration_add_leave.sql`** | 第一句成功加 start/end；第二句因 `leave_reason` 已存在失败（静态）；需再执行 `notification.sql`（选库）才凑齐 6 表 | 若忽略第二句错误并补 notification：登录/预约可跑；历史 booking 行 start/end 为 NULL（同天过期/冲突边界失效）；`migration` 报错退出会误导运维 | **需人工半迁移，非文档路径** |

**结论**：
1. **按 README 的 `mysql < sql/schema.sql` 能得到可登录的 5 个默认账号（前提 Redis 运行）**，但**不能得到完整应用环境**：`notification` 表缺失 → 通知中心/通知历史/已读/清空接口不可用，通知落库静默失败；
2. **`sql/lwt.sql` 不是完整 dump**，直接导入后预约相关接口会因缺 `start_time/end_time` 报错；它还是旧状态注释、旧样例数据，不能作为初始化脚本；
3. **`migration_add_leave.sql` 与 `schema.sql`、`lwt.sql` 均不兼容**（前者全重复、后者部分重复），不应出现在当前初始化说明中；
4. **`notification.sql` 必须单独执行且需先选 `lwt` 库**，且无 `IF NOT EXISTS`；
5. 建议以 `schema.sql` 为基础合并 `notification` 与全部列，清理/归档 `lwt.sql` 与 `migration_add_leave.sql`，并在 CI 用干净 MySQL 验证“建库→登录→书→确认→通知”全链路。

### 5.4 默认数据与登录一致性

- 5 个账号的 `user_type`、`remaining_hours`、`status` 与 README 一致：admin/admin(0h)、coach1/coach2(0h)、student1(10h)、student2(5h)（`schema.sql:74-79`、`lwt.sql:117-121`）；MD5 已核对正确。
- **但**：`/admin/user` 新建的账号不经过 MD5 → 明文入库、不能登录（P0-3），因此“初始化账号能登录”不代表“所有账号都能登录”。
- `schema.sql` 未插入 `coach_schedule`/`booking` 样例（仅 `lwt.sql` 有），因此 schema 路径初始无课可约是预期，不是错误。

---

## 6. 通知 / WebSocket / MQ 链路核对

### 6.1 触发点与通知矩阵（按代码实际）

| 业务动作 | 位置 | WS 推送（频道/消息） | DB 通知 | MQ/微信 | 事务时机 |
|---|---|---|---|---|---|
| 学生预约成功 | `BSI:70-152` | `notifyCoachNewBooking` → `/topic/coach/{coachId}`，`type=BOOKING_NEW`（`NSI:62-71`） | `saveNotification(coachId, BOOKING_NEW, …)`（`NSI:69`） | 发 `booking.topic.exchange` / `notify.booking.new`（`BSI:130-139`）；消费者发微信（`BC:69-99`） | afterCommit（WS、MQ 均成功后不可回滚） |
| 教练确认 | `BSI:154-211` | `notifyStudentConfirmed` → `/topic/student/{studentId}`，`BOOKING_CONFIRMED`（`NSI:74-84`） | 有（`NSI:82`） | **无** | afterCommit |
| 教练拒绝 | `BSI:213-243` | `notifyStudentRejected` → `/topic/student/{id}`，`BOOKING_REJECTED`（`NSI:123-132`） | 有（`NSI:130`） | **无** | afterCommit |
| 学生请假（提前，自动取消） | `BSI:281-288` | **无** | **无** | **无** | 事务内 |
| 学生请假（当天/过去） | `BSI:289-297` | `notifyCoachLeaveRequest` → `/topic/coach/{coachId}`，`LEAVE_NEW`（`NSI:87-96`） | 有（`NSI:94`） | **无** | **事务内、update 之前**（P1-4） |
| 教练同意请假 | `BSI:317-329` | `notifyStudentLeaveApproved` → `/topic/student/{id}`，`LEAVE_APPROVED`（`NSI:99-108`） | 有（`NSI:106`） | **无** | **事务内、update 之前** |
| 教练拒绝请假 | `BSI:330-337` | `notifyStudentLeaveRejected` → `/topic/student/{id}`，`LEAVE_REJECTED`（`NSI:111-120`） | 有（`NSI:118`） | **无** | **事务内、update 之前** |
| 学生取消 pending | `BSI:246-261` | 无 | 无 | 无 | — |
| 系统过期结算 | `BSI:345-390` | 无 | 无 | 无 | 无事务（自调用） |

### 6.2 WebSocket 契约

| 项 | 代码实际 | 与 `API.md` 10.x 对照 |
|---|---|---|
| 端点 | `/ws`（SockJS）+ `/ws-native`（原生 WS），`WSC:62-67` | API 只写 `/ws`；`/ws-native` 未记载 |
| Broker | `enableSimpleBroker("/topic")`，应用前缀 `/app`，`WSC:46-49` | 一致（API 未提 `/app`，未使用） |
| 认证 | `JCI:25-48` 在 STOMP CONNECT 读取 native header `Authorization`，要求 `Bearer ` 前缀，验 JWT 后设置 Principal=userId | API:718 描述一致；但**只校验 CONNECT**，SUBSCRIBE/SEND 不校验（P1-9） |
| 教练频道 | `"/topic/coach/" + coachId`（`NSI:68,93`） | API:724,730 一致 |
| 学生频道 | `"/topic/student/" + studentId`（`NSI:81,105,117,129`） | API:725,744 一致 |
| 消息类型 | `BOOKING_NEW`、`BOOKING_CONFIRMED`、`BOOKING_REJECTED`、`LEAVE_NEW`、`LEAVE_APPROVED`、`LEAVE_REJECTED` | API:10.3 只写前 2 种；其余 4 种未记载；TODO:21 写 `NEW_BOOKING` 与代码不符 |
| 在线判断 | `isUserOnline` 未使用，所有 notify 无条件发送 | API:732/746/776 的“在线才推送/判断依据 `isUserOnline`”不成立 |
| 断开清在线 | `WEL:31-38` 监听 `SessionDisconnectEvent`，`event.getUser().getName()` → userId → 删 `user_online` | API:774 基本成立；多 session 会误清（P2-5） |
| 前端订阅约定 | 与 API 10.2 频道字符串一致；消息 `type` 以代码 6 种为准 | **前端是否按此订阅、是否携带 native header 未验证（前端不在本审查范围）** |

### 6.3 RabbitMQ 拓扑与可靠性

| 项 | 实际配置/代码 | 核对结论 |
|---|---|---|
| Exchange | `booking.topic.exchange`（Topic，durable，`RMC:38,67-70`） | 与生产/消费常量一致 |
| 主队列 | `booking.notify.queue`（durable，`RMC:44,78-84`），`x-dead-letter-exchange=booking.dlx.exchange`，`x-dead-letter-routing-key=notify.booking.dlq` | 正确 |
| 绑定 | 主队列 ← `booking.topic.exchange`，routing `notify.booking.new`（`RMC:86-91`） | 与 `BSI:131-134` 一致 |
| DLX/DLQ | `booking.dlx.exchange` → `booking.notify.dlq`，routing `notify.booking.dlq`（`RMC:56-65,97-117`） | 一致 |
| 转换器 | `Jackson2JsonMessageConverter`；自定义 `RabbitTemplate` 设置（`RMC:125-141`） | 生产/消费 JSON 一致（消费端用 Boot 自动配置的 converter 需运行确认，通常一致） |
| 生产者 | 仅 `book` 成功后发新预约消息（`BSI:130-139`）；`afterCommit` 内 try/catch，失败只 log | 无 outbox/publisher confirm；失败丢消息（P2-7） |
| 消费者 | `BC:33,68-99` 监听主队列，仅处理新预约；`DeadLetterListener` 监听 DLQ | 仅 1 类事件；DLQ 被 ACK 丢弃（P2-7） |
| 重试 | `max-attempts=3`、3s/6s（乘 2）、max 10s、`default-requeue-rejected=false`（`application.yml:24-32`） | “3 次总尝试、2 次重试”；与 TODO 的“3 次重试/3s→6s→10s”不符 |
| 幂等 | `notify_record:{bookingId}`，成功后写 `success`，TTL 24h（`BC:44,72-97`） | 仅防 MQ 重复投递导致的微信重复；不覆盖 WS/DB；未预占，理论上并发重复消费可重复发送（默认并发 1） |
| 死信 | `DLL:32-39` 正常返回 → ACK | 文档称“等待人工排查/重新投递”，实际仅日志（P2-7） |
| 微信 | Mock：配置空则 return 成功（`WX:78-83`）；真实模式 `touser=OPENID`（`WX:139`）；无 openId 字段；无超时；token 每次获取；`contains("\"errcode\":0")` 判断（`WX:93`） | Mock 与 TODO 一致；真实对接未完成（P2-6） |

### 6.4 通知中心（DB）

- 写：`NSI:34-43` 插入 `notification`，`isRead=0`（`NSI:41`），`createTime` 由 `MyMetaObjectHandler` 填充；读：`NSI:134-140` 按 `user_id` + `createTime DESC`；已读：`NSI:142-148`；清空：`NSI:150-155`。
- 事务：book/confirm/reject 的 DB 通知在 afterCommit 中写入（业务事务已提交，通知插入已脱离业务事务；能否立即提交取决于连接归还/自动提交语义，**未运行验证**，建议显式 `REQUIRES_NEW` 或 outbox，见 §7）；leave/handleLeave 的 DB 通知参与业务事务（回滚则消失，见 P1-4）；`saveNotification` 在 WS 发送之后，DB 写失败时 WS 已发（多数调用方 catch 吞掉）。
- 表缺失（`schema.sql`/`lwt.sql`）导致所有 DB 通知失败：book/confirm/reject 在 afterCommit 的 try 中被捕获（`BSI:126-128,195-197,238-240`），WS 仍发；leave/handleLeave 在各自 try 中被捕获（`BSI:295-297,327-329,335-337`），WS 仍发，业务继续 —— 即 **schema-only 环境“看起来能预约”，但通知中心是坏的**。
- `NotificationController` 四个端点均未写入 `API.md`（D26）。

---

## 7. 不确定项 / 未验证项

1. **未运行任何服务、数据库、Redis、RabbitMQ**；以下运行期行为为静态推断，需集成验证：
   - `schema.sql`/`lwt.sql`/`migration`/`notification.sql` 的实际 MySQL 8 报错信息与事务/原子 DDL 结果（§5 已标“静态”；`lwt.sql` 无库选择、`migration` 重复列等按语法/内容推断）。
   - 并发下 `book`/`confirm`/`reject`/`cancel`/`leave`/`handleLeave` 的最终状态与课时（P1-1~P1-3 基于事务隔离与 SQL 语义推断，未压测）；`Redis setIfAbsent` 过期/删除误删的竞态未实测。
   - `@Transactional` 自调用失效（P1-8）为 Spring AOP 标准行为；未运行日志验证。
   - `JwtChannelInterceptor` 返回 `StompCommand.ERROR` 帧后，STOMP 连接是否被真正断连、未认证客户端能否继续 SUBSCRIBE，未运行验证；但 **SUBSCRIBE/SEND 无授权**由 `JCI:47` 直接可见（P1-9 的确定部分）。simple broker 是否接受客户端直接 SEND `/topic/**`（伪造推送）需运行验证（P1-9 疑似部分）。
   - `SessionDisconnectEvent.getUser()` 是否总能取到 Principal（SockJS/STOMP、多标签页）未运行验证；`user_online` 当前无消费者，所以影响有限。
   - `@RabbitHandler` 在类级 `@RabbitListener` 下的方法选择、`Jackson2JsonMessageConverter` 的 `__TypeId__` 反序列化在 Boot 3.2.5/Spring AMQP 3.1 下的实际行为未运行验证（配置形式在 Spring AMQP 文档中受支持，但建议集成测试）。
   - RabbitMQ 重试耗尽后是否按预期进入 DLQ、`DeadLetterListener` 是否 ACK 丢弃，未运行验证（按 `default-requeue-rejected=false` + DLX + 正常返回推断）。
   - `afterCommit` 中直接调用 `NotificationMapper.insert`（`NSI:69,82,130` 经 `BSI:118-142,186-205,231-242` 触发）是否可靠提交：业务事务已提交、连接仍绑定在当前线程，实际提交依赖连接归还/自动提交/连接池重置行为；未运行验证。若需可靠落库应使用 `REQUIRES_NEW`/`@TransactionalEventListener(AFTER_COMMIT)` 或 outbox。
   - 微信 `errcode` 响应格式/网络行为为外部接口，未调用（P2-6 推断）。
2. **`lwt-server/target/classes/application.yml`** 的明文 DB 密码：`target/` 被 `.gitignore:2` 忽略，**无法确认是否曾提交/分发**（未执行 git）；该文件是本地构建产物，真实密码不会出现在源码 `src` 版本中。`target` 下 class 文件也明显陈旧，未用作结论依据。建议按 P2-1/P2-11 清理并轮换。
3. **前端订阅/调用约定**：本审查未看桌面其他前端目录；`API.md` 10.2 的 topic 字符串与代码一致，但前端实际订阅的 destination、消息 `type`、是否发送 STOMP native `Authorization` 头需前端审查/联调确认。
4. `PageHelper.getPages()` 通过 getter 序列化为 JSON `pages`：按 Jackson 默认行为应输出，未实际抓包；若前端依赖 `pages` 建议联调确认。
5. `MyBatis-Plus` 对 `pageSize<0` 是否“禁用分页返回全部”、`wrapper.last("ORDER BY CASE...")` 与分页 count SQL 的配合，按 3.5.7 行为推断，未运行验证（P2-2/P2-8 中相关表述需以实测为准）。
6. `sys_user.status=0` 的“禁用”当前没有管理接口可产生（只能改库）；P1-7 的“禁用账号仍可登录”在真实数据中存在禁用行时才可复现，但代码路径缺失是确定的。
7. `TODO.md` 中“Vue 前端所有业务页面已接入真实后端 API”“小程序未接”等属于前端范围，未核实（T21）。
8. `API.md` 与前端实际页面是否已按分页 `data.list` 适配（TODO:116 说尚未），前端范围，未核实；后端返回 `PageHelper` 是确定的。

---

## 8. 修复优先级建议（不改代码）

### 8.1 立即（P0，建议在任何人使用/演示前完成）

1. **堵住 admin 自注册**：`/auth/register` 强制 `student`（或只允许受控白名单），管理员仅由初始化/后台创建；加负例测试。同步修正 README/API 中“可注册 admin”的描述。
2. **重做凭据链**：
   - 全量用户响应改 VO 白名单，移除 `password/deleted`；`SysUser.password` 加 `@JsonIgnore` 双保险。
   - `MD5` → `BCrypt`（或 Argon2），种子数据同步重算；轮换默认口令；`/admin/user` 复用同一加密服务。
   - `addUser` 改 DTO + 校验 + `@Transactional`，禁止客户端控制 id/role/课时/status/deleted；修复“明文创建后不能登录”。
3. **JWT 与会话**：secret 外置环境变量（无默认）、绑定 `jwt.*`；`JwtInterceptor` 校验 Redis 会话/版本 + 用户 `status`；实现登出/改密/禁用失效；立即更换已暴露密钥。若暂不做 Redis 校验，至少删除误导性的 token 写入并承认“无状态不可吊销”。
4. **重做预约占用模型**：明确 1 对 1/容量；按 `scheduleId` 加锁或 DB 唯一约束；补齐学生（所有教练）、场地、教练占用检查；`book` 校验未来时段/教练与场地启用；写并发集成测试（同 schedule 抢约、同学生跨教练、同教练跨场地）。

### 8.2 高优先级（P1，下一迭代）

5. **状态机与并发**：所有迁移用条件更新（WHERE 旧状态）或乐观锁；统一 booking 锁/DB 行锁；`cancel` 限制为 pending（或 leave_pending 需退款）；`confirm/reject/cancel/leave/handleLeave` 竞态测试。
6. **课时资金安全**：退款/充值改原子 `UPDATE remaining_hours = remaining_hours ± ?`；`recharge` 校验正数/上限；加余额不为负/变更日志；`recharge_record` 记录操作人、备注、流水。
7. **通知事务时机**：所有通知（含 leave/handleLeave、提前请假）统一 afterCommit 或 outbox；失败重试/告警；修正 TODO 的 afterCommit/多类型/重试表述或使代码达标。
8. **排课与删除**：`addSchedule` 拆教练/场地两个冲突查询，校验时间/日期/存在性/启用状态与并发；`toggle` 启用也查场地；`deleteSchedule` 做归属校验、按时段及含 confirmed 的检查，优先逻辑删除。
9. **过期结算**：独立 Bean `@Transactional` + `@Scheduled`；GET 去写入；明确 `leave_pending` 过期是否退款；`handleLeave` 与过期任务互斥。
10. **WS 授权**：SUBSCRIBE 校验 destination 归属/角色；禁止客户端 SEND `/topic/**`；优先 user destination；CONNECT 查库校验状态；集成测试。
11. **统计口径**：统一“已上课程”定义与 SQL（建议 completed 或 confirmed 且已结束）；统一 dashboard 与 stats 计算路径；处理 null/同名/已删场地；去 N+1。
12. **SQL 与文档**：合并幂等完整 `schema.sql`（含 notification 与 start/end）；清理/归档 `lwt.sql`、`migration_add_leave.sql`（或改幂等）；`notification.sql` 加 `USE`/`IF NOT EXISTS`；重写 `API.md` 分页/鉴权/错误码/端点/WS 消息；README 启动顺序与中间件前置；以 OpenAPI + 契约测试固化。

### 8.3 中低优先级（P2，排入后续）

13. 统一参数校验与 400 映射、分页参数边界；异常响应结构/错误码表；补 `@Valid` 与 validation 依赖。
14. CORS/WS Origin 白名单；关闭 `allowCredentials` 或仅必要来源。
15. 通知接口归属校验、分页/批量已读 SQL、read-all 空值保护；通知表索引。
16. 在线状态：删除 `isUserOnline` 死代码及文档，或真正启用；多 session 计数；登录不直接置在线。
17. MQ/微信：补 openId 存储与绑定、通知矩阵（确认/拒绝/请假）、RestTemplate 超时、access_token 缓存、JSON 判断错误码；重试配置语义与实际一致；DLQ 不要自动 ACK 丢弃（持久化/告警/重放）；publisher confirm/outbox。
18. 代码清理：删除非分页死代码/`getStudents`；历史排序；可预约按日期+时间排序；批量组装 VO；`target` 清理重建；secret 扫描；补测试与 README 中间件说明。

### 8.4 验证清单（建议在修复后执行，本次未执行）

- **初始化**：干净 MySQL 8 执行 README 命令 → 表齐全（含 notification）→ 5 个默认账号登录 → `/student/schedules`、`/student/coaches`、`/notifications`、`/admin/dashboard` 冒烟。
- **鉴权负例**：匿名注册 admin 必须 400/拒绝；篡改/过期/登出后 token 必须 401/1005；禁用账号登录必须失败；学生调 `/coach/**`、`/admin/**` 必须 403；无 token 调 `/auth/info` 必须 401；`markRead` 他人通知必须 403。
- **预约并发**：两学生抢同一 schedule（应仅 1 成功或按容量）；同学生并发 book 两不同教练同时段（应冲突）；同教练同时段两场地（应冲突）；同场地同时段两教练（应冲突）；重复 confirm/reject/cancel/leave/approve 竞态（状态与课时守恒）；余额不足 confirm 回滚；退款与扣减并发（余额正确）。
- **SQL/数据**：`schema.sql` 重复执行幂等；`lwt.sql` 是否保留明确；`notification.sql` 独立执行方式；旧 booking 行 null time 行为。
- **通知/WS**：学生订阅 `/topic/coach/{other}` 必须被拒；客户端 SEND `/topic/**` 必须被拒；离线用户仍能查 DB 通知；book→WS/MQ→微信 mock 日志；DLQ 消息可查/可重放；重复 MQ 不重复微信；`leave_pending` 过期/审批时序一致。
- **文档契约**：按重写后的 `API.md` 用前端/脚本回归 38 个端点（分页/错误码/角色/状态枚举/消息格式）。

---

> **本报告只读审查，未修改任何源码、未执行 git、未启动服务/数据库/中间件、未安装依赖。** 唯一写入文件为 `review/backend-api.md`。所有源码行号基于当前工作区；若后续代码变更，请以复查为准。
