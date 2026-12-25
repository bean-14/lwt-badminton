# 2026-12-24 三端修复实施记录

> 决策依据：用户 2026-12-25 确认 —— ① PageHelper 为准；② 一个教练可对 N 个学生授课；③ 保留学生/教练在微信小程序自主注册（禁止 admin 自助注册）；④ `leave_pending` 过期不退款可接受、管理员需要通知中心、统计“已上课”按 `completed`、小程序“我的预约”支持全部日期；⑤ 暂不做小程序真实微信对接；⑥ 本机 MySQL/Redis/RabbitMQ 可用。
>
> 原审查见 `review/summary.md` 与三份子报告。本文件记录**已实施的修复、验证结果、运行方式与遗留项**。

## 1. 后端（C:\Users\Lenovo\Desktop\lwt）

### 鉴权与用户
- `SysUser.password` / `deleted` 加 `@JsonIgnore`，`/student/coaches`、`/admin/coaches|students` 不再返回密码哈希。
- `/auth/register`：`userType` 仅允许 `student|coach`（admin 返回 400）；用户名 3–50、密码 6–32；密码 MD5(UTF-8)。
- `/admin/user`：改为 `AdminUserDTO` + 服务端 MD5 哈希 + 重名校验 + 默认值；新建用户可正常登录；不再允许客户端直接写 `remainingHours/status/deleted`。
- JWT：`JwtUtils` 改为 Spring Bean，绑定 `jwt.secret` / `jwt.expiration`；`application.yml` 用 `JWT_SECRET` / `JWT_EXPIRATION` 环境变量（开发默认值可启动）；`JwtInterceptor` 校验 Redis 会话 `user:token:{userId}`；JWT 过期/非法/已登出统一返回业务码 **401**。
- 新增 `POST /auth/logout`：删除会话令牌 + 在线标记，旧 token 立即失效。
- 登录校验账号 `status=1`；`lwt-common/pom.xml` 增加 `spring-boot-starter-data-redis` 以支持拦截器校验会话。

### 预约 / 排课 / 状态机
- **N 学生模型**：`BookingServiceImpl.book` 取消“同教练同学生”限制；改为同一学生同一时间（跨教练）有效预约（`pending/confirmed/leave_pending`）动态重叠校验；同一排课可多人预约。
- `book` 增加：排课未过期、教练/场地启用、学生账号启用、课时 > 0 校验；`booking_lock:{studentId}` 使用 UUID owner token + Lua 解锁，并在事务 `afterCompletion` 释放（不再提前释放）。
- `confirm/reject/cancel/leave/handleLeave` 统一 Redis 锁（`booking_update:{bookingId}`）+ **条件 UPDATE**（`WHERE status=旧状态`）；`cancel` 仅允许 `pending`；新增时间/状态校验。
- 课时：`addHours` 原子累加；`recharge` 校验 1–999 正整数；退款（提前请假/同意请假）原子 +1；`deductHours` CAS 保留。
- 提前请假自动取消退 1 课时；当天请假 `leave_pending`；`leave_pending` 过期 `completed` 不退款；已结束课程不可请假/确认。
- 请假/审批通知改到 `afterCommit`；book/confirm/reject 保持 afterCommit。
- 新增 `BookingExpiryService`（独立 Bean，`@Transactional` + 每分钟 `@Scheduled` 兜底 + 条件 UPDATE）；查询统计前触发；`@EnableScheduling` 开启。
- 排课冲突：`addSchedule` / `toggleSchedule` 拆成“同一教练任意场地重叠”与“同一场地任意教练重叠”两个查询；校验日期不早于今天、`start<end`、场地存在且启用；启用过期排课被拒。
- `DELETE /coach/schedule/{id}`：校验归属（非本人 403）；存在 `pending/confirmed/leave_pending` 预约时拒绝；按具体时段匹配。
- 可预约列表只返回教练/场地均启用且未过期的排课，按日期+开始时间排序。
- 历史分页增加 `scheduleDate DESC, createTime DESC`。

### 通知 / WebSocket
- 新增管理员通知：`BOOKING_NEW`、`LEAVE_NEW` 推送到 `/topic/admin/{adminId}` 并写入 `notification` 表，所有启用管理员均可收到。
- `NotificationService.markAsRead(id, userId)` 归属校验（非本人 403）；`read-all` 空值保护。
- `JwtChannelInterceptor`：CONNECT 校验 JWT + Redis 会话；SUBSCRIBE 只允许 `/topic/{自己角色}/{自己 userId}`；禁止客户端 SEND `/topic/**`、`/queue/**`；违规返回 ERROR。
- 修复了原 STOMP Principal 传递问题，实测 `SUBSCRIBE/MESSAGE` 正常、越权被拒。

### 统计 / 管理员
- `/admin/dashboard`：`totalBookings`、`venueStats`、`coachStats` 仅统计 `completed`；新增 `totalVenues`、`totalCoaches`、`totalStudents`；先触发过期结算；昵称/场地的 null 兜底；分组安全。
- `/admin/stats/venue|coach|student`：SQL 改为仅 `status='completed'`。
- `DELETE /admin/venue/{id}`：存在排课或预约引用时拒绝；场地名称必填校验。

### SQL / 配置 / 文档
- **新增独立数据库 `lwt_booking`**（本机原有 `lwt` 库是另一个 Flyway 项目：`users/slot_classes` 等，未改动、未覆盖）。
- `sql/schema.sql`：合并 6 张表（含 `notification`）、新增索引、可重复执行（DROP 后重建）；默认 5 账号 + 5 场地。
- `sql/lwt.sql`：标记为废弃（旧快照缺列，避免误用）。
- `sql/migration_add_leave.sql`：改为基于 `information_schema` 的幂等迁移（旧库补列可用）。
- `sql/notification.sql`：加 `USE lwt_booking` + `IF NOT EXISTS` + 索引。
- `application.yml`：默认 DB URL 指向 `lwt_booking`；`DB_URL/DB_USERNAME/DB_PASSWORD/JWT_SECRET/JWT_EXPIRATION` 均可环境变量覆盖；wechat 仍为空（Mock）。
- `API.md` / `README.md` / `TODO.md` 已按本次契约与决策更新（顶部“2026-12-24 契约变更”）。
- 构建后 `lwt-server/target/classes/application.yml` 已同步为新配置，**原明文 DB 口令已从 target 中清除**。

## 2. Web 前端（C:\Users\Lenovo\Desktop\lwt-badminton-frontend）

已同步回原目录（工作副本 `.work/frontend` 已清理，逐文件 MD5 校验一致）：

- 新增 `src/api/types.ts`（`PageResult`/`PageQuery`/`BookingVO` 等）、`utils/pagination.ts`、`utils/date.ts`、`utils/bookingStatus.ts`、`utils/notification.ts`、`utils/stomp.ts`、`utils/session.ts`、`store/modules/notification.ts`、`api/notification.ts`、`views/notifications/index.vue`、`router/modules/notifications.ts`、`utils/http/error.ts`。
- 8 个列表页适配 `PageHelper`（pageNum/pageSize、`el-pagination`、筛选重置、空页回退、下拉全量 pageSize=1000）。
- 教练排课场地改调 `GET /coach/venues`；首页/看板使用 `total*` 与 `completed` 口径。
- 7 种状态映射；预约列表展示时间/请假信息；学生请假、教练拒绝、请假审批、排课启停、场地删除入口。
- 通知中心页面 + 顶栏铃铛（未读角标/最近通知/全部已读）+ 原生 STOMP 客户端（`/ws-native`、CONNECT Authorization、按角色订阅、指数退避重连、收到消息刷新数据）。
- 登录调 `/user/online`；退出先 `/auth/logout` 再清会话；401/1004/1005 统一清会话跳登录。
- 修复刷新强制跳 `/welcome`、UTC 日期、路由守卫重复 `next()`、错误中文化、`已满`→`已约 N 人`、看板占比计算等。
- 验证：`pnpm exec tsc --noEmit` **通过**；`pnpm exec vite build` **通过**（构建产物 `dist/` 已在原目录生成，43s，3.18 MB）。
  - 说明：`pnpm typecheck` 中的 `vue-tsc` 因新装依赖 `minimatch` 兼容问题报错，故改用 `tsc --noEmit` + `vite build` 验证；`vite build` 验证了 Vue 模板可编译。

## 3. 微信小程序（C:\Users\Lenovo\Desktop\lwt-badminton-wechat）

已同步回原目录（逐文件 MD5 校验一致）：

- 新增 `utils/config.js`（BASE_URL 唯一配置处 + PAGE_SIZE=100）、`utils/session.js`（会话清理、登出、角色守卫）；重写 `utils/request.js`（401/1004/1005 统一处理、`requestPage`、分页信息保留、错误中文化、空响应兜底）。
- `utils/websocket.js`：指数退避重连（5s→30s，成功清零）、onShow 重连、ERROR 认证失败清会话回登录、`disconnect` 完整重置、管理员 `/topic/admin/{userId}` 订阅、消息到达刷新当前页、通知时间 `createTime` 归一化。
- 教练 `loadVenues` 改 `/coach/venues`；注册页新增“学生 / 教练”身份选择（不提供 admin）；新增用户依赖后端哈希。
- 冷启动：登录页 `/auth/info` 校验后按角色恢复首页；退出调 `/auth/logout`；切账号先断开旧 WS、清旧缓存。
- 预约按钮：`_bookingStatus` 始终有默认值；WXML `disabled="{{!!item._bookingStatus}}"`；匹配含 `coachId` 且按时间区间重叠；跨教练同时段显示“时段冲突”；`bookedCount` 展示“已约 N 人”。
- 我的预约新增“全部日期”（不传 date 即全部）；可预约/预约/历史/教练/管理员列表均用 `requestPage`，`pageSize=100` 并支持加载更多；历史统计基于全部已加载记录，空值保护。
- 管理员：统计参数 `startDate/endDate` + 改日期自动重查；看板用 `totalVenues/totalCoaches/totalStudents` 与 `totalBookings(completed)`，标题“已上课预约/场地数/教练数/学生数”；柱图按最大值归一化并降序。
- 通知：先列表后 read-all（失败不阻断）；从“我的”进入通知也标已读；`wx:key="id"`；时间改用 `createTime` 格式化；管理员通知 Tab 有数据。
- 历史页 WXML `split` 改为 JS 预计算 `dateDay/dateMonth`；教练刷新按当前 Tab；新增排课同步日期/清场地显示；`parseInt` 统一等。
- 验证：全部 JS `node --check` **0 失败**；WXML 绑定与 JS 字段静态核对通过；未在微信开发者工具/真机运行。
- 未做：真实微信订阅消息（按决策暂缓）、正式 AppID/HTTPS 合法域名、真机回归。

## 4. 验证结果（2026-12-25，本机环境）

环境：Java 22.0.1、MySQL 8.0.36、Redis 5.0.14.1、RabbitMQ 4.2.5（均运行）、`lwt_booking` 干净库。

| 测试 | 结果 | 说明 |
|---|---|---|
| 后端编译/打包 | ✅ `BUILD SUCCESS` | `lwt-server-0.0.1-SNAPSHOT.jar`（43.5 MB）；Maven 依赖用工作区临时仓库后已清理 |
| API 冒烟 `scripts/smoke-test.ps1` | ✅ **86 / 86 通过** | 覆盖：鉴权/注册限制/logout/脱敏/addUser 哈希/教练场地/排课冲突/N 学生预约/学生时间冲突/确认扣课时/提前请假退款/当天请假审批/取消拒绝状态机/删除归属/通知与 admin 通知/已读归属/分页/全部日期/统计 completed/过期结算/历史排序 |
| WS 冒烟 `scripts/ws-smoke.mjs` | ✅ **15 / 15 通过** | CONNECT、管理员+教练收到 BOOKING_NEW、学生收到 BOOKING_CONFIRMED、越权 SUBSCRIBE 被拒、伪造 SEND 被拒且未收到伪造消息、非法 token 被拒 |
| Web `tsc --noEmit` | ✅ 通过 | |
| Web `vite build` | ✅ 通过 | dist 3.18 MB |
| 小程序 `node --check` | ✅ 11 个 JS 全通过 | 未真机运行 |
| 数据库重置 | ✅ 已重置为初始状态（5 用户/5 场地/0 预约/0 通知） | Redis 测试 key 已清理（未动其他项目 key）；RabbitMQ 队列为空；测试用后端已停止 |

## 5. 运行方式

```powershell
cd C:\Users\Lenovo\Desktop\lwt
mysql -u root -p < sql\schema.sql          # 建/重置 lwt_booking（不动原 lwt 库）
$env:DB_PASSWORD = '你的MySQL密码'
.\mvnw.cmd clean package -DskipTests
java -jar .\lwt-server\target\lwt-server-0.0.1-SNAPSHOT.jar
```

- 若需要重新跑冒烟：先执行 `sql/schema.sql`，再设 `$env:DB_PASSWORD`，`powershell -ExecutionPolicy Bypass -File scripts/smoke-test.ps1`；随后 `node scripts/ws-smoke.mjs`。
- 小程序 `utils/config.js` 中 `BASE_URL` 默认 `http://localhost:8080`（开发者工具同机）；真机/发布需按 README 改局域网 IP 或 https 域名。
- 测试结束后当前**没有常驻后端进程**；数据库为干净初始状态。

## 6. Git 提交（2026-12-25）

三端按仓库原有“分支分端”布局提交到**同一个 git 仓库**（origin：`git@github.com:bean-14/lwt-badminton.git`），未 push：

| 分支 | 提交内容 |
|---|---|
| `local`（当前分支，基于 `origin/master`） | 后端修复、SQL、`scripts/`、`API.md`/`README.md`/`TODO.md`、`review/` 审查与修复记录 |
| `develop`（基于 `origin/develop`） | Web 前端当前完整工作副本（分页/通知/请假/拒绝等修复；替代旧版 `src/utils/websocket.ts`） |
| `wechat`（基于 `origin/wechat`） | 微信小程序当前完整工作副本（tab 化重构后的页面 + 本次修复；旧独立 `my-bookings/notifications/profile` 页面随新版本移除） |

- 桌面的 `lwt-badminton-frontend` 与 `lwt-badminton-wechat` 保留为独立开发目录，内容与对应分支提交一致；原前端目录里“无任何提交”的空 `.git` 未使用（提交在 `lwt` 仓库的 `develop` 分支）。
- 未执行 push（沙箱内 SSH 不可用）；需要时在可访问 GitHub 的终端执行：`git push origin local:master develop wechat`。

## 7. 遗留 / 建议后续

- 微信订阅消息真实对接（openId 绑定、`wx.requestSubscribeMessage`、模板与跳转页、AppID/Secret/HTTPS 合法域名）——按决策暂缓。
- 密码算法仍 MD5（兼容默认种子数据），建议升级 BCrypt/Argon2 并轮换默认口令与 `JWT_SECRET`。
- 管理员禁用/改角色/重置密码接口；`hasPerms` 按钮级权限。
- 无 JUnit 自动化测试（当前为脚本冒烟）；建议后续补关键并发/状态机集成测试。
- 前端 `dist/` 为本次 build 产物（可删；已按常规忽略在 git 之外）。
