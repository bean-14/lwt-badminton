# LWT Course Booking System

多模块 Spring Boot 课程预约管理系统（羽毛球授课平台）：学生预约、教练排课/确认、请假审批、课时充值、站内通知、实时 WebSocket 推送与统计看板。

> 2026-12-24 完成一轮三端一致性修复（后端 + Web 前端 + 微信小程序），审查报告与修复记录见 `review/`。
> 接口契约以 `API.md` 为准（已按本次修复更新）。

## Architecture

```
lwt (parent)
├── lwt-common     # 统一响应、异常、JWT、拦截器、分页封装、基础配置
├── lwt-pojo       # 实体、DTO、VO
└── lwt-server     # Controller、Service、Mapper、WebSocket、RabbitMQ、启动类
```

- 后端：Spring Boot 3.2.5、Java 17（本机 Java 22 验证通过）、MyBatis-Plus 3.5.7、MySQL 8、Redis、RabbitMQ、STOMP WebSocket、JWT
- Web 前端（独立目录 `lwt-badminton-frontend`）：Vue 3 + Vite + TS + Element Plus（pure-admin）
- 微信小程序（独立目录 `lwt-badminton-wechat`）：原生小程序

## 仓库与分支（三端在同一个 git 仓库）

本仓库（`git@github.com:bean-14/lwt-badminton.git`）沿用原有“分支分端”的布局：

| 分支 | 内容 |
|---|---|
| `master` / 当前 `local` | 后端（`lwt-common`/`lwt-pojo`/`lwt-server`）、`sql/`、`scripts/`、文档、`review/` |
| `develop` | Web 前端（对应桌面 `lwt-badminton-frontend`，根目录即前端工程） |
| `wechat` | 微信小程序（对应桌面 `lwt-badminton-wechat`，根目录即小程序工程） |

日常开发时三端仍可作为独立目录分别运行；更新时切到对应分支提交（或用 `git worktree` 同时检出）。

## 业务规则（2026-12 确认）

| 规则 | 说明 |
|---|---|
| 授课模型 | 一个教练在同一排课可对 **N 个学生** 授课：同一排课可被多名学生预约，无容量上限 |
| 学生冲突 | 同一学生同一时间只能有一节课：任何教练、任何场地的有效预约（`pending` / `confirmed` / `leave_pending`）时间重叠即拒绝 |
| 排课冲突 | 排课创建/启用时校验：同一教练任意场地不能时间重叠；同一场地任意教练不能时间重叠 |
| 扣课时 | 教练确认（`pending → confirmed`）时原子扣 1 课时；确认失败/课时不足整体回滚 |
| 请假 | `confirmed` 且日期晚于今天：自动取消并退还 1 课时（`cancelled`）；当天请假：`leave_pending` 等待教练审批；`leave_pending` 过期自动 `completed` **不退款**（已确认的产品决策） |
| 取消 | 仅 `pending` 可取消；`confirmed` 需走请假 |
| 过期 | `confirmed` 过期 → `completed`；`pending` 过期 → `no_confirm`；`leave_pending` 过期 → `completed`；列表查询时触发 + 每分钟定时兜底 |
| 统计口径 | “已上课”只统计 `completed`；看板另返回 `totalVenues` / `totalCoaches` / `totalStudents` 原始总数 |
| 注册 | `/auth/register` 仅允许 `student` / `coach`（学生、教练可自助注册），**禁止注册管理员**；管理员由初始化或后台创建 |
| 管理员通知 | 新预约 / 请假申请会通知所有启用管理员：WS `/topic/admin/{userId}` + 落库，可在通知中心查看 |

## 数据库

| 表 | 说明 |
|---|---|
| `sys_user` | 用户（student / coach / admin），含 `remaining_hours`、`status`、`deleted` |
| `venue` | 场地 |
| `coach_schedule` | 教练排课（可预约时段） |
| `booking` | 预约记录（含 `start_time`/`end_time`/`leave_reason`/`leave_time`） |
| `recharge_record` | 课时充值记录 |
| `notification` | 站内通知（WebSocket 推送同时落库） |

**统一使用 `sql/schema.sql`**（可重复执行，会重建 `lwt_booking` 库内的表并恢复默认数据）：

```bash
mysql -u root -p < sql/schema.sql
```

> 注意：本机原有的 `lwt` 库属于另一个 Flyway 项目（`users`/`slot_classes` 等表），**不要覆盖**。
> 本项目默认使用独立数据库 `lwt_booking`；如需换库，请通过环境变量 `DB_URL` 指定并同步修改 `schema.sql`。
> `sql/lwt.sql` 是旧版快照，已废弃（缺 `start_time/end_time` 与 `notification`）；`sql/migration_add_leave.sql` 已改为幂等脚本，仅用于旧库补列；`sql/notification.sql` 可单独补建通知表。

## 配置

`lwt-server/src/main/resources/application.yml` 支持环境变量：

| 变量 | 默认值 | 说明 |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/lwt_booking?...` | 数据库连接（默认 `lwt_booking`） |
| `DB_USERNAME` | `root` | MySQL 用户 |
| `DB_PASSWORD` | 空 | MySQL 密码（默认不再内置弱口令；本机由 `application-local.yml` 或环境变量提供） |
| `JWT_SECRET` | 内置开发密钥 | JWT 签名密钥，**生产必须配置 ≥32 字节随机值** |
| `JWT_EXPIRATION` | `86400000` | JWT 有效期（毫秒，默认 **24h**；Web 端 Cookie / Redis 会话同步为 24h） |
| `CORS_ALLOWED_ORIGINS` | 本地 Vite 端口 + `https://servicewechat.com` | CORS / WebSocket 允许的 Origin 白名单（逗号分隔）；生产改为实际前端域名 |
| `MQ_CONSUME_DLQ` | `false` | 是否消费死信队列；默认 `false` 时失败消息保留在 `booking.notify.dlq` 供人工重放 |
| `AVATAR_STORAGE` | `auto` | 头像存储：`auto`（OSS 配置齐全则用 OSS，否则本地）/ `oss` / `local` |
| `AVATAR_MAX_SIZE_KB` | `2048` | 头像大小上限（默认 2MB） |
| `AVATAR_LOCAL_DIR` / `AVATAR_PUBLIC_BASE_URL` | `uploads` / `/uploads` | 本地头像目录与公开 URL 前缀（`uploads/` 已 gitignore） |
| `OSS_ENDPOINT` / `OSS_BUCKET` | 空 | 阿里云 OSS Endpoint / Bucket（生产头像存储） |
| `OSS_ACCESS_KEY_ID` / `OSS_ACCESS_KEY_SECRET` | 空 | OSS AccessKey（**仅环境变量，不提交仓库**） |
| `OSS_PUBLIC_BASE_URL` | 空 | 可选 CDN/自定义公开域名；留空为 `https://{bucket}.{endpoint-host}` |

**本机开箱即用（推荐）**：`application.yml` 默认激活 `local` profile，会读取同目录下被 `.gitignore` 忽略的 `application-local.yml`。
本机已经创建该文件（写入本机 MySQL 口令），所以**直接启动即可，不需要手动设置 `DB_PASSWORD`**。
换机器/换口令时：复制 `application-local.yml.example` 为 `application-local.yml`，填入你的 MySQL 密码即可（模板见
`lwt-server/src/main/resources/application-local.yml.example`）。没有该文件的环境会回退到 `application.yml` 默认值或环境变量。

> 常见故障：管理端登录提示“请求失败”，且各列表页都报错——通常是后端连不上 MySQL（`/auth/login` 返回 `code:500 "System error"`）。
> 检查后端日志里的 `Access denied for user 'root'` / Hikari 连接错误，确认 `application-local.yml`（或 `DB_PASSWORD`）与本机 MySQL 口令一致；改完重启后端即可。
> 注意不要再用“旧 jar / 旧 target”启动；修改配置或代码后请重新构建。
> `target/` 已被 `.gitignore` 忽略；本机构建产物/可执行 jar 会包含 `application-local.yml`，请勿提交或对外分发。

依赖的中间件需提前启动：**MySQL 8、Redis（默认 localhost:6379）、RabbitMQ（默认 guest/guest，localhost:5672）**。
登录会把会话令牌写入 Redis（`user:token:{userId}`），退出登录会吊销；Redis 不可用会导致登录/鉴权失败。
Web 端与小程序登录令牌有效期均为 **24 小时**：后端 JWT 过期时间、Redis 会话 TTL、前端 Cookie/本地过期时间保持一致；过期后请求返回 401，前端自动清会话并跳转登录页。

## 运行

```powershell
# 1) 初始化数据库（首次或需要重置演示数据时）
mysql -u root -p < sql/schema.sql

# 2) 构建并启动（本机已配置 application-local.yml，无需再设置环境变量）
.\mvnw.cmd clean package -DskipTests
java -jar .\lwt-server\target\lwt-server-0.0.1-SNAPSHOT.jar
# 或：.\mvnw.cmd -pl lwt-server -am spring-boot:run
# 如需改用环境变量：$env:DB_PASSWORD = '你的MySQL密码'，再启动
```

服务端口：`http://localhost:8080`。Web 前端默认 `VITE_API_URL=http://localhost:8080`；小程序的 `BASE_URL` 在 `lwt-badminton-wechat/utils/config.js`。

### 部署到服务器（Docker Compose）

仓库自带 `deploy/` 部署套件：MySQL + Redis + RabbitMQ + 后端 + Nginx 前端（后端镜像见根目录 `Dockerfile`），支持 Ubuntu 与 Alibaba Cloud Linux 3。
首次部署在服务器 `deploy` 目录下执行 `bash init-env.sh http://你的公网IP` 生成随机密码配置；2 核 2G 小内存服务器先 `bash setup-swap.sh 2` 再加 swap，并按手册 §7.2 分开构建。
完整步骤、验证、安全加固、更新与备份见 **[deploy/DEPLOY.md](deploy/DEPLOY.md)**。

### 默认账号

| 用户名 | 密码 | 角色 | 课时 |
|---|---|---|---|
| admin | admin123 | 管理员 | 0 |
| coach1 / coach2 | coach123 | 教练 | 0 |
| student1 | student123 | 学生 | 10 |
| student2 | student123 | 学生 | 5 |

> 2026-12-27 已把原 `lwt` 库的数据映射迁移进 `lwt_booking`（保留以上演示账号，新增以下迁移账号）：
> - 教练：`coach3`（测试教练）、`coach4`（黄教练）、`coach5`（林教练），口令 `coach123`
> - 学生：`student3`～`student12`（王小明、李小红、张小强、刘小芳、赵大宝、钱二宝、孙三宝、周小杰、吴小丽、郑小天），口令 `student123`，课时来自原 `credit_accounts.balance`
>
> 迁移前数据：3 个场地（演示馆/练习场B/流星雨）、95 条历史排课、6 条已完成预约、3 条充值记录、9 条通知。
> 完整字段映射、未迁移表（旧代码无对应模型）与备份位置见 `review/lwt-data-migration-2026-12-27.md`；
> 迁移脚本 `scripts/migrate_lwt_to_lwt_booking.sql`（只增不删、可重复执行）。源 `lwt` 库未被修改。

> 默认口令是公开的初始化口令，仅用于本地演示/验收；正式环境请修改口令与 `JWT_SECRET`。
> 管理员在后台新增的用户由后端做 **BCrypt** 哈希后入库，可直接登录。历史账号的 MD5 口令仍可登录，首次登录成功后自动升级为 BCrypt。

## 主要接口（完整见 API.md）

- Auth：`POST /auth/login`、`POST /auth/register`（student/coach）、`POST /auth/logout`、`GET /auth/info`（需登录）、`POST /auth/profile`
- Student：`GET /student/schedules|bookings|history`（分页 `PageHelper`）、`POST /student/book/{scheduleId}`、`POST /student/cancel/{bookingId}`、`POST /student/leave/{bookingId}?reason=`、`GET /student/coaches`、`GET /student/info`
- Coach：`GET /coach/venues`、`POST /coach/schedule`、`GET /coach/schedules|bookings`（分页）、`PUT /coach/schedule/{id}/toggle?enable=`、`DELETE /coach/schedule/{id}`（归属校验+有效预约拦截）、`POST /coach/confirm/{id}`、`POST /coach/reject/{id}`、`POST /coach/handle-leave/{id}?action=approve|reject`
- Admin：`GET /admin/venues|coaches|students`（分页，`pageSize≤100`；`coaches|students` 支持 `status=0|1` 且默认包含被禁用用户）、`POST/PUT /admin/venue`（DTO：`name` 必填且不可重名、`location` 可选；不可改 `status/id/createTime`）、`DELETE /admin/venue/{id}`（有排课/预约记录时拦截）、`POST /admin/user`（BCrypt）、`PUT /admin/user/{id}/status?enable=`、`PUT /admin/user/{id}/role?userType=`、`PUT /admin/user/{id}/password`、`POST /admin/recharge`（1–999）、`GET /admin/dashboard`、`GET /admin/stats/venue|coach|student`（仅 `completed`）
- 通知：`GET /notifications/page?pageNum=&pageSize=`（Phase A 真正分页）、`GET /notifications/unread-count`（未读数）、旧 `GET /notifications?limit=` 兼容保留；`PUT /notifications/read/{id}`（归属校验、重复标记幂等）、`PUT /notifications/read-all`（单条 UPDATE，无 body）、`DELETE /notifications`
- 头像：`POST /user/avatar`（multipart `file`，返回 URL；OSS/本地自动或显式配置）、`DELETE /user/avatar`；`/auth/info` 返回 `avatarUrl`；本地 `/uploads/**` 公开访问
- 权限：`/auth/login` data 与 `/auth/info` 返回 `permissions`；静态角色权限码见 API.md 第 14 节；后端 `@RequirePermission` 校验（无权限 code=1006）
- 在线状态：`POST /user/online`、`POST /user/offline`（仅状态标记，**不决定是否推送**）；Phase A 起 WS 会话集合 `user_ws_sessions:{userId}` 精确计数，多标签页关一个仍在线，最后一个断开才离线
- WebSocket：STOMP 原生端点 `/ws-native`（Web/小程序均用此端点；`/ws` 为 SockJS 兼容端点）
  - 学生 `/topic/student/{id}`、教练 `/topic/coach/{id}`、管理员 `/topic/admin/{id}`；CONNECT 需 `Authorization: Bearer <token>`；只允许订阅自己的频道，禁止客户端向 `/topic/**` 发送消息
- 消息类型：`BOOKING_NEW`、`BOOKING_CONFIRMED`、`BOOKING_REJECTED`、`LEAVE_NEW`、`LEAVE_AUTO_APPROVED`、`LEAVE_APPROVED`、`LEAVE_REJECTED`

### 分页结构

列表接口返回：

```json
{ "code": 200, "msg": "success", "data": { "pageNum": 1, "pageSize": 10, "total": 23, "pages": 3, "list": [ ... ] } }
```

查询参数：`pageNum`（默认 1，≥1）、`pageSize`（默认 10，1–100）；越界/类型错误返回 `code=400` 中文提示。Web/小程序均已适配分页。

### 2026-12-28 P2 加固摘要

- **输入校验与错误响应**：DTO 加 Jakarta Validation + `@Valid`；`MethodArgumentNotValid`/`ConstraintViolation`/缺参/类型错误/坏 JSON 统一 `code=400` 中文提示；错误消息全部中文化；方法不支持 405、登录限流 429。
- **登录安全**：用户名不存在与密码错误统一 `1003 用户名或密码错误`；同一用户名连续失败 5 次锁定 15 分钟（Redis，首次失败起 10 分钟窗口）；密码改 BCrypt，兼容旧 MD5 并在登录成功后自动升级。
- **CORS / WS 来源**：由 `CORS_ALLOWED_ORIGINS` 白名单控制（默认本地 Vite 端口 + `https://servicewechat.com`），不再 `*` + credentials。
- **通知**：列表上限（默认 100/最大 200）；`read-all` 单条 UPDATE；`markRead` 归属校验并幂等。
- **场地/用户管理**：场地新增/更新改 DTO（字段白名单、名称非空/去重/长度校验）；管理员用户列表包含禁用用户并支持 `status` 筛选；`/admin/user` 管理接口已在 12-27 补齐。
- **性能/代码质量**：预约/排课 VO 组装由 N+1 改批量查询；历史/可预约/教练排课均按日期+时间排序；移除未使用的非分页重载与 `getStudents()`。
- **MQ / DLQ**：DLQ 默认不消费（消息保留供人工查看/重放，`MQ_CONSUME_DLQ=true` 才记录并 ACK）；开启 publisher confirms/returns 日志；`max-attempts=3` 明确为“首次 + 2 次重试”。
- **微信通知**：`RestTemplate` 连接 3s/读取 5s 超时；`access_token` Redis 缓存（提前 5 分钟刷新）；JSON 解析 `errcode`；修正模板文案/跳转页。**真实对接仍需 AppID/模板与用户 openId 绑定，当前配置为空时仍为 Mock。**
- **在线状态**：移除未使用的 `isUserOnline`；文档明确在线标记不参与推送决策。
- **测试**：新增 JUnit 5 单元测试 `lwt-common/src/test`（JwtUtils 4 + PageHelper 1）；其余沿用三端冒烟脚本。
- **未做/限制**：MQ 仍只覆盖“新预约”事件，未做本地消息表/outbox；`touser` 仍为 `OPENID` 占位；`hasPerms` 仍恒 true；微信真实对接、HTTPS/正式域名部署待办。

### 2026-12-28 Phase A 摘要（通知分页、在线计数、静态权限、头像、CI）

- **通知真正分页**：新增 `/notifications/page`（`PageHelper`）与 `/notifications/unread-count`；旧 `/notifications?limit=` 保留兼容；Web/小程序通知中心改分页/加载更多，铃铛角标改读未读接口。
- **多标签页在线**：WS CONNECT 注册 sessionId 到 Redis Set `user_ws_sessions:{userId}`；DISCONNECT 仅移除自己，最后一个会话断开才清除 `user_online:{userId}`；`/user/offline` 与登出清空全部会话（实测 2 个 WS 关 1 个仍在线）。
- **静态角色权限**：`PermissionCatalog` 定义三角色权限码；`/auth/login`、`/auth/info` 下发 `permissions`；后端关键接口加 `@RequirePermission`（无权限 1006）；前端 `hasPerms`/`v-perms` 按服务端 permissions 生效，按钮按权限显示（不再恒 true）。
- **头像跨设备（OSS/本地）**：新增 `sys_user.avatar_url`（`sql/migration_phase_a_20261228.sql` 可重复执行）；`POST/DELETE /user/avatar`；JPG/PNG/WebP ≤2MB（文件头魔数校验）；`AVATAR_STORAGE=auto` 时 OSS 配置齐全走阿里云 OSS，否则本地 `uploads/` 兜底（生产建议 `AVATAR_STORAGE=oss` + `OSS_*`，见 API.md §14）；替换/删除会删除旧对象；前端移除 localStorage base64 头像。
- **CI / 依赖 / 密钥扫描**：master `backend-ci`（`mvn clean package` + JUnit + gitleaks）、develop `web-ci`（ESLint + typecheck + `pnpm run build`）、wechat `wechat-ci`（JS/JSON 检查）。三端已在 GitHub Actions 实际跑通（web-ci 曾因干净克隆缺少空 `mock/` 目录失败，已补 `mock/.gitkeep` 修复）。`.github/dependabot.yml` 曾添加、因自动创建 14 个 PR（含 jjwt 0.13/actions 大版本，需人工评估）已移除；已打开 PR 需手动关闭/评估。GitHub public 仓库的 Actions/gitleaks 免费；可在 Settings→Security 手动开启 Dependabot alerts / Secret scanning / push protection。
- **测试**：JUnit 8（JwtUtils 4 + PageHelper 1 + PermissionCatalog 2 + OSS SDK 加载 1）；Phase A API 回归（通知分页/未读、头像上传/替换/删除/校验、权限下发）与 WS 多标签在线 14 项通过；详见 `review/phase-a-2026-12-28.md`。

### 2026-12-28 Web 移动端适配摘要（≤768px）

- **问题**：390px 下欢迎页 4 张卡片并排逐字换行、课时充值 16/8 两列挤压、表格 `fixed="right"` 操作列把其余列挤没、分页被裁、M12 头部按钮溢出、对话框固定 860/380px 超出屏幕。
- **方案**：新增 `src/style/mobile.scss`（在 `main.ts` 中位于 Tailwind / Element Plus CSS **之后**导入才生效）；收窄页面/卡片留白、卡片头部换行、`el-form :inline` 纵向铺满、分页隐藏每页条数/跳转并居中换行、对话框自适应且表单项纵向堆叠、通知面板不超屏；欢迎页统计/快捷操作 2 列、看板 2×2、课时充值上下堆叠、信息页头像行可换行；10 个页面移除 `fixed="right"`，宽表保留全部列并横向滚动（卡片内自动提示“左右滑动表格查看完整内容 →”）。
- **取舍**：移动端宽表为横向滚动（非卡片重排）；桌面端也不再固定操作列，窄桌面宽表会横向滚动；`:has` 提示旧浏览器不显示（不影响功能）；未在实体手机实测（无头 Edge 390 / 360）。
- **测试**：新增 `scripts/ui-mobile-smoke.mjs`（390×844，三角色 20 路由 + 对话框 + 登录页 + 看板导出按钮，68 项全过）；360px 小屏全部页面无整页横向溢出；桌面 UI 冒烟 49/49；详见 `review/mobile-adaptation-2026-12-28.md`，改前/改后截图见 `review/mobile-2026-12-28/`。

### 2026-12-29 上课统计导出（两个 Excel：上课明细 + 趋势汇总）

> 2026-12-28 曾上线单文件完整报表（5 个 sheet，现保留为 API `type=all` 兼容）；按“两个导出表”的要求，2026-12-29 看板按钮拆为两个独立导出：

- **入口**：管理员 `/admin/dashboard` 筛选栏两个按钮（均需 `admin:report:export`，仅 admin 角色；`hasPerms` 控制显隐；跟随当前日期筛选）：
  - **导出上课明细**（`type=detail`）→ `LWT-上课明细-{区间}-{时间}.xlsx`，单表 `上课明细`：序号、**上课日期、场地、上课时间、学生、教练**（每节课每名学生一行；`上课时间` 为 `HH:mm-HH:mm`；仅 completed，按日期/开始时间/预约ID 升序；空范围输出表头 + 暂无提示）。
  - **导出趋势汇总**（`type=summary`）→ `LWT-上课趋势汇总-{区间}-{时间}.xlsx`，8 个 sheet：
    - `趋势总览`：统计区间/时间/导出人/口径；已上课总次数、去重学生/教练/场地数、有课天数、有课月份数、总上课时长（分钟）、日均/月均上课次数、单日最高、单月最高、全量总数；
    - `按周汇总`：周次（ISO 周 `2026-W36`）、起止日期（周一~周日）、已上课次数、上课学生数、上课教练数、使用场地数、总上课时长（分钟）、累计已上课次数、环比变化、备注；自然周升序、空档周补 0（区间 >104 周仅列有课周）；
    - `按月汇总`：月份、已上课次数、上课学生数、上课教练数、使用场地数、总上课时长（分钟）、累计已上课次数、环比变化、备注；自然月升序、空档月补 0（首月环比 `—`；上月 0→`新增`；由有到无→`-100.0%`；其余按 %）；
    - `按季汇总`：季度（`2026-Q3`）、起止日期（自然季度 Q1 1-3 / Q2 4-6 / Q3 7-9 / Q4 10-12）、其余列同按周；空档季补 0（区间 >40 季仅列有课季）；
    - `按日汇总`：日期、星期、已上课次数、上课学生数、上课教练数、使用场地数、总上课时长（分钟）、累计已上课次数；按日升序、空白日补 0（区间 >366 天时仅列有课日期）；
    - `场地使用统计`、`教练上课统计`、`学生上课统计`：分类汇总（次数/占比/合计；教练含用户名/手机号；学生含用户名/手机号/学员分组/剩余课时）。
- **Web 上课趋势汇总（2026-12-29 新增，直接看趋势）**：管理员看板筛选栏下方新增“上课趋势汇总”卡片（位于原有场地/教练/学生图表之前），右上 **按周 / 按月 / 按季** 选项按钮（`el-radio-group`）：
  - 切换只重取 `GET /admin/stats/trend?granularity=week|month|quarter&startDate=&endDate=`（`admin:dashboard:view`），不影响看板其它数据；日期筛选变化时按当前粒度同步刷新；默认按月；
  - 卡片内容：合计摘要（已上课次数、学生/教练/场地数、总时长、有课周期、峰值）、ECharts 柱线图（柱=已上课次数、线=上课学生数）、明细表（周期、起止日期、已上课次数、学生数、教练数、场地数、总时长、累计、环比；环比颜色：负红/新增橙/正绿）；
  - 与趋势汇总 Excel **共用 `ClassTrendCalculator`**，周/月/季数字一致；自然周（周一~周日）/自然月/自然季；空档周期补 0；区间过大时仅列有记录周期并提示；首期环比 `—`、上期 0→`新增`、由有到无→`-100.0%`；
  - 说明区域已加宽：Web 趋势卡片底部为整宽浅底说明块（13px/24px 行高）、筛选栏统计口径占满整行；Excel `趋势总览` 说明列 B 100→160、行高加大，`报表概览` 说明列 100→140，按周/月/季 `备注` 列 16→24（`review/trend-2026-12-29.md` §8）。
  - 移动端 390/360：三个按钮不超屏、趋势表可横向滑动。
- **接口**：`GET /admin/report/export?type=detail|summary|all&startDate=&endDate=`（`type` 默认 `all`，返回 12-28 的完整 5-sheet 报表；页面已不显示旧按钮）；xlsx 附件（UTF-8 `Content-Disposition`、`Cache-Control: no-store`、`Content-Length`）。日期不合法/`type` 非法 → 业务码 400；学生/未登录 → 403/401（统一 JSON，前端按 Blob 类型解析为中文提示，不会把 JSON 当 xlsx 下载）。
- **口径**：与看板一致，仅 `completed` 预约、按 `booking.schedule_date` 过滤；总上课时长按 `start_time~end_time` 计算；学生/教练/场地数为去重计数；场地/教练/学生总数为全量原始总数（教练/学生仅启用）；占比分母为筛选范围内已上课总次数。
- **实现**：`AdminReportController`（type 分发）+ `ClassReportService`（补充明细 ID/用户/分组；`buildTrend`）+ `ClassTrendCalculator`（周/月/季/日聚合、补 0、累计、环比、峰值）+ `AdminTrendController`（`/admin/stats/trend`）+ `ClassReportExcelWriter`（`write` 完整报表 / `writeDetail` 单表 / `writeSummary` 趋势[周/月/季/日]；Apache POI 5.2.5）；前端 `getTrendSummaryApi` + 趋势卡片 + `exportClassReportApi(params, type)` + 两个导出按钮 + 文件名生成。详见 `API.md` §4.8/§4.9、`review/export-2026-12-29.md`、`review/trend-2026-12-29.md`。
- **验证**（2026-12-29；最初验证时库内 7 条 completed：09-06×4、09-07×2、12-28×1；**随后追加演示数据，最终 64 条 completed / 24 个班课，见下文“测试数据”与“教练端 / 学生端 Web 页面”**）：`scripts/export-smoke.mjs` **28/28**；`scripts/trend-smoke.mjs` **45/45**（week/month/quarter 周期格式、自然起止、补 0、累计、环比、跨粒度一致性、默认/非法/权限）；无头 Edge 实际点击两个导出按钮下载 + Web 三个选项切换 + openpyxl 核对（7 条快照时）：明细 7 行；按月 4 个月（9 月 6、10 月 0、11 月 0、12 月 1；7 次/7 学生/3 教练/2 场地/2159 分钟）；按周 18 周（W36=4、W37=2、W53=1，有课 3 周）；按季 2 季（Q3=6、Q4=1，环比 -83.3%）；8–10 月周 14 / 月 3 / 季 2；样例与截图 `review/export-2026-12-29/`、`review/trend-2026-12-29/`（趋势/历史截图已用最终数据重拍；导出样例 xlsx 仍是 7 条快照）。

### 2026-12-29 管理端“上课历史”（按班课 + 按学生/教练搜索）

- **入口**：管理端 → **上课历史**（`/admin/class-history`，位于数据看板之后）；独立页面直接看已上课历史，不必导出 Excel。
- **按班课排列**：同一 `schedule_date + start_time + end_time + venue_id + coach_id` 的 `completed` 预约合并为一个班课卡片，卡片含日期/星期、时间段/时长、场地/位置、教练（名字/@用户名）、`N 人班`、完整学生名单（名字/@用户名，胶囊）；按日期/开始时间倒序、最新在前；分页以**班课**为单位。
- **搜索**：关键词匹配学生或教练的昵称/用户名（包含、忽略大小写、trim）；范围 `全部（学生或教练）/ 仅学生 / 仅教练`（`searchType=all|student|coach`）；可选上课日期范围；查询/重置/回车/清空输入；点击学生/教练名字可直接按该人搜索。搜索命中时**保留整班名单**，命中学生/教练绿色高亮（“匹配教练”标签、当前搜索摘要与清除筛选）。
- **接口**：`GET /admin/class-history?keyword=&searchType=&startDate=&endDate=&pageNum=&pageSize=`（复用 `admin:dashboard:view` 只读权限；仅 `completed`）；返回 `PageHelper<ClassHistoryVO>`。`keyword` 最长 50 字；`searchType` 非法/日期倒置/pageNum<1/pageSize>100 → 400；学生 403、未登录 401。详见 `API.md` §4.10。
- **实现**：`AdminClassHistoryController` + `ClassHistoryService`（批量取用户/场地，按班课分组，班课级关键词过滤+分页）+ `ClassHistoryVO/ClassHistoryStudentVO`；前端 `src/views/admin/class-history/index.vue` + `getClassHistoryApi` + 管理端路由/菜单。
- **验证**：JUnit **24 项**（新增 `ClassHistoryServiceTest` 7 项：班课分组/完整名单/搜索范围/命中标记/分页/日期/校验）；`scripts/history-smoke.mjs` **37/37**（数据无关；当前 **24 个班课**）；UI 冒烟 **62/62**（含上课历史 6 项 + 学生时段班课 2 项）；移动冒烟 **76/76**（含上课历史/学生时段班课）；角色页面冒烟 `scripts/role-web-smoke.mjs` **33/33**；360 手工审计通过；截图 `review/class-history-2026-12-29/`（已用最终数据重拍：24 个班课/搜索王小明 9 个/黄教练 8 个 + 390/360 手机）；说明 `review/class-history-2026-12-29.md`。
- **取舍**：“班课”按预约自然合并（同一日期/时间/场地/教练），暂未显示 `slot_class` 的模板名称/学员分组；学生搜索显示整班名单而非仅命中学生；未搜索手机号；当前在内存分组/过滤/分页（数据量小；大数据可改 SQL 分组）。

### 测试数据（2026-12-29 追加）：`sql/seed-history-demo.sql`

- 已向当前库应用：**+18 个班课 / +52 条 completed / +18 条排课**（原 7 条 / 3 个班课保留）→ 当前 **59 条 completed、21 个班课、21 个有课日、11 名学生、6 名教练、3 个场地、7559 分钟**（日期 2026-08-16 ~ 2026-12-29）。
- **后续又追加 `sql/seed-role-web-demo.sql`**（角色页面演示：student1 历史 3 班/5 条、未来排课 8 个、student1 pending+confirmed、Coach Wang 待确认 1、时段班课模板 1 + 开放时段 3 + 1 条报名）→ **最终 64 条 completed / 24 个班课 / 24 个有课日 / 13 名学生 / 6 名教练 / 3 个场地 / 7889 分钟**，另有 pending 2、confirmed 1；月度 5/15/11/11/22，Q3 20 / Q4 44（+120.0%）。见下文“教练端 / 学生端 Web 页面”与 `review/test-data-2026-12-29.md` §6。
- 当前月度趋势：8 月 5、9 月 15、10 月 11、11 月 11、12 月 17；按季 Q3 20 / Q4 39（+95.0%）；按周 21 个桶（有课 19、空档 2），峰值 W37 6 次；按日 136 天补 0、有课 21 天，峰值 09-06 4 次。看板/趋势/导出/上课历史都会自动反映新数据。
- 幂等：连续执行两遍第二遍 0 新增；按 `学员+教练+场地+日期+起止时间+completed` 判重预约，按排课五元组判重 `coach_schedule`；不修改/不删除旧数据、不动 `remaining_hours`、不写 `slot_class/slot_signup`。
- 备份：应用前 `mysqldump` 至 `%TEMP%\lwt-booking-before-seed-20261229.sql`（仅本机临时、未入库；含用户数据勿提交/外发）。回退优先恢复该备份。
- 应用：`mysql -u root -p --default-character-set=utf8mb4 lwt_booking < sql/seed-history-demo.sql`；明细清单/数字/回退说明见 `review/test-data-2026-12-29.md`。
- 冒烟兼容：`history-smoke`（37）、`trend-smoke`（45）、`ui-smoke`（60）、`ui-mobile-smoke`（73）已改为数据无关（追加前 7 条/3 班课与追加后 59 条/21 班课均通过）；`export-smoke`（28）不依赖条数；JUnit 24 不变。当前种子下全部通过（2026-12-29 18:00 左右复跑）。
- 截图已用新数据重拍：`review/class-history-2026-12-29/`、`review/trend-2026-12-29/`；`review/export-2026-12-29/sample-*.xlsx` 仍是 7 条快照（要最新数据请重新导出）。

### 2026-12-29 教练端 / 学生端 Web 页面（仿小程序内容）

按小程序 `pages/index` / `pages/coach` / `pages/history` / `pages/slots` 的内容，把 Web 两端从基础表格升级为小程序同款卡片式工作台（路由、权限、后端接口不变）：

- **学生端**：
  - `可预约时段`（`/student/schedules`）：全部日期/日期筛选 + **全部教练/教练头像胶囊** + 时段卡片（开始—结束、教练、场地、日期/星期、已约人数、`待教练确认/已确认/请假待审批/时段冲突/预约` 按钮）+ 预约确认弹窗 + 分页；
  - `我的预约`（`/student/bookings`）：日期 + 全部日期 + **“时段班课报名”入口卡** + 预约卡片（开始/结束时间块、状态、请假原因/时间、预约时间）+ 取消预约/申请请假 + 分页；
  - **`时段班课`（`/student/slots`，新增菜单）**：Hero 分组提示（初级组/未分组警告）+ `可报名时段 / 我的报名` 页签 + 时段卡片（截止倒计时、已报名/本组/最低开班人数、报名确认）+ 我的报名（状态/未入班原因/取消报名/查看我的预约）+ 报名说明；
  - `上课历史`（`/student/history`）：**已上课时 / 教练数 / 总时长(时) 三项统计** + 日期徽标记录卡片 + 分页；
  - `个人信息`（`/student/info`，即“我的”）：头像/剩余课时/资料 + **快捷入口（通知中心/我的预约/时段班课/上课历史/修改昵称）** + 修改昵称（`/auth/profile`）+ 退出登录。
- **教练端**：
  - `排课管理`（`/coach/schedules`）：排课卡片（日期徽标、时间、场地、已约人数、启用状态、开关、删除）+ **卡片内联“新增排课”表单**（日期/场地/开始/结束）+ 日期筛选/分页；
  - `预约列表`（`/coach/bookings`）：学生预约卡片（头像首字/学生/场地/日期/时间/状态/请假原因）+ 待确认 **拒绝/接收预约**、请假待审批 **拒绝请假/同意请假** + 分页；
  - `个人信息`（`/coach/info`，即“我的”）：头像/资料 + **通知中心/修改昵称** 快捷入口 + 退出登录。
- **新增前端代码**：`src/api/studentSlot.ts`、`src/views/student/slots/index.vue`；重写学生 `schedules/bookings/history`、教练 `schedules/bookings`；扩展两端 `info`；`src/router/modules/student.ts` 增加 `/student/slots`。**无后端 Java/接口/schema/权限变更**（时段班课复用已有 `/student/slotclass/profile`、`/student/time-slots`、`/student/signups`、`/student/time-slots/{id}/signup`、`/student/signups/{id}/cancel`）。
- **演示数据**：`sql/seed-role-web-demo.sql`（已应用；idempotent）→ student1 历史 3 班 / 5 条 completed；8 个未来启用排课；student1 pending+confirmed 各 1、Coach Wang 待确认 1（student2）；时段班课模板 1 + 开放时段 3 + student1 已报名 1 条。**当前库：completed 64 / 班课 24 / 有课日 24 / 学生 13 / 教练 6 / 场地 3 / 7889 分钟；另有 pending 2、confirmed 1；月度 5/15/11/11/22，Q3 20 / Q4 44（+120.0%），W37 6 次，按日 136 天（有课 24）**。明细见 `review/role-web-2026-12-29.md`、`review/test-data-2026-12-29.md`。
- **验证**：`scripts/role-web-smoke.mjs` **33/33**（学生 5 页 + 教练 3 页结构/交互/弹窗/筛选/表单/no-error）；`ui-smoke` **62/62**（+学生时段班课 2 项）；`ui-mobile-smoke` **76/76**（+时段班课路由 3 项）；360 审计：学生 5 页 + 教练 3 页均 `docW=360`、卡片不溢出；JUnit 24、export 28/28、trend 45/45、history 37/37 均通过；截图 `review/role-web-2026-12-29/`（学生 5 页 + 教练 3 页桌面/390，含教练筛选、新增排课表单、时段班课已报名/我的报名）。
- **取舍**：Web 学生可预约/我的预约默认全部日期（小程序默认今天/全部日期按钮）；未做 Web 注册页；通知沿用全局通知中心；时段班课 Web 仅学生端；`role-web-smoke` 依赖两条演示种子（不含种子时部分演示数据断言不适用）；时段班课截止时间为固定日期（过期后开放列表自然为空）。

### 2026-12-29 Web 端 UI 改版：AI 平台深色主题（参考 `token.aitoolbox.xin`）

> **后续（21:15）：已实现浅色主题（同样参考参考站浅色模式）并改为默认浅色，登录/注册/顶栏可一键切换深色，刷新保持；最新见下方《2026-12-29 浅色主题（默认）+ 双主题切换》。本节保留首次深色改版记录，其中“默认深色 / 强制暗色 / 登录页移除主题开关”等已被双主题版取代。**

按用户提供的 AI 网关落地页（New API）的视觉语言，对全站 Web UI 做主题级改版（仅借鉴风格，不复制品牌/文案/图片/代码）：

- **风格**：深墨色底（`#070b10`）+ 青绿/蓝/紫环境光晕 + 细网格；大号粗体 + 蓝→紫渐变标题；玻璃拟态卡片（细边框/圆角/内高光/模糊）；亮蓝渐变胶囊主按钮；mono 状态小字（`POST /auth/login`、`● 200 READY`、`SMART COURT`）；青绿/蓝/紫/琥珀图表色板。
- **登录 / 注册页重做**：Hero 落地页 + 玻璃登录面板（`让每一场训练 / 清晰可约，有迹可循`、功能 chips、3 项统计条、演示账号提示、mono 状态脚）；注册页同款 Hero + 双列注册表单；原有登录/注册逻辑、输入框 placeholder、按钮文案全部保留；移动端 390 无溢出。**注册页 `/register` 原本已存在，本次一并改版**（上一节“未做 Web 注册页”指此前未新增独立注册页）。
- **全局主题**（`src/style/aitoolbox.scss`）：强制暗色 + Element Plus 全组件暗色覆盖（卡片/按钮/输入/下拉/日期/表格/分页/弹窗/消息框/标签/描述列表/开关等）；侧边栏渐变 + 胶囊菜单 + 蓝紫 active；navbar/tags-view 毛玻璃；修复 pure-admin `layout-theme-default.css` 的子菜单深红高优先级背景；学生/教练/管理端上课历史卡片、时段班课 Hero、Coach 胶囊、时间块、我的菜单等全部暗色重绘。
- **看板 ECharts**（`src/views/admin/dashboard/index.vue`）：暗色坐标轴/分割线/图例/tooltip；场地蓝、教练青绿、学生紫渐变柱；趋势蓝柱 + 青色折线（渐变面积）。
- **配置**：`public/platform-config.json` 默认 `DarkMode=true / OverallStyle=dark / Theme=default / EpThemeColor=#3B9EFF / TooltipEffect=dark / HideFooter=true / ResponsiveStorageNameSpace=responsive-v2-`（旧浅色偏好重置）；`src/main.ts` 末尾导入主题与 auth 样式、启动加 `dark` 类。
- **不改**：路由、权限、API、store、业务逻辑、演示数据、后端 Java/接口/schema。登录页的主题切换开关随新版落地页移除，当前为深色主题；设置面板的浅色选项仍在但主题规则以深色为主，完整浅色主题可后续单独适配。
- **验证**：`role-web-smoke` **33/33**、`ui-smoke` **62/62**、`ui-mobile-smoke` **76/76** 全部通过；登录页 390 `docW=390`；截图流程（登录/注册/看板/上课历史/用户/欢迎/通知/学生 5 页/教练 3 页）无控制台异常；ESLint / typecheck / build 通过；JUnit 24、export 28/28、trend 45/45、history 37/37 未受后端/数据变更影响（本轮未改后端/数据，未重跑）。
- **截图 / 说明**：`review/ui-ai-2026-12-29/`（登录桌面+390、注册、看板、管理端历史/用户/欢迎/通知、学生 5 页桌面+390、教练 3 页桌面+390）；`review/ui-ai-dark-2026-12-29.md`。此前 `review/role-web-2026-12-29/`、`review/class-history-2026-12-29/`、`review/trend-2026-12-29/`、`review/export-2026-12-29/` 截图为改版前浅色版，保留作对照。
- **提交**：`develop`（主题/登录/注册/看板/文档）与 `master`（截图/说明/文档）。

### 2026-12-29 浅色主题（默认）+ 双主题切换（参考 `token.aitoolbox.xin` 浅色模式）

按用户“浅色的也按照参考站来，然后默认为浅色”的要求，二次改版：

- **默认浅色**：`platform-config.json` → `DarkMode=false / OverallStyle=light / Theme=default / EpThemeColor=#3B9EFF / HideFooter=true / ResponsiveStorageNameSpace=responsive-v3-`（旧深色偏好自动重置）；`main.ts` 不再强制加 `dark`，改为引入 `aitoolbox-dark.scss` → `ai-auth.scss` → `aitoolbox-light.scss`。
- **参考站浅色视觉**（无头 Edge 实测其浅色模式）：纯白底 + 天蓝/薄荷/淡紫柔光 + 浅灰细网格；近黑文字；蓝→紫渐变标题；浅蓝徽章；白玻璃卡片；蓝渐变主按钮 + 白底描边次按钮；mono 状态脚。不是简单反相。
- **主题隔离**：原 `aitoolbox.scss` 改名 `aitoolbox-dark.source.scss`，新增 `scripts/build-aitoolbox-dark.cjs` 生成 `aitoolbox-dark.scss`（编译后逐条规则加 `html.dark` 前缀；深色视觉与上一版一致）；新增 `aitoolbox-light.scss`（`html:not(.dark)`）：
  - 浅色侧边栏白玻璃 + 蓝→紫渐变 active 胶囊（白字）+ 父级淡蓝、深色字；navbar/tags 白玻璃；
  - 白玻璃卡片、蓝渐变主按钮/浅色 plain、白底输入/弹层、浅色表格/分页/单选/标签/弹窗/消息框/描述列表/表单标签；
  - 学生/教练/管理端卡片页复用原浅色 scoped 样式并补充白玻璃/hover 淡蓝/已报名淡绿；`上课历史`/`时段班课` Hero 改为白+蓝/薄荷柔光玻璃、统计数字蓝紫渐变；登录/注册页浅色（Hero 深色标题 + 渐变高亮、白玻璃面板、白底输入）。
- **深浅色一键切换**：新增 `src/components/ThemeToggle/index.vue`（`useDataThemeChange` + `useDark`），放在登录页、注册页顶部与应用顶栏（通知铃铛右侧）；太阳/月亮图标 + title 同步；状态写入 `responsive-v3-layout`，**刷新后保持**；设置面板原有浅色/深色/系统选项仍可用。
- **看板 ECharts 随主题换色**：`useDark()` + `chartTheme` 计算画板，浅色=浅色坐标/白底 tooltip/蓝/青/紫渐变柱/深青折线，深色=上一版暗色画板；`watch(isDark)` 重绘四图。
- **验证**（默认浅色，preview 8849 构建 + 8080 后端）：`role-web-smoke` **33/33**、`ui-smoke` **62/62**、`ui-mobile-smoke` **76/76**；全新 profile 首屏白底、`html.layout-theme-light`；登录/注册/顶栏切换、深色刷新持久化、active 渐变、浅色/深色看板、学生端深色回归、390 登录/角色页均通过；截图（24 张）`review/ui-ai-light-2026-12-29/`；说明 `review/ui-ai-light-2026-12-29.md`；ESLint/typecheck/build（3.69 MB）通过；无后端/数据/接口改动（JUnit 24、export 28、trend 45、history 37 沿用上一轮结果）。
- **取舍**：默认浅色；深色保留上一版视觉；未改“系统”跟随逻辑；深色文件为生成产物（改 `aitoolbox-dark.source.scss` 后运行 `node scripts/build-aitoolbox-dark.cjs`）。
- **提交**：`develop`（浅色主题/切换/看板/文档）与 `master`（浅色截图/说明/文档）。

### 2026-12-29 晚续：教练端“查看课程报名学生”（hover 前五 + 省略号 + 详情页）

按用户需求为教练端排课卡片新增“报名学生”组件与详情页：

- **组件** `ScheduleEnrollPreview`（排课卡片内，每条排课显示）：`报名学生` + 前 5 位报名学生头像（按报名先后，6 套渐变首字头像）；**超过 5 位时末尾显示“…”头像** + 人数；鼠标**悬浮**弹出浮层，展示前 5 位学生（报名序号、姓名/账号、手机号、分组、剩余课时、状态、报名时间）；多于 5 位时底部显示 **“…” + 还有 N 位学生，点击查看全部**；**点击组件或浮层**进入详情页；≤5 位显示“已展示全部报名学生”并展示全部；0 人/加载/错误均有提示。
- **详情页** `/coach/schedules/:id/students`（`CoachScheduleStudents`，`showLink:false` 隐藏路由）：课程摘要 Hero（日期/时间/场地/教练/排课号/启用状态）+ 统计（报名学生/当前有效/待确认/已完成）+ **所有报名学生完整信息**（报名序号 #1~#N、头像、姓名、账号、手机号、学员分组、剩余课时、状态、报名时间、确认时间、预约单号、请假原因/时间）；支持状态筛选（全部/待确认/已确认/请假待审批/已完成，带人数）、关键词搜索（姓名/账号/手机号）、清空筛选、刷新、返回排课管理；404/403 错误态；浅色/深色 + 桌面/390 适配。
- **数据口径**：名单 = `pending/confirmed/leave_pending/completed`（**含已完成**；不含 `cancelled/rejected/no_confirm`），按 `create_time` 升序（同时间按 ID）；同一学生多条有效记录保留最早；`total`=去重报名学生数，`activeCount`=pending+confirmed+leave_pending（与排课卡片“已约 N 人”一致），另有各状态计数。历史课程可能“已约 0 人 / 报名学生 3 人（已完成）”，浮层与详情页标注“含已完成”。
- **新接口**：`GET /coach/schedules/{scheduleId}/students`（`coach:schedule:view` + 仅教练本人）：返回 `CoachScheduleStudentsVO { schedule, total, activeCount, pendingCount, confirmedCount, leavePendingCount, completedCount, students[] }`；`students[]` 含 `bookingId/studentId/username/nickname/phone/avatarUrl/groupId/groupName/remainingHours/status/createTime/confirmTime/leaveReason/leaveTime`。他人排课 403、不存在 404、未登录 401、学生/管理员 403；无新增权限/表/schema。
- **后端**：新增 `CoachEnrollmentService`（批量查学生/分组，无 N+1；去重；归属校验）、VO `CoachScheduleStudentsVO` / `CoachEnrollmentStudentVO`、`CoachController` 新端点；新增 JUnit `CoachEnrollmentServiceTest` 5 项（排序/前五数据/状态口径/字段/分组、去重、空名单、403、404）。
- **演示数据** `sql/seed-coach-enroll-demo.sql`（已应用，幂等；备份 `%TEMP%\lwt-booking-before-enroll-seed.sql`）：在 coach1 的 **2027-01-04 09:00-11:00 演示馆**排课新增 5 位 pending（王小明/李小红/张小强/刘小芳/赵大宝，报名 2026-12-28 09:00~09:04；原 Student Chen 12-29 10:40 第 6）→ 共 **6 位**，前五 hover、第 6 位仅详情；历史 12-26 课程 3 位 completed 用于“≤5 不省略、全部已完成”验证。**当前库**：completed 64 / 24 班课 / 7889 分钟不变；pending **7**、confirmed 1；coach1 预约 **11 条**（5 完成+6 待确认；第一页 10 条）、01-04 已约 **6 人**；student1 预约 5 条/历史 3 条不受影响。
- **验证**：JUnit **29 项**（+5）；新 `scripts/coach-enroll-smoke.mjs` **24/24**；`scripts/role-web-smoke.mjs` **42/42**（原 33 + 9 项报名学生：真实 hover 前五/省略/点击详情/字段/筛选/搜索；预约列表 10 张共 11 条/待确认 6）；`ui-smoke` **62/62**、`ui-mobile-smoke` **76/76**；390 排课/详情 `docW=390`、组件单行 29px（2 人 98px / 3 人 112px / 6 人 154px）；错误态/历史课程/深色/浅色实测通过；ESLint/typecheck/build（3.72 MB）通过。截图 `review/coach-enroll-2026-12-29/`（10 张：排课组件、浅/深 hover、历史 hover、详情浅/深/全页、404、390 排课/详情）；说明 `review/coach-enroll-2026-12-29.md`；`API.md` 新增 §3.2.1。
- **备注**：新种子使既有快照变化：`role-web-smoke` 33→42、JUnit 24→29、coach1 预约 6→11、01-04 已约 1→6（上文旧章节为当时快照）；详情页为隐藏路由，侧边栏/面包屑不高亮（页内有“返回排课管理”）；详情只读、无导出/联系学生；仅教练本人可看。
- **提交**：`develop`（组件/详情页/路由/样式/文档）与 `master`（接口/服务/VO/JUnit/种子/冒烟/截图/文档）。

### 2026-12-30 教练端“重复添加时段”：模板 + 一键铺一天 / 一周 / 一个月

按用户需求在教练端排课管理新增：

- **入口**：排课管理工具栏 **“重复添加”**（`新增排课` 左侧）；打开弹窗（`BatchAddDialog`）。
- **时段模板**：场地 + 开始/结束时间；默认 **20:00–22:00**（晚间训练），快捷模板可一键切换：晚间训练 20:00–22:00 / 上午训练 09:00–11:00 / 下午训练 14:00–16:00；起始日期默认明天（不可选过去）；**记住上次模板**（localStorage `lwt-coach-schedule-template-v1`，下次打开自动带出并提示）。
- **重复范围**（三张可选卡片，实时显示日期区间与天数）：**一天**（1 天）、**一周**（连续 7 天）、**一个月**（连续 30 天）；起始日期起连续添加（含起始日）。预览显示：场地、时间、起止日期、共 N 个时段。
- **一键添加**：按钮“一键添加 N 个时段”调用 `POST /coach/schedule/batch`；逐日按单条排课相同规则校验；**冲突 / 场地被占 / 已过期日期自动跳过并列出原因**，其余正常创建（部分成功）；结果面板显示 `已添加 X 个时段，跳过 Y 个`、新增日期 chips、跳过日期+原因；可“继续添加”（自动从结束日次日起）或“完成”（关闭，列表回第一页、清空日期筛选并刷新）。
- **后端**：`POST /coach/schedule/batch`（`coach:schedule:manage`，仅教练本人）；`ScheduleBatchDTO {venueId,startDate,startTime,endTime,range}` → `ScheduleBatchResultVO {range,days,startDate,endDate,startTime,endTime,venueId,venueName,requested,created,skipped,createdDates[],skippedDetails[{date,reason}]}`；`CoachScheduleService#addSchedulesBatch` 循环复用 `addSchedule`（同一套校验/冲突/插入），捕获 `BusinessException` 记录跳过，方法 `@Transactional`；非法 range/过去起始日/时间倒置/无效场地/缺字段 400，未登录 401，学生/管理员 403。无新表/schema/权限码。`API.md` 新增 §3.1.1。
- **前端**：新增 `src/views/coach/schedules/components/BatchAddDialog.vue`（单表单校验、快捷模板、范围卡、预览、结果面板、继续添加、模板记忆、浅/深主题 + 390 适配）；排课管理接入“重复添加”按钮 + `@success` 刷新；`src/api/coach.ts` `addSchedulesBatchApi` + 类型；`src/style/coach-enroll.scss` 增加 `.batch-dialog` 宽度/移动端滚动规则。
- **演示日期续期**（因当前日期到 2026-12-30，旧 12-30 09:00 pending 已过期）：新增并应用 `sql/seed-role-web-refresh-2026-12-30.sql`（幂等；备份 `%TEMP%\lwt-booking-before-refresh-seed.sql`）→ 清理 student1 过期失效预约（1 条 no_confirm）；新增 **2027-01-05 09:00 演示馆 黄教练** 排课 + student1 pending；新增 **2027-01-06 14:00 练习场B 林教练** 排课。当前 student1 可预约 **9 个**（黄教练 3 个）、我的预约 **5 条**（pending 1 + confirmed 1 + completed 3）；completed 64 / 24 班课 / 7889 分钟不变；pending 7、confirmed 1；`coach_schedule` 128；coach1 预约仍 11 条。`role-web-smoke` 学生断言已做**日期无关化**（不再硬编码 2026-12-30 林教练、黄教练筛选数量改为范围断言）。
- **验证**：JUnit **37 项**（+`CoachScheduleBatchServiceTest` 8：day/week/month、冲突部分跳过、参数校验）；新增 `scripts/coach-repeat-smoke.mjs` **26/26**（day/week/month、重复跳过、本人冲突 6/1、场地占用 6/1、400/401/403、清理校验；测试排课全部清理，coach1 仍 3 个）；`role-web-smoke` **48/48**（+6 项重复添加：默认模板/三范围/一键 7 个、一周/一月/一天预览、快捷模板、取消不落库）；`ui-smoke` **62/62**、`ui-mobile-smoke` **76/76**；手工提交实测：演示馆一周 → `已添加 6 个，跳过 1 个（2026-12-31 该场地在该时段已被占用）`、继续添加一周 → 7/0；深色/390/模板记忆/刷新列表通过；ESLint/typecheck/build（3.75 MB）通过。
- **截图 / 说明**：`review/coach-repeat-2026-12-30/`（7 张：弹窗默认、月预览、部分成功 6/1、成功 7/0、深色弹窗、390 弹窗、添加后列表）；`review/coach-repeat-2026-12-30.md`；`API.md` §3.1.1。
- **取舍**：范围是“起始日起连续 N 天”（1/7/30），不做“每周几/仅工作日/自然月”；默认场地为启用列表第一个（当前 Court 1），时间 20:00–22:00 可改并记忆；模板只存 localStorage；无批量撤销/批量删除（创建的是普通排课，可单独启停/删除）。
- **提交**：`develop`（弹窗/接口/样式/文档）与 `master`（接口/服务/DTO/VO/JUnit/冒烟/日期续期/截图/文档）。

### 2026-12-30 登录页 / 工作台宽屏自适应 + 删除登录页“演示账号”栏

- **删除**：登录页不再显示“演示账号：admin / admin123”那一栏（login 模板 + `ai-auth.scss` + 浅色主题 `aitoolbox-light.scss` 的 `.ai-demo-hint` 规则全部移除；账号仍见 README/验收文档）。
- **登录/注册页自适应**（`ai-auth.scss`）：整屏纵向 flex（导航 → `main: flex:1` → 页脚贴底），内容在导航与页脚间**垂直居中**；容器最大宽 1360（≥1700 时 1520），Hero 标题 `clamp(36px, 3.55vw, 68px)`、正文 `clamp(14px, 1.05vw, 17px)`、面板最大 470、输入框 44/按钮 46、内边距流式；≥1001 且高 ≤790 的矮屏自动压缩标题/留白，≤1000 单列（Hero 720 居中 + 面板 480 居中），≤600 保持手机紧凑布局；注册页同壳（面板 500）。
  - 实测：1920×1080 改前内容贴顶、底部空 457px、标题 54/面板 430 → 改后内容垂直居中（面板中心 544≈屏中心 540）、标题 **68px**、面板 **470px**、内容 **1520px**；1440×900 标题 51/内容 1360；1366×768 标题 41 整屏无滚动；1280×720、1024×768、768×1024 均整屏放得下且居中；390×844 无溢出、无纵向滚动；390×667 允许纵向滚动无横向溢出。
- **角色工作台宽屏居中/加宽**（新增 `src/style/adaptive.scss`，`main.ts` 引入）：`coach-schedules / coach-bookings / student-bookings / student-history / student-schedules / slots-page` 加 `margin-left/right:auto`；≥1600 时排课页 1320、其余 1240（1440 仍 1150/1100/1200，仅居中；≤768 页面自身规则不变）。**管理端数据看板等保持全宽**（图表/表格不误收窄）。
  - 实测：教练排课 1920 改前 `x=234, w=1150`、右侧空 536px → 改后 `x=405, w=1320` 居中（左右留白各 195）、卡片 1234；学生我的预约 1920 宽 1240 居中；数据看板 1920 保持全宽 1662、4 图表正常；1600/1440/1366 排课页均居中无溢出。
- **新增验证** `scripts/ui-adaptive-smoke.mjs` **20/20**（8 个登录尺寸、1920/1440/1366/768 关键值、注册 3 尺寸、教练排课/学生预约/管理看板 1920、390 回归、控制台 0 报错）；回归：`role-web-smoke` **48/48**、`ui-smoke` **62/62**、`ui-mobile-smoke` **76/76**；ESLint/typecheck/build（3.75 MB）通过；无后端/数据库改动（JUnit 仍 37，演示数据不变）。
- **截图 / 说明**：`review/ui-adaptive-2026-12-30/`（20 张：登录 9 尺寸、注册 3 尺寸、教练排课 4 宽、学生 3 页、管理看板）；`review/ui-adaptive-2026-12-30.md`。
- **取舍**：登录页走“整屏居中 + 流式放大”，未额外堆营销模块；数据密集的管理端保持全宽；>1920 的登录封顶 1520、角色页封顶 1320/1240 并居中。
- **提交**：`develop`（登录/注册自适应、删除演示账号栏、`adaptive.scss`、README）与 `master`（自适应冒烟、截图、文档、TODO）。

### 2027-01-02 教练课后评语：每节课后给学生写评语（教练撰写 / 学生查看）

- **教练端**：侧边栏新增 **「课堂评语」**（`/coach/comments`）——以“已完成课程 · 每位学生”（`booking.status=completed` 的一条预约）为评语任务；头部统计（已完成课次 / 已写评语 / 待写评语 / 平均评分）、标签页（全部 / 待写评语 / 已写评语，带计数）、按学生昵称/用户名搜索、待写优先排序、分页；卡片展示学生/课程日期·时间·场地、已写评语（星级/标签/正文/最近更新时间）或待写提示，操作 **写评语 / 修改评语 / 撤回**。
- **评语编辑器**（`CommentEditorDialog.vue`，教练端“课堂评语”页与“预约列表”共用）：课堂表现 1~5 星（可“不评分”）、6 个固定标签多选（技术动作/课堂态度/课堂专注/体能耐力/进步明显/需加强，最多 5 个）、评语正文必填 1~500 字（实时字数、空内容行内校验）、3 个快捷句（鼓励进步/技术要点/课后建议，点击追加可编辑）；保存 → 新建/修改（按 bookingId upsert）；撤回带确认框（可“再想想”）。
- **教练端“预约列表”**：已完成卡片内嵌“教练评语”块（星级/标签/正文/评语时间；未写为提示）+ “写评语/修改评语”按钮，复用同一编辑器；保存后刷新列表；待确认/请假等原有操作不变。
- **学生端**：侧边栏新增 **「课堂评语」**（`/student/comments`）——只显示自己的评语；头部统计（收到评语 / 平均评分 / 评语教练 / 最近评语日期）、按教练筛选胶囊、评语卡（教练、日期/时间/场地、星级、标签、引用正文、评语时间）；“上课历史”每条已完成记录内嵌教练评语块 + “查看全部课堂评语”链接（未写显示提示）；“我的预约”已完成且已写评语的卡片增加“查看评语”按钮跳转。
- **规则/接口**：新表 `course_comment`（`booking_id` 唯一；一条已完成预约一位学生一条评语；`rating` 1~5 可空、`content` 1~500、`tags` 逗号分隔；新 `sql/migration_course_comment.sql`，`schema.sql` 同步）；`GET /coach/comments/tasks`（status=all/pending/done、keyword、分页，待写优先）、`GET /coach/comments/summary`、`PUT /coach/comments`（upsert）、`DELETE /coach/comments/{bookingId}`（幂等）、`GET /student/comments`（只读自己）；`BookingVO` 增加只读评语字段（`commentId/commentRating/commentContent/commentTags/commentTime`）供预约/历史列表展示。仅**已完成且本人名下**预约可写（未完成 400、非本人 403、不存在 404、内容/评分/标签校验 400）；学生仅能看到自己的、对应预约仍 completed 的评语；新权限码 `coach:comment:manage` / `student:comment:view`；保存/撤回不改预约/课时/统计、不发通知。`API.md` 新增 §2.9、§3.8、§6 字段。
- **演示日期续期**（`sql/seed-role-web-refresh-2027-01-02.sql`，幂等；备份 `%TEMP%\lwt-booking-before-comment-seed.sql`、`%TEMP%\lwt-booking-before-slot-refresh.sql`）：① student1 已确认预约 booking 81 改期 2026-12-31→**2027-01-07**（保持 confirmed，completed 仍 64、student1 仍 5 条预约）；② 新增 2027-01-07~01-10 09:00–11:00 演示馆·黄教练 4 个启用排课 → 学生可预约 **9 个**（黄教练 **5 个**；16:00 后 8 个仍 ≥8）、`coach_schedule` 132；③ 时段班课 3 个时段在 14:00 后均结算/作废 → 移到未来同星期几（跨年进阶班 01-07、周末进阶班 01-09、周日体验班 01-10）重置 OPEN 并顺延截止，student1 报名恢复 REGISTERED（待结算）。
- **评语演示数据**（`sql/seed-course-comment-demo.sql`，初始 5 条，幂等）：coach1 已完成 5 个课次，已写 3（王小明 5★、刘小芳 4★、孙三宝 4★）、待写 2（郑小天 12-26、10-18）；student1 已写 2（林教练 12-27 5★、测试教练 12-15 4★），黄教练 12-21 初始待写。UI E2E 由 **黄教练（coach4）** 搜索 Student Zhang 后为 booking 75 写评语并保留 → 最终 **student1 3 条评语**（4.7 分/3 教练/最近 12-27）、coach4 28 个已完成/已写 1/待写 27、共 **6 条评语**；coach1 5/3/2；student1 我的预约 5（3 条 completed 均有“查看评语”）；上课历史 3 条全部内嵌评语。
- **验证**：JUnit **51**（+`CourseCommentServiceTest` 14；PermissionCatalog 加评语权限断言）；新增 `scripts/course-comment-smoke.mjs` **46/46**（列表/统计/新建/修改/仅文字清空评分/校验/权限/撤回/预约列表字段/学生隔离/最终数据，测试评语自清理）；新增 `scripts/coach-comment-ui-smoke.mjs` **37/37**（coach1 统计·标签页·搜索·390 页面与弹窗·空校验·快捷句·4★+标签保存·修改回填·撤回确认·预约列表共用编辑器；coach4 搜索 booking 75 写评语；student1 3 条评语/4.7/教练筛选/深色/上课历史内嵌/我的预约查看评语/390；控制台 0 报错；最终 API 核对）；`role-web-smoke` **53/53**（+学生课堂评语 2、教练课堂评语 3；更新已完成预约卡片断言）；`ui-adaptive-smoke` **22/22**（+两页 1920 居中）；`ui-smoke` **62/62**；`ui-mobile-smoke` **82/82**（+两页 390 各 3 项）；ESLint 0 warning、typecheck、build（3.81 MB）通过。
- **截图 / 说明**：`review/coach-comment-2027-01-02/` **15 张**（浅/深、弹窗默认/填写/390、coach4 写入后、学生评语/教练筛选/深色/390、上课历史内嵌、预约列表评语块）；`review/coach-comment-2027-01-02.md`。
- **取舍**：仅 completed 可写、一预约一评语（可改可撤回）；不设草稿/多条回复/学生回复/管理员审核；保存/撤回不发通知、不改课时统计；评分可选；标签前端固定 6 个；任务列表/学生评语为内存筛选分页（当前规模足够）。
- **提交**：`develop`（评语页/编辑器/预约列表/历史/我的预约 + 路由/API/样式/文档）与 `master`（评语表/实体/DTO/VO/Service/Controller/权限/BookingVO 字段/JUnit/冒烟/UI E2E/截图/2027-01-02 续期）。

## 测试 / 验证

仓库提供多种可重复执行的冒烟脚本（需要后端已启动、数据库为干净初始化状态）：

```powershell
# 先重置演示库
mysql -u root -p < sql/schema.sql
powershell -ExecutionPolicy Bypass -File scripts/smoke-test.ps1   # 86 项：鉴权/注册限制/脱敏/排课冲突/N 学生预约/扣课时/请假/通知/统计/分页等
node scripts/ws-smoke.mjs                                       # 15 项：STOMP 连接、管理员/教练/学生推送、越权订阅/伪造 SEND 拒绝
```

Web 端 UI 冒烟（无头 Edge + CDP，验证登录、管理端/学生端各页面、翻页与请求失败）：

```powershell
# 先启动 Web 前端（默认 8848）与一个开启远程调试的 Edge：
#   msedge --headless=new --remote-debugging-port=9231 --remote-allow-origins=* --user-data-dir=<临时目录> about:blank
$env:LWT_UI_URL = 'http://127.0.0.1:8848'
$env:LWT_CDP_URL = 'http://127.0.0.1:9231'
node scripts/ui-smoke.mjs
```

Web 端移动冒烟（390×844，三角色 + 表格横向滚动/对话框/欢迎标签检查）：

```powershell
# 先启动后端与前端（8849 或 8848），并启动带 --remote-debugging-port=9250 的 Edge
$env:LWT_UI_URL = 'http://127.0.0.1:8849'
$env:LWT_CDP_URL = 'http://127.0.0.1:9250'
node scripts/ui-mobile-smoke.mjs
```

上课统计 Excel 导出冒烟（HTTP 级；需后端运行，默认 8080，可用 `LWT_API_URL` 覆盖）：

```powershell
$env:LWT_API_URL = 'http://127.0.0.1:8080'
node scripts/export-smoke.mjs      # 28 项：权限/响应头/xlsx 签名/日期筛选/type=detail|summary|all/错误码/CORS
```

上课趋势汇总接口冒烟（Web 按周/按月/按季 的数据源）：

```powershell
$env:LWT_API_URL = 'http://127.0.0.1:8080'
node scripts/trend-smoke.mjs       # 45 项：week/month/quarter 周期/补0/累计/环比/跨粒度一致/默认与错误权限
```

管理端上课历史接口冒烟（按班课 + 学生/教练搜索）：

```powershell
$env:LWT_API_URL = 'http://127.0.0.1:8080'
node scripts/history-smoke.mjs     # 37 项（数据无关）：班课分组/完整名单/分页/学生与教练搜索/范围/日期/校验/权限
```

教练/学生端 Web 页面冒烟（需演示种子 + 前端 8849/8848 + 开启远程调试的 Edge；脚本内置 `LWT_UI_URL`/`LWT_CDP_URL`）：

```powershell
# msedge --headless=new --remote-debugging-port=9294 --remote-allow-origins=* --user-data-dir=<临时目录> about:blank
$env:LWT_UI_URL = 'http://127.0.0.1:8849'
$env:LWT_CDP_URL = 'http://127.0.0.1:9294'
node scripts/role-web-smoke.mjs    # 53 项：学生 5 页 + 教练 3 页（卡片/弹窗/筛选/新增表单/时段班课/统计 + 报名学生 hover/省略/详情 + 重复添加弹窗 6 项 + 学生课堂评语 2 + 教练课堂评语/弹窗 3）
node scripts/coach-repeat-smoke.mjs # 26 项：重复添加 day/week/month、冲突跳过、参数校验、权限、清理（测试排课自动删除）
node scripts/ui-adaptive-smoke.mjs  # 22 项：登录/注册 8 尺寸自适应、1920 标题/面板/内容宽、角色页/课堂评语页居中、管理看板全宽、390 回归
node scripts/course-comment-smoke.mjs # 46 项：课后评语任务/统计/新建/修改/清空评分/校验/权限/撤回/预约列表评语字段/学生隔离（API）
node scripts/coach-comment-ui-smoke.mjs # 37 项：课堂评语页/编辑器/快捷句/星级标签/修改/撤回/预约列表接入 + 黄教练写评语 + 学生端 3 条/4.7/筛选/深色/历史/我的预约/390
```

最近一次运行结果（2027-01-02，最终演示数据 64 completed / 24 班课 + 角色演示数据 + 2027-01-02 续期 + 6 条课后评语）：API 冒烟 **86/86 通过**，WebSocket 冒烟 **15/15 通过**（2026-12-25，MySQL 8.0.36 / Redis 5.0.14 / RabbitMQ 4.2.5 / Java 22）；Web UI 冒烟 **62/62 通过**（含 24h 令牌、WS、看板四图表、趋势按周/按月/按季切换、两个导出按钮、上课历史 6 项、学生时段班课等、用户管理/充值/通知/权限/头像等）；移动冒烟 **82/82 通过**（390×844，含趋势三选项、导出按钮、上课历史、学生时段班课、教练/学生页面卡片 + coach1/student1 课堂评语页各 3 项）；角色页面冒烟 **53/53 通过**（含报名学生 9 项 + 重复添加 6 项 + 学生课堂评语 2 项 + 教练课堂评语/弹窗/取消 3 项）；**宽屏自适应冒烟 22/22**（登录/注册 8 尺寸、1920 标题 68/面板 470/内容 1520、教练排课 1920 居中 1320、学生预约 1240 居中、管理看板全宽、390 回归 + 课堂评语页 1920 居中 2 项）；课后评语：**API 冒烟 46/46**、**UI 端到端 37/37**（coach1 写/改/撤回、coach4 为 student1 写评语、student1 3 条 4.7、深色、历史内嵌、我的预约查看评语、390）；新接口冒烟：**报名学生 24/24**、**重复添加时段 26/26**；360px 小屏审计：核心页面均 `docW=360`、卡片不溢出。**导出冒烟 28/28**、**趋势接口冒烟 45/45**、**上课历史接口冒烟 37/37**、JUnit **51 项**（ClassReportExcelWriter 9 + ClassHistory 7 + CoachEnrollment 5 + CoachScheduleBatch 8 + CourseComment 14 + OssClientLoad 1 + PermissionCatalog 2 + JwtUtils 4 + PageHelperTest 1）；无头 Edge 实际下载两个导出 + Web 三粒度切换 + 上课历史搜索 + 角色页面交互（报名学生 hover/详情、重复添加弹窗、课堂评语写/改/撤回）+ openpyxl 核对通过；详见 `review/coach-comment-2027-01-02.md`、`review/export-2026-12-29.md`、`review/trend-2026-12-29.md`、`review/class-history-2026-12-29.md`、`review/test-data-2026-12-29.md`、`review/role-web-2026-12-29.md`、`review/coach-enroll-2026-12-29.md`、`review/coach-repeat-2026-12-30.md`、`review/ui-adaptive-2026-12-30.md`、`review/mobile-adaptation-2026-12-28.md`。

> 2026-12-28 补充：课时充值/欢迎页的全量数据改用 `fetchAllPages`（每页 100 循环），修复后端 pageSize 上限 100 后的 `pageSize 不能超过 100`；开发 checker 关闭 `vueTsc`（保留 `typescript`/eslint），避免 vue-tsc 2.0.29 watch 模式的 `[vue-tsc] __VLS_* 冲突` 误报，SFC 类型检查使用 `pnpm typecheck`。详见 `review/fix-vuetsc-pagesize-2026-12-28.md`。

- Web 前端：`pnpm typecheck`（`tsc --noEmit && vue-tsc --noEmit --skipLibCheck`）通过；`pnpm exec vite build` 通过。
- 小程序：全部 JS `node --check` 通过（未在微信开发者工具/真机运行）。
- JUnit 5 单元测试：`lwt-common/src/test`（JwtUtils 4 + PageHelper 1 + PermissionCatalog 2）与 `lwt-server/src/test`（OSS SDK 加载 1 + ClassReportExcelWriter 9 + ClassHistoryService 7）= 24 项；其余为上述脚本级冒烟。

## 时段班课（学员分组）——2026-12-28 移植

- **时段班课**：2026-12-28 从 Downloads 重构版的 M12 移植到老项目，保留用户名/密码登录（个人主体小程序无需手机号授权）。已有库先执行 `sql/migration_slot_class.sql`（可重复执行，不清已有数据），新库直接用 `sql/schema.sql`。新增表：`student_group`、`time_slot_template`、`time_slot_template_day`、`time_slot`、`slot_class`、`slot_signup`；`sys_user` 增加 `group_id`。管理后台新增「学员分组」「时段班课」「成班分配」三个菜单，小程序学生端新增「时段班课」页面（我的预约页入口卡片 + 我的菜单）。业务链路：管理员建组并给学员分组 → 创建每周/单次时段模板（自动生成未来 14 天时段）→ 学员意向报名（不扣课时）→ 报名截止后定时结算按组生成临时班 → 管理员分配教练时写 `coach_schedule`、批量写 `booking(confirmed)` 并扣 1 课时；课时不足或时间冲突的成员进入待处理（`EXCLUDED`，原因在 `excluded_reason`），充值/解除冲突后可补录。老项目没有 PRIVATE/GROUP 课程容量与课程修订，故所有已分配班都可补录。完整接口见 `API.md` 第 13 节；移植说明与默认取舍见该节开头。
## 已知限制 / 后续待办

- 微信订阅消息仍为 Mock：`application.yml` 的 `wechat.app-id/app-secret/template-id` 为空，`touser=OPENID`，未做 `wx.requestSubscribeMessage` / openId 绑定；真实对接与小程序正式 AppID/合法域名待后续处理。MQ 仅覆盖“新预约”，未做 outbox/本地消息表。
- 前端权限为**三角色静态权限**（`PermissionCatalog` 写死映射），尚未做按用户/角色动态配置的 RBAC；`hasPerms` 已按服务端 `permissions` 生效。
- 在线状态标记仍仅作参考（不决定推送）；多标签页已按 WS 会话集合精确计数（Phase A）。
- 头像上 OSS 需要你提供并配置 `OSS_ENDPOINT/OSS_BUCKET/OSS_ACCESS_KEY_ID/OSS_ACCESS_KEY_SECRET`（`AVATAR_STORAGE=oss`）；未配置时自动本地 `uploads/` 兜底（仅本机验证用，生产不持久）。
- Excel 导出与 Web 趋势当前仅覆盖**已上课（completed）明细 + 统计/趋势**（与看板口径一致）；未包含非 completed 预约流水、用户列表、充值记录。趋势按周/月/季/日补 0（周>104/月>120/季>40/日>366 时仅列有记录周期）；Web 选项仅 按周/按月/按季（`day` 接口保留供导出/调试）；Excel 趋势汇总固定包含周/月/季/日四表（不随 Web 选中项变化）；未在 Excel 内嵌原生图表（Web 已有柱线图）；如后续需要“全部预约明细/用户/充值”导出，可按 `ClassReportExcelWriter` 模式扩展；当前未做流式导出。
- 管理端“上课历史”的“班课”是按 `schedule_date + start_time + end_time + venue_id + coach_id` 对 `completed` 预约自然合并的场次，未关联 `slot_class` 的模板/分组名称；搜索命中时展示整班名单（非只列命中学生），不搜索手机号；当前在内存中分组/过滤/分页，数据量大时可改为 SQL 分组与班课分页。仅显示 `completed`，不含其它状态预约流水。
- 教练端/学生端 Web 页面：仿小程序卡片式；未做 Web 注册页（仍统一登录）；通知仍为全局“通知中心”；学生端“可预约时段/我的预约”默认全部日期（小程序默认今天/有全部日期按钮）；`role-web-smoke` 与 `review/role-web-2026-12-29/` 截图依赖 `seed-history-demo.sql` + `seed-role-web-demo.sql`；时段班课演示的报名截止时间为固定日期（2026-12-30 19:00 起逐个过期）；修改昵称/退出登录走既有 `/auth/profile`、`/auth/logout`。
- **重要安全提醒**：git 历史初始提交（`5781da9`）曾误含真实 MySQL 口令（公开仓库可见），请尽快修改本机 MySQL 口令并更新 `application-local.yml`；`JWT_SECRET` 也建议轮换。gitleaks 默认规则未命中该短口令，但人工应处理。
- 默认 `DB_PASSWORD` 已留空（不再内置 `123456`）；首次运行请按上文配置 `application-local.yml` 或 `DB_PASSWORD`。
- 本次修复前的完整审查与逐条证据见 `review/summary.md` 及三份子报告。
