# LWT 三端一致性审查 · 汇总报告

> **状态更新（2026-12-25）**：本报告中的 P0/P1 修复已按用户决策实施并验证，详见 [fixes-applied.md](fixes-applied.md)。本文件保留为修复前的审查基线（其中的问题是历史状态）。
>
> 审查日期：2026-12-24 · 审查范围：后端 `lwt` + Web 前端 `lwt-badminton-frontend` + 微信小程序 `lwt-badminton-wechat`（已按用户要求忽略早期原型 `lwt-web/badminton-admin`）
> 方式：只读静态审查（逐文件核对），**未修改任何源码、未执行任何 git 写操作、未启动服务/数据库/中间件、未安装依赖**。Web 端仅跑了只读的 `tsc --noEmit`（通过）；小程序 11 个 JS 跑了 `node --check`（全部通过）。
> 明细证据见三份子报告，本文件只做去重汇总、优先级排序与决策建议。

## 0. 子报告

| 报告 | 覆盖 | 问题数 |
|---|---|---|
| [backend-api.md](backend-api.md) | 后端 38 个端点、文档差异、鉴权、状态机/并发、SQL、WS/MQ | 28（P0 5 / P1 12 / P2 11） |
| [web-frontend.md](web-frontend.md) | Web 端 23 个 API 封装、8 个业务模块、路由/store/鉴权 | 21（P0 5 / P1 7 / P2 9） |
| [miniprogram.md](miniprogram.md) | 小程序全部页面、request/websocket、11 个 JS | 25（P0 3 / P1 8 / P2 14） |

三份合计 74 条（含跨报告重复计数）；去重后见下面的主题清单。**当前状态不能直接用于演示/验收**：存在 8 个 P0 级阻断，其中 Web 端 8 个列表页与首页统计已因分页契约断裂而不可用，Web/小程序教练端均无法新增排课。

**已核对通过（非问题）**：默认 5 个账号的 MD5 与 README 一致；登录/注册/`/auth/info`/`/student/info`/充值/`/admin/dashboard` 等基础链路字段吻合；小程序 WS 端点 `/ws-native`、CONNECT 认证、频道 `/topic/coach|student/{id}`、6 种消息 type 与后端一致；小程序 7 种状态映射齐全；Web 端 `tsc --noEmit` 通过（问题都在运行期契约，TS 抓不到）。

---

## 1. P0 —— 阻断主流程 / 越权（建议演示前必改）

| # | 问题 | 证据（关键位置） | 影响面 |
|---|---|---|---|
| P0-1 | **公开注册可自选 `userType=admin`**（还可自选 coach） | `SysUserServiceImpl.java:58-74`；`AuthController.java:59-63`；`API.md:122-130`、`README.md:47` 还把 admin 列为合法值；Web `register/index.vue:156-160` 公开提供教练注册 | 任意访客注册即管理员，`@RequireRole` 全部形同虚设。三份报告共同确认 |
| P0-2 | **用户列表泄漏 MD5 密码哈希** | `/student/coaches`：`StudentController.java:137-140` → `SysUserServiceImpl.java:107-113`；`/admin/coaches`、`/admin/students`：`AdminController.java:104-126`；`SysUser.java:32` 无 `@JsonIgnore` | 任意学生可拿到全部教练口令哈希 + 手机号；管理员列表同样回显。Web P0-5 / 小程序 3.4-2 |
| P0-3 | **`/admin/user` 明文保存密码 → 新建账号永远登不上** | `AdminController.java:133-137` 直接 `save(user)`；登录 `SysUserServiceImpl.java:46-49` 按 MD5 比对（只有 register `:67` 做 MD5）。Web `admin/users:187-193`、小程序 `admin.js:232` 都传明文 | 管理员新增的教练/学生/管理员全部登录失败，且明文落库。Web P0-3 / 小程序 P0-2 |
| P0-4 | **JWT 密钥硬编码 + `jwt.*` 配置从未绑定 + Redis token 只写不校验** | `JwtUtils.java:23,28`；`application.yml:41-43`；`SysUserServiceImpl.java:52`；`JwtInterceptor.java:35-41`；本地 `target/classes/application.yml` 还残留明文 DB 口令 | 看到源码即可伪造任意 `userId/userType=admin` 的 token；改配置不生效；登出/改密/禁用/改角色后旧 token 24h 内仍有效 |
| P0-5 | **预约冲突检测名不副实**：只查“同一学生 + 同一教练 + 时间重叠”；不查同一 schedule 被多人约、场地占用、学生跨教练冲突、教练冲突 | `BookingServiceImpl.java:94-103,105-113`；`CoachScheduleServiceImpl.java:46-57`（排课冲突用 coach AND venue，两维都漏检）；`API.md:190-196`、`README.md:113-120` 声称 4 项检查 | 同一时段/场地可被多人确认、重复扣课时；需先定业务模型（1 对 1 还是容量 N） |
| P0-6 | **教练排课页场地下拉调管理员专属接口 → 403** | 后端 `AdminController.java:37-40,58-64` 类级 `@RequireRole("admin")`，全仓库无 coach 可读的场地接口；Web `coach/schedules/index.vue:143,186-192`；小程序 `pages/coach/coach.js:72-76`（进页面即弹 Forbidden，`formVenueId=0` 无法提交） | Web + 小程序**教练均无法新增排课**；新库无排课种子 → 学生端“暂无可用时段”，预约闭环从源头断裂。Web P0-2 / 小程序 P0-1 |
| P0-7 | **Web 端 8 个列表接口按数组消费 `PageHelper` 对象**（`TODO.md:116` 已登记，【已知】但影响是 P0） | 后端 8 个接口返回 `{pageNum,pageSize,total,pages,list}`（`PageHelper.java:9-31`）；Web `api/admin.ts:30-32,45-47,50-52`、`api/coach.ts:44-46,54-56`、`api/student.ts:51-56,64-66,69-71` 全声明 `T[]`，页面直接赋值给 `el-table`；`welcome/index.vue:306-318` 对对象取 `.length`/`.filter` | `/student/schedules|bookings|history`、`/coach/schedules|bookings`、`/admin/venues|coaches|students` 全部不可用；首页统计错误；默认只取第 1 页 10 条。**Web 端最优先修复项** |
| P0-8 | **小程序 `BASE_URL` 写死 `http://localhost:8080`** | `utils/request.js:1`；`utils/websocket.js:61-62`；`project.private.config.json:6`（urlCheck:false 只对工具生效） | 开发者工具同机可跑；真机 localhost 指向手机自身 → 全部 HTTP/WS 失败；体验/正式版必须 https/wss + 备案合法域名 |

---

## 2. P1 —— 核心正确性 / 安全 / 功能缺口

### 2.1 后端：并发、状态机、事务、校验

| # | 问题 | 证据 |
|---|---|---|
| P1-1 | **预约锁作用域过窄且释放早于事务提交**：`booking_lock:{studentId}` 只锁学生、3s TTL，`finally`（提交前）就 delete；confirm 锁不排斥 reject/cancel/leave | `BookingServiceImpl.java:71-75,146-151,157-161` |
| P1-2 | **状态机无并发保护**：reject/cancel/leave/handleLeave 全无锁、`updateById` 无条件写；`cancel` 只拦 confirmed，可把 `completed/rejected/leave_pending` 改成 cancelled（leave_pending 还不退课时） | `BookingServiceImpl.java:213-343`（尤其 `:255-260`） |
| P1-3 | **退款/充值“读-改-写”非原子；充值可传负数/0** | `BookingServiceImpl.java:282-285,318-321`；`SysUserServiceImpl.java:97-98`；`RechargeDTO.java:19-22` |
| P1-4 | **请假/审批通知在事务内、`updateById` 之前发送**（与 TODO “afterCommit” 不符）；提前请假完全不通知 | `BookingServiceImpl.java:291-297,324-337`；`TODO.md:35` |
| P1-5 | **排课冲突条件错误**（coach AND venue，同教练异场地、同场地异教练都漏检）；toggle 不查场地；不校验日期/起止时间/场地存在与启用；禁用教练/场地仍可被预约 | `CoachScheduleServiceImpl.java:46-57,185-200`；`BookingServiceImpl.java:78-92`；`SysUserServiceImpl.java:37-54` |
| P1-6 | **`deleteSchedule` 无归属校验**（【已知】`TODO.md:117`）；pending 检查按整天不按时段、不查 confirmed | `CoachController.java:68-72`；`CoachScheduleServiceImpl.java:154-169` |
| P1-7 | **已过期时段仍可预约/确认**；禁用账号仍可登录；JWT 不查库，改角色/禁用不失效 | `BookingServiceImpl.java:78-92`；`SysUserServiceImpl.java:37-54` |
| P1-8 | **`processExpiredBookings` 的 `@Transactional` 自调用失效**；只在列表 GET 时触发写；dashboard/stats 不触发；无定时任务；`leave_pending` 过期直接 completed 不退课时 | `BookingServiceImpl.java:345-390` |
| P1-9 | **WebSocket 只校验 CONNECT**：任意登录用户可 SUBSCRIBE 他人 `/topic/coach|student/{id}` 窃听通知（simple broker 直接 SEND 伪造待实测） | `JwtChannelInterceptor.java:25-48`；`WebSocketConfig.java:46-49` |
| P1-10 | **统计口径不一**：文档写 confirmed，实际 confirmed+completed；dashboard 与 `/stats/*` 口径/分组键不同；dashboard 逐条查询、昵称/场地为 null 时 NPE；删场地后看板可能 500 | `AdminController.java:157-201`；`BookingMapper.xml:6-51`；`API.md:518,555,592` |
| P1-11 | **SQL 初始化脚本不一致**：`schema.sql` 缺 `notification` 表；`lwt.sql` 是旧快照（booking 缺 `start_time/end_time`，直接导入预约全 500）；`migration_add_leave.sql` 对 `schema.sql`（已有四列）直接重复列报错；`notification.sql` 无 `USE`/`IF NOT EXISTS` | `sql/schema.sql:1-86`；`sql/lwt.sql:24-38`；`sql/migration_add_leave.sql:8-15`；`sql/notification.sql:4-13` |
| P1-12 | **API.md / README / TODO 严重落后**：8 个分页接口文档仍写数组；`/auth/info` 被标“无需登录”；错误码 1005 与文档 401 不符；history 分页无排序；漏记 `/auth/profile`、`/notifications*`、`DELETE /admin/venue/{id}`、`/ws-native`；重复 3.3/3.5 章节；WS 6 种消息只写 2 种；`isUserOnline` 死代码与文档矛盾 | 见 `backend-api.md` §3 |

### 2.2 Web 端

| # | 问题 | 证据 |
|---|---|---|
| P1-13 | **请假 / 教练拒绝 / 请假审批 / 排课启停 / 通知中心 / WebSocket / 在线状态 完全未接入**（无 API 封装、无入口、无 STOMP 依赖） | `api/coach.ts`、`api/student.ts` 仅 12 个函数；`package.json` 无 stomp/sockjs；铃铛静态空数据；`useNav.ts:82-85` 退出不调 offline；与 `TODO.md:39-41,45-59` 的“已完成”矛盾 |
| P1-14 | 预约状态只映射 3/7（completed/rejected/no_confirm/leave_pending 显示英文原文） | `student/bookings:44-49,114-121`；`coach/bookings:38-43,80-87` |
| P1-15 | 过期/非法 token 返回 `1005`，前端只处理 `401` → 不跳登录，所有操作报 Token invalid | `utils/http/index.ts:124-137`；`JwtInterceptor.java:56-60` |
| P1-16 | 默认配置下刷新任意业务页被强制跳 `/welcome` | `router/index.ts:158-176`；`public/platform-config.json:6`（MultiTagsCache 默认 false） |
| P1-17 | `toISOString().slice(0,10)` 取 UTC 今天 → 北京时间 00:00–07:59 学生默认查昨天、教练今日统计错 | `student/schedules:137-139,170-174`；`welcome:303-309` |
| P1-18 | 预约列表未展示 `startTime/endTime/leaveReason`，教练同日多时段无法区分，确认扣课时有错行风险 | `student/bookings:41-55`；`coach/bookings:35-49`；`BookingVO.java:58-66` |

### 2.3 小程序

| # | 问题 | 证据 |
|---|---|---|
| P1-19 | token 过期/失效（1005）不跳登录、只处理 401，24h 后无法自愈 | `utils/request.js:18-24`；`JwtInterceptor.java:56-60` |
| P1-20 | `_bookingStatus` 未初始化 + WXML 判断 `!== ''`：schedules 先到或 `/student/bookings` 失败时**全部预约按钮被禁用**且无提示 | `pages/index/index.js:104-118,121-135`；`index.wxml:60` |
| P1-21 | 已预约映射 key 不含 `coachId` → 不同教练同一时段被误禁用；重叠时段判断不完整 | `pages/index/index.js:126-130` |
| P1-22 | 管理端统计日期参数传 `start/end`，后端要 `startDate/endDate` → 筛选失效；改日期不重新查询 | `pages/admin/admin.js:42,279-289`；`AdminController.java:209-213` |
| P1-23 | 冷启动不恢复登录态（入口是登录页，login 页不检查已有 token），但 `app.js` 已用旧 token 连 WS | `app.json:2-9`；`app.js:8-13`；`login.js` |
| P1-24 | WS 重连累计 5 次后永久停止、计数不重置、回前台不重连、不处理 ERROR 帧 | `utils/websocket.js:8,66-71,87-98,103-124` |
| P1-25 | 管理端通知 Tab 永远为空（无 admin 订阅、后端无 admin 通知） | `websocket.js:195-199`；`admin.wxml:215-233`；`NotificationServiceImpl.java:62-132` |
| P1-26 | 看板“场地数/教练数/总预约数”口径错误（只统计有成交的场地/教练） | `admin.js:118-124`；`AdminController.java:164-198` |

---

## 3. P2 —— 加固、体验、文档（摘要，明细见子报告）

- **后端**：无参数校验/`@Valid`（缺参、坏 JSON、坏日期 → code=500 “System error”，分页无上限）；CORS/WS Origin 全开且 allowCredentials；`PUT /notifications/read/{id}` 无归属校验（IDOR）；`isUserOnline` 死代码；MQ 只覆盖新预约、`max-attempts=3` 实为总尝试 3 次、DLQ 被消费后仅打日志即 ACK 丢弃、afterCommit 发 MQ 失败无补偿；微信仍 Mock（`touser=OPENID`、跳转页 `pages/booking/detail` 不存在、无超时/token 缓存）；N+1 查询；历史分页无排序；无任何自动化测试；`target/` 构建产物陈旧且含明文 DB 口令（建议立即轮换/清理）；`/auth/profile` 用 query 传参；删除场地无引用检查、无用户禁用/改角色/重置密码接口。
- **Web**：头像 base64 存 localStorage 有配额风险；环境变量 staging/prod 仍指向 localhost，vite `/api→8081` 代理是死配置；路由守卫 403 分支未 `return` 会重复 `next()`；错误提示直出英文后端消息；token 存非 HttpOnly cookie、本地过期分支仍放行无 token 请求、401 不清 Pinia、退出不调 offline；`hasPerms` 恒 true（【已知】）；首页学生“待确认”恒 0；看板“占比”分母用最大值；`bookedCount` 未展示，学生端“已满”文案语义错误；角色来自可篡改 localStorage。
- **小程序**：通知时间用 `item.time` 而后端只有 `createTime`（时间空白）；历史页 WXML 里 `scheduleDate.split()` 在 glass-easel 下大概率失效；`read-all` 失败时通知列表不加载、从“我的”进通知不标已读；切账号/401 未断开旧 WS 存在串号风险；WS 消息到达不刷新当前列表；错误提示不准确（登录失败一律“密码错误”）；输入校验薄弱；教练刷新按钮用错接口、新增排课后表单/列表不同步；看板柱宽用未排序首项为分母可能 >100%；无角色页守卫；`wx:key="index"` 无效；`pages/logs` 死代码；从未调用 `/user/online|offline`；小程序 README 目录/后端路径与实际不符；分页只显示第 1 页 10 条（【已知】部分完成：已解包 list，但丢弃 total/pages，无翻页）。

---

## 4. 文档 / 契约差异 Top（以代码实际为准）

1. 8 个列表接口实际返回 `PageHelper`，`API.md` 仍写数组（直接诱发了 Web P0-7）。
2. `/auth/info` 在 `API.md:36-41`、`README:45-48` 被列为无需登录，实际需要 JWT（`WebMvcConfig:18-20`）。
3. 错误码：过期/非法 token 实际为 `1005`（不是文档的 401）；业务异常 HTTP 仍 200；参数错误多为 500。
4. 预约/排课冲突规则：文档写 4 项检查与“教练 + 场地冲突”，实际均只查了部分维度。
5. 统计口径：文档写“已确认”，实际 `confirmed + completed` 且未按是否已上完过滤。
6. WS：文档只写 `/ws` + 2 种消息，实际还有 `/ws-native` + 6 种消息；文档“在线才推送”不成立。
7. `TODO.md:39-41` “Vue 前端所有业务页面已接入真实后端 API”、`:45-59` “请假已完成”与事实不符（仅后端完成）；`:96-109` 分页仅后端完成。
8. SQL 使用说明：README 只让跑 `schema.sql`（缺 notification 表），且 `migration_add_leave.sql` 与它不兼容、`lwt.sql` 是旧快照。

---

## 5. 建议修复顺序（待你确认后再动代码）

**第 0 步 · 拍板 5 个决策**（见 §6），特别是分页契约与预约业务模型。

**第 1 批 · 主流程与安全 P0（建议优先）**
1. 后端：注册强约束为学生/受控白名单（P0-1）；用户响应改 VO 脱敏（P0-2）；`/admin/user` 统一走哈希+校验（P0-3）。
2. 后端：JWT 密钥外置并轮换、绑定 `jwt.*`、增加会话/status 校验（P0-4）；清理并轮换 `target` 中明文 DB 口令。
3. 后端：新增 coach 可读的场地接口（P0-6），Web/小程序改调。
4. 后端：按拍板结果重做预约冲突检测/占用模型（P0-5）。
5. Web：适配 8 个分页列表 + 首页统计（P0-7）。
6. 小程序：抽环境配置，真机用局域网 IP、发布用 https/wss 域名（P0-8）。

**第 2 批 · 正确性与功能 P1**
- 后端：状态迁移条件更新/统一锁、原子退款与充值校验、通知统一 afterCommit、排课冲突拆分与校验、deleteSchedule 归属校验、过期结算独立事务 + 定时任务、WS SUBSCRIBE/SEND 授权、统计口径统一、SQL 合并为幂等完整脚本、重写 `API.md`。
- Web：补请假/拒绝/审批/启停/WS/通知/在线；状态映射补全；处理 1005；修刷新跳 welcome、UTC 日期、预约时间展示。
- 小程序：处理 1005、预约按钮默认值 + key 加 coachId、统计参数名与日期触发、冷启动恢复、WS 重连、admin 通知（或隐藏）、看板口径。

**第 3 批 · P2 与工程化**：输入校验/400 映射、CORS 白名单、通知归属校验与分页、MQ/DLQ/微信真实对接、N+1、死代码清理、文档同步、补最小集集成/并发/契约测试、按 README 在干净 MySQL 上跑通初始化 smoke。

---

## 6. 需要你决策 / 确认的事项

1. **列表契约**：以后端 `PageHelper` 为准、让 Web/小程序适配分页（推荐，符合 `TODO:116`），还是后端回退数组？
2. **预约模型**：一个排课/时段是 1 对 1 独占还是允许 N 人？场地是否独占？学生同一时间能否约不同教练？`leave_pending` 是否占用时段？这决定冲突检测与 DB 约束写法。
3. **注册与角色**：是否保留“教练自助注册”？建议 `/auth/register` 只允许 student，coach 由管理员创建/审批，admin 只能初始化。
4. **产品口径**：`leave_pending` 过期不退款是否接受？管理员是否需要通知中心？统计“已上课”应按 completed 还是 confirmed+已结束？小程序“我的预约”是否要“全部日期”？
5. **部署/微信**：后端实际地址/域名、小程序正式 AppID/合法域名、微信订阅消息真实对接是否本期范围？（当前 `application.yml` 的 wechat 三项为空 = Mock）
6. **联调环境**：本机是否有可用 MySQL/Redis/RabbitMQ？如需，我可以在你确认后启动做一次 smoke 与并发验证（目前全部结论为静态审查）。

---

## 7. Git 与仓库状态

- **未执行任何 git 写操作**（无 add/commit/checkout/stash 等）；未修改任何源码。
- 新增文件仅 `review/` 下 3 份子报告 + 本汇总，当前 `git status --short` 显示 `?? review/`。
- 待你确认后再决定：是否先按 P0 修复、是否提交 `review/`、是否拆分提交。
