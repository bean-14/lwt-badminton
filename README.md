# LWT 羽毛球课程预约系统 · Web 前端

基于 [pure-admin-thin](https://github.com/pure-admin/pure-admin-thin)（Vue 3 + Vite + TypeScript + Element Plus + Pinia + Vue Router）实现的课程预约 Web 端，包含**学生端、教练端、管理端**与**通知中心**。

> 后端仓库、数据库脚本与完整接口文档见 `C:\Users\Lenovo\Desktop\lwt` 的 `README.md` / `API.md`。本文件只描述 Web 前端。

## 1. 快速开始

环境要求：Node.js ≥ 18.18（推荐 20 LTS，见 `.nvmrc`）、pnpm ≥ 9（推荐 10）。

```bash
pnpm install
pnpm dev          # 开发服务 http://localhost:8848（端口由 VITE_PORT 控制）
```

- 开发环境默认直连本机后端 `http://localhost:8080`（见 `.env.development` 的 `VITE_API_URL`），WebSocket 自动推导为 `ws://localhost:8080/ws-native`。
- 启动前请先启动后端（8080）及 MySQL / Redis / RabbitMQ；后端启动方式见后端 README。
- 演示账号（以数据库当前数据为准）：`admin / admin123`、`coach1 / coach123`、`student1 / student123`。

常用脚本：

| 命令 | 说明 |
|---|---|
| `pnpm dev` | 启动 Vite 开发服务（8848） |
| `pnpm build` | 生产构建（读取 `.env.production`），产物在 `dist/` |
| `pnpm build:staging` | 预发布构建（读取 `.env.staging`），产物在 `dist/` |
| `pnpm typecheck` | `tsc --noEmit` + `vue-tsc --noEmit --skipLibCheck` |
| `pnpm exec eslint --max-warnings 0 "src/**/*.{vue,js,ts,tsx}"` | 代码规范检查（不自动修复；`pnpm lint:eslint` 会 `--fix` 并可写缓存） |
| `pnpm preview` | 预览 `dist/`（注意：`/api` 反代需由真实 Nginx 提供，见第 3 节） |

## 2. 环境变量

Vite 只暴露以 `VITE_` 开头的变量。相关文件：`.env`（公共）、`.env.development`、`.env.production`、`.env.staging`。

| 变量 | 说明 | 默认值 |
|---|---|---|
| `VITE_API_URL` | 后端 API 基地址。可为完整地址（`http://localhost:8080`、`https://api.example.com`）或同源路径前缀（`/api`）。**WebSocket 端点由它自动推导**（http→ws、https→wss，保留路径前缀后追加 `/ws-native`）。 | 开发：`http://localhost:8080`；生产/预发布：`/api` |
| `VITE_PORT` | 开发服务端口 | `8848` |
| `VITE_PUBLIC_PATH` | 静态资源部署路径 | `/` |
| `VITE_ROUTER_HISTORY` | 路由模式，当前使用 `hash`（`#/xxx`）；如需 `h5` 需由服务器配置 history fallback | `hash` |
| `VITE_HIDE_HOME` | 是否隐藏 `/welcome` 首页菜单（`true` 时直接访问 `/welcome` 会跳 404） | `false` |
| `VITE_CDN` | 构建时是否用 CDN 替换本地库（staging 默认 `true`；内网/离线环境请设为 `false`） | `false` |
| `VITE_COMPRESSION` | gzip/brotli 压缩策略 | `none` |

`VITE_API_URL` 的解析逻辑统一在 `src/utils/apiBase.ts`：

- 已配置且非空 → 直接使用；
- 未配置/为空 → 开发环境回退 `http://localhost:8080`，生产构建回退空字符串（即同源相对路径，直接请求当前域名下的 `/auth/login` 等）。

> 不要再把生产/预发布配成 `http://localhost:8080`：用户浏览器会去请求用户自己的电脑。生产/预发布请使用同源 `/api`（见下节）或真实后端域名。

## 3. 部署 / 反向代理

推荐部署方式：**静态文件由 Nginx 托管，`/api/` 同源反代到后端**。生产/预发布默认 `VITE_API_URL = "/api"`，构建后：

- HTTP：`/api/auth/login` → 后端 `/auth/login`（Nginx 去掉 `/api` 前缀）；
- WebSocket：`wss://<域名>/api/ws-native` → 后端 `/ws-native`（需 `Upgrade`/`Connection` 头）。

示例 Nginx 配置（按实际路径/域名调整）：

```nginx
server {
    listen 80;
    server_name your-domain.example;
    root /usr/share/nginx/html;          # 拷贝 dist/ 下的内容
    index index.html;

    # 前端为 hash 路由，一般无需 history fallback；保留也无妨
    location / {
        try_files $uri $uri/ /index.html;
    }

    # HTTP API + WebSocket 同源反代（注意 proxy_pass 末尾的 / 会去掉 /api 前缀）
    location /api/ {
        proxy_pass http://127.0.0.1:8080/;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
        proxy_read_timeout 3600s;
    }

    # 本地上传文件（头像）：后端未配置 OSS 时 avatarUrl 为 /uploads/...，需同源反代到后端；
    # 若后端已配置 OSS（返回绝对 URL），可省略此段。
    location /uploads/ {
        proxy_pass http://127.0.0.1:8080/uploads/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }
}
```

- 若前后端不同源：构建时把 `VITE_API_URL` 设为完整地址（如 `https://api.example.com`）。此时 WS 为 `wss://api.example.com/ws-native`，需要后端 CORS 允许前端源（后端已配置允许来源，以实际部署为准）。
- 头像：后端未配置 OSS 时落本地 `uploads/` 并返回 `/uploads/avatars/...`，前端会按 API 基地址的 origin 解析该相对地址（开发环境即 `http://localhost:8080/uploads/...`）；同源 `/api` 部署时需像上面一样反代 `/uploads/`，否则头像 404。配置 OSS（或后端 `AVATAR_PUBLIC_BASE_URL` 绝对地址）后为绝对 URL，不需要 `/uploads/` 反代。
- 若同源但不想加 `/api` 前缀：把 `VITE_API_URL` 设为 `""` 或直接不配置（生产回退同源），并让 Nginx 直接把 `/auth/`、`/student/`、`/coach/`、`/admin/`、`/notifications`、`/user/`、`/ws-native` 等反代到后端。
- 仓库自带 `Dockerfile` 只负责构建并把 `dist/` 放进 nginx 镜像；其内置 nginx 未配置 `/api` 反代，正式部署请按上面的配置补充（或把上述配置挂载进容器）。
- 构建/部署后可用 `pnpm preview` 做静态资源自检，但 `/api` 仍需真实反代；**不要**用 `pnpm preview` 验证登录/WebSocket。

构建：

```bash
pnpm build            # 生产（.env.production → VITE_API_URL=/api）
pnpm build:staging    # 预发布（.env.staging → VITE_API_URL=/api；VITE_CDN=true 建议按内网情况改为 false）
# 也可在 CI 中覆盖变量，例如：VITE_API_URL=https://api.example.com pnpm build
```

## 4. 功能与页面

| 角色 | 路由 | 说明 |
|---|---|---|
| 学生 | `/student/schedules` | 可预约时段（分页、日期/教练筛选；显示 `已约 N 人`，`status` 仅表示排课启停，**不再有“已满”语义**） |
| 学生 | `/student/bookings` | 我的预约（全部分页、日期筛选；展示时间段、`leaveReason/leaveTime`；待确认可取消、已确认可请假） |
| 学生 | `/student/history` | 上课历史（`completed`，分页） |
| 学生 | `/student/info` | 个人信息、剩余课时、**服务器头像**（JPG/PNG/WebP ≤2MB，上传到 OSS/服务端，跨设备同步；可恢复默认头像） |
| 教练 | `/coach/schedules` | 排课管理（分页、新增/删除/启停；场地下拉调用 `/coach/venues`，仅启用场地） |
| 教练 | `/coach/bookings` | 学生预约（分页；待确认可确认/拒绝，`leave_pending` 可同意/拒绝请假） |
| 教练 | `/coach/info` | 个人信息、**服务器头像**（上传/恢复默认，跨设备同步） |
| 管理员 | `/admin/dashboard` | 数据看板（ECharts + 明细；**已上课仅统计 `completed`**，占比分母为已上课总量；场地/教练/学生为原始总数；筛选栏提供“导出 Excel 报表”） |
| 管理员 | `/admin/venues` | 场地管理（分页；新增/编辑/启停/删除；后端起止校验） |
| 管理员 | `/admin/users` | 用户管理（教练/学生两个 Tab，分页；新增用户默认角色跟随当前 Tab；禁用/启用、重置密码、转为学生/教练） |
| 管理员 | `/admin/recharge` | 课时充值（全量学生列表由 `fetchAllPages` 按 `pageSize=100` 翻页拉取；确认充值需 `admin:recharge`） |
| 管理员 | `/admin/student-groups` | 学员分组与分组分配（时段班课的成班依据） |
| 管理员 | `/admin/time-slots` | 时段班课模板与时段实例（可报名档期）管理 |
| 管理员 | `/admin/slot-classes` | 成班分配、教练分配、报名管理 |
| 所有角色 | `/notifications` | 通知中心（分页列表、未读数、单条已读、全部已读、清空、实时状态）；顶部铃铛显示未读角标并展示最近通知 |
| 所有角色 | `/welcome` | 首页概览（学生待确认预约数由分页列表计算；教练“待处理”含待确认与请假待审批；管理员总数取看板接口） |

分页：8 个列表接口（`/student/schedules|bookings|history`、`/coach/schedules|bookings`、`/admin/venues|coaches|students`）均按后端 `PageHelper<T>` 消费（`data = { pageNum, pageSize, total, pages, list }`）；筛选变化重置 `pageNum=1`，删除/状态变化导致当前页为空时自动回退上一页（`src/utils/pagination.ts`）。`/student/coaches`、`/coach/venues` 不分页。通知中心使用 `GET /notifications/page`（`pageNum`/`pageSize`，`pageSize` 1..100，UI 可选 10/20/50）同样按 `PageHelper` 分页，未读数来自 `GET /notifications/unread-count`。

### 4.1 移动端适配（≤ 768px，2026-12-28）

- 入口：`src/style/mobile.scss` 在 `src/main.ts` 中于 Tailwind / Element Plus 样式**之后**导入（保证覆盖组件库默认样式生效），仅 `@media (max-width: 768px)` 生效，不影响桌面端。
- 适配内容：
  - 页面/卡片留白收窄；`el-card` 头部在窄屏允许换行，标题 + 操作按钮不再被裁切。
  - 欢迎页统计卡/快捷操作 2 列排布；统计标签不折行（≥ 360px 小屏也放得下）；看板统计卡 2×2。
  - 课时充值：学生列表与“充值操作”由左右 16/8 改为上下堆叠（`:xs="24" :lg="16"` / `:lg="8"`）。
  - 筛选表单（`el-form--inline`）纵向铺满；日期范围控件占满一行；M12 分组/时段/成班页的头部筛选与按钮换行。
  - 表格保留完整列；10 个页面移除了 `fixed="right"` 固定操作列，窄屏下**横向滑动**查看全部列（列宽超出时，卡片内自动出现“左右滑动表格查看完整内容 →”提示；`el-table` 内部滚动容器可滑动，脚本已校验可滚到最后一列）。
  - 分页：窄屏隐藏“每页条数/跳转”，保留总数、页码、上下页并居中换行，不再被卡片裁切。
  - 对话框/确认框宽度 `calc(100vw - 20px)` 自适应；对话框内表单项改为纵向堆叠（label 在上、控件在下）；通知铃铛下拉面板不超出屏幕。
- 已知取舍：**桌面端也取消了固定操作列**（宽表在窄桌面会横向滚动）；移动端表格采用横向滚动而非卡片式重排，以保留全部字段；顶部标签栏本身可横向滚动。真机仅按 390 / 360 CSS 像素在无头 Edge 中验证，未在实体手机浏览器逐一验证。
- 自动验证：`scripts/ui-mobile-smoke.mjs`（390×844，三角色 20 个路由 + 对话框 + 登录页，共 67 项）；另做 360 px 小屏无整页横向溢出检查。截图对比见仓库根 `review/mobile-2026-12-28/`，说明见 `review/mobile-adaptation-2026-12-28.md`。

```powershell
# 需先启动后端与前端（8849 或 8848），并启动带 --remote-debugging-port=9250 的 Edge（参考 ui-smoke）
$env:LWT_UI_URL='http://127.0.0.1:8849'; $env:LWT_CDP_URL='http://127.0.0.1:9250'
node scripts/ui-mobile-smoke.mjs
```

### 4.2 上课统计导出：两个 Excel 表（上课明细 + 趋势汇总，2026-12-29）

- 入口：管理员数据看板筛选栏两个按钮（均受 `hasPerms('admin:report:export')` 控制显示，仅管理员角色拥有该权限；旧版单个“导出 Excel 报表”按钮已替换）：
  - **导出上课明细**：`exportClassReportApi(getParams(), 'detail')` → `GET /admin/report/export?type=detail&...`；单表 `上课明细`：**序号、上课日期、场地、上课时间（`HH:mm-HH:mm`）、学生、教练**；每节课每名学生一行，仅 completed，按日期/开始时间/预约ID 升序；下载名 `LWT-上课明细-{区间}-{时间}.xlsx`。
  - **导出趋势汇总**：`exportClassReportApi(getParams(), 'summary')` → `type=summary`；**8 个 sheet**：`趋势总览`、`按周汇总`（周次/起止日期/次数/学生/教练/场地/时长/累计/环比/备注）、`按月汇总`、`按季汇总`、`按日汇总`、`场地使用统计`、`教练上课统计`、`学生上课统计`；按周/月/季/日补 0（周>104/月>120/季>40/日>366 仅列有记录周期）、累计、环比（首期 `—`、上期 0→`新增`、由有到无 `-100.0%`）；下载名 `LWT-上课趋势汇总-{区间}-{时间}.xlsx`。导出始终含周/月/季/日四张趋势表，不随 Web 选项变化。
- `exportClassReportApi(params, type='all')` 仍支持 `type='all'`（12-28 的完整 5-sheet 报表，页面不再显示旧按钮，API 兼容）；`responseType: 'blob'`，超时 60s。
- 导出范围跟随看板当前日期筛选（当日/本周/本月/本季/全部/自定义日期范围），与图表/明细的 `completed` 口径一致；明细“上课时间”= 开始-结束；趋势总时长按 `start_time~end_time` 分钟求和；学生/教练/场地数为去重。
- 错误处理：后端业务错误为 `HTTP 200 + {code,msg}`（开始日期晚于结束日期/非法 type `code=400`、无权限 `403/1006`、未登录 `401`）；`exportClassReportApi` 检测到返回 Blob 类型为 JSON/text 时解析 `code/msg` 抛中文错误（`ElMessage.error`），**不会把 JSON 错误体当 xlsx 下载**。
- 服务端：`AdminReportController`（type 分发）+ `ClassReportService` + `ClassTrendCalculator`（周/月/季/日共用聚合）+ `ClassReportExcelWriter`（`write` 完整报表 / `writeDetail` 单表 / `writeSummary` 趋势；Apache POI 5.2.5）；权限 `admin:report:export`。
- 验证：`scripts/export-smoke.mjs`（28 项）、`scripts/trend-smoke.mjs`（45 项）；JUnit `ClassReportExcelWriterTest` 9 项（含明细列/空明细/趋势周月季日/缺月补零/ISO 跨年周与自然季度）；无头 Edge 实际点击两个按钮下载并用 openpyxl 核对（最初 7 条 completed 时：明细 7 行、趋势 8 sheets——按月 4 个月补 0 合计 7 次/2159 分钟、按周 18 周有课 3、按季 2 季 Q3=6/Q4=1；**随后追加演示数据，最终 64 条/24 班课**，样例会随当前库变化）；桌面 UI 冒烟 62 项、移动冒烟 76 项、角色页面 33 项；390/360 两个按钮与趋势三选项均不超屏。样例见仓库根 `review/export-2026-12-29/`。

### 4.3 上课趋势汇总：Web 按周 / 按月 / 按季 选项（2026-12-29）

- 位置：管理员 `/admin/dashboard` 筛选栏正下方新增 **“上课趋势汇总”** 卡片（位于原有场地/教练/学生 3 个图表之前）；卡片右上 `el-radio-group` 三个选项按钮 **按周 / 按月 / 按季**（默认按月）。
- 切换选项只重取 `getTrendSummaryApi({ ...getParams(), granularity })` → `GET /admin/stats/trend?granularity=week|month|quarter&startDate=&endDate=`（`admin:dashboard:view`，无需新权限）；不影响看板其它数据；刷新/日期筛选变化时按当前粒度同步刷新。
- 卡片内容：
  - 合计摘要：已上课次数、学生/教练/场地（去重）、总时长（分钟）、有课周期 / 输出周期数、峰值周期（period + 次数）、`note`（补 0 超限/暂无数据提示）；
  - ECharts 柱线图：柱=已上课次数、线=上课学生数；tooltip 含周期起止、次数、学生/教练/场地、总时长、累计、环比；无数据时显示“暂无已上课数据”；
  - 明细表：`周期`（按周显示“周次”、按月“月份”、按季“季度”）、起止日期、已上课次数、上课学生数、上课教练数、使用场地数、总上课时长（分钟）、累计已上课次数、环比变化（负红/新增橙/正绿/—灰）；`max-height=420`；手机端表格横向滑动；
  - 页脚说明：自然周（周一~周日）/自然月/自然季、首尾周期可超出筛选范围、环比规则、导出趋势汇总含周/月/季/日。
- 后端：`AdminTrendController`（`/admin/stats/trend`）+ `ClassReportService.buildTrend` + `ClassTrendCalculator`；与导出 `type=summary` 共用同一计算（Web 与 Excel 数字一致）。
- 验证：`scripts/trend-smoke.mjs` 45/45；桌面 UI 冒烟 54/54（含四图表、默认按月、切按季/按周/切回按月、周期格式与数据）；移动冒烟 69/69（三选项不超屏、表格有数据）；无头 Edge 截图 `review/trend-2026-12-29/`（月/周/季桌面 + 390/360 手机；最终数据已重拍）。（加入上课历史与角色页面后当前总计为 UI **62/62**、移动 **76/76**、角色 **33/33**。）
- 取舍：Web 选项仅 周/月/季（`day` 接口保留供导出/调试）；Excel 趋势汇总固定含周/月/季/日四表；未在 Excel 内嵌原生图表（Web 已有柱线图）；按周/月/季补 0 上限 104 周/120 月/40 季；首尾周期可能超出日期筛选范围（只统计范围内已上课记录）。

### 4.4 管理端“上课历史”：按班课排列 + 按学生/教练搜索（2026-12-29）

- 菜单/路由：管理端 → **上课历史**（`/admin/class-history`，`AdminClassHistory`；位于数据看板之后）；`src/views/admin/class-history/index.vue`。
- 列表：把同一日期/起止时间/场地/教练的 `completed` 预约合并成 **班课卡片**（最新在前）；卡片显示日期 + 星期、`HH:mm-HH:mm` + 时长（分钟）、场地 + 位置、`N 人班`、教练行（名字/@用户名）、完整学生名单胶囊（名字/@用户名）；分页以班课为单位（默认 10，10/20/50）。
- 搜索：`getClassHistoryApi` → `GET /admin/class-history?keyword=&searchType=all|student|coach&startDate=&endDate=&pageNum=&pageSize=`（`admin:dashboard:view`）：
  - 关键词匹配学生/教练昵称或用户名（包含、忽略大小写、trim、≤50 字）；范围 全部（学生或教练）/ 仅学生 / 仅教练；可选日期范围；
  - 查询/重置/回车/清空输入自动查询；点击学生/教练名字直接按该人搜索；
  - **保留整班名单**：命中时仅高亮命中的学生/教练（绿色、`is-matched`、`匹配教练` 标签），不把同班其他学生过滤掉；顶部显示当前搜索摘要（按学生/教练 · “关键词”、命中 N 个班课、清除筛选）。
- 空状态/防呆：无关键词/日期 → “暂无已上课记录”；有关键词 → “没有找到与“xxx”匹配的上课记录”；当前页变空自动回到最后一页；请求失败 `ElMessage.error`。
- 响应类型：`ClassHistorySearchType`、`ClassHistoryStudent`、`ClassHistoryItem`（`src/api/admin.ts`）；`PageHelper` 用 `normalizePageResult` 规整。
- 验证：UI 冒烟 **62/62**（当前；含上课历史 6 项 + 学生时段班课 2 项）；移动冒烟 **76/76**；角色页面冒烟 **33/33**；360 审计通过；截图 `review/class-history-2026-12-29/`（最终数据重拍：24 个班课/搜索王小明 9 个/黄教练 8 个 + 手机 390/360）。演示数据 `sql/seed-history-demo.sql` + `sql/seed-role-web-demo.sql` 已应用（最终 64 条 completed / 24 个班课），详见仓库根 `review/test-data-2026-12-29.md`、`review/role-web-2026-12-29.md`。
- 说明：页面为卡片式列表（非表格），移动端无横向滚动需求；详情与取舍见仓库根 `review/class-history-2026-12-29.md`、`API.md` §4.10。

### 4.5 教练端 / 学生端 Web 页面（仿小程序内容，2026-12-29）

按小程序同款内容把两端从基础表格升级为卡片式工作台（路由/权限/接口不变；无后端 Java 变更）：

- **学生端**：
  - `可预约时段`（`/student/schedules`）：日期筛选（可清空=全部日期，默认全部）+ 刷新 + **全部教练/教练头像胶囊**（点击筛选/取消）+ 时段卡片（开始—结束、教练、场地、日期/星期、已约人数、`预约/待教练确认/已确认/请假待审批/时段冲突/不可预约` 按钮；按全部有效预约与时间重叠计算）+ 预约确认弹窗 + 分页；
  - `我的预约`（`/student/bookings`）：日期 + `全部日期` 按钮（默认全部）+ **“时段班课报名”入口卡**（→ `/student/slots`）+ 预约卡片（头像首字、教练/场地/日期/星期、状态、开始/结束时间块、请假原因/时间、预约时间）+ `取消预约`（pending，确认弹窗）/`申请请假`（confirmed，原因必填）+ 分页；
  - **`时段班课`**（`/student/slots`，新增路由/菜单，`StudentSlots`；`src/api/studentSlot.ts`）：Hero 分组提示（初级组/未分组警告）+ `可报名时段 / 我的报名` 页签 + 时段卡片（报名截止/倒计时/已报名/本组/最低开班/报名）+ 我的报名（REGISTERED/CONVERTED/EXCLUDED/VOIDED/CANCELLED 标签与提示、未入班原因、取消报名带 version、查看我的预约）+ 报名说明；**复用** `/student/slotclass/profile`、`/student/time-slots`、`/student/signups`、`/student/time-slots/{id}/signup`、`/student/signups/{id}/cancel`；
  - `上课历史`（`/student/history`）：`fetchAllPages` 拉全部已完成记录 → 顶部 `已上课时 / 教练数 / 总时长(时)` 统计 + 日期徽标记录卡片（教练/场地/日期/星期/时间/已完成）+ 前端分页；
  - `个人信息`（`/student/info`，“我的”）：保留头像上传/剩余课时/资料；新增 5 个快捷入口（通知中心/我的预约/时段班课/上课历史/修改昵称）、修改昵称（`/auth/profile`）、退出登录（`userStore.logOut()`）。
- **教练端**：
  - `排课管理`（`/coach/schedules`）：排课卡片（日期徽标/时间/场地/已约人数/启用状态/开关/删除）+ 卡片内联 **新增排课** 折叠表单（日期、场地、开始、结束；结束>开始校验；提交后切到新日期）+ 日期筛选/分页；
  - `预约列表`（`/coach/bookings`）：学生预约卡片（头像首字/学生/场地/日期/星期/时间/状态/请假原因/预约时间）+ 待确认 `拒绝/接收预约`、请假待审批 `拒绝请假/同意请假`（权限码不变）+ 日期筛选/分页；
  - `个人信息`（`/coach/info`，“我的”）：头像/资料 + 通知中心/修改昵称快捷入口 + 退出登录。
- 通知：仍用全局“通知中心”；页面通过 `emitter` 收到通知自动刷新；移动端 390/360 无横向溢出、卡片/表单不超屏（含教练胶囊横向滚动）。
- 验证：`scripts/role-web-smoke.mjs` **33/33**（独立冒烟，需先应用演示种子；覆盖学生 5 页 + 教练 3 页的卡片/弹窗/筛选/新增表单/时段班课/历史统计）；`ui-smoke` **62/62**；`ui-mobile-smoke` **76/76**；360 审计学生 5 页 + 教练 3 页均 `docW=360`、卡片不溢出；ESLint/typecheck/build 通过。截图 `review/role-web-2026-12-29/`（桌面 + 390 手机）；说明 `review/role-web-2026-12-29.md`。
- 演示数据：`sql/seed-role-web-demo.sql`（student1 历史 3 条 / 我的预约 pending+confirmed / 时段班课 1 条已报名；coach1 待确认 1 条；3 个开放时段）；当前库 64 completed / 24 班课 / 7889 分钟；详见 `review/role-web-2026-12-29.md`。
- 取舍：Web 学生可预约/我的预约默认全部日期（小程序默认今天/全部日期按钮）；未做 Web 注册页；通知仍为独立菜单而非底部 tab；`role-web-smoke` 依赖演示种子；时段班课截止时间为固定日期（过期后开放列表为空）。

### 4.6 全站 AI 平台深色主题（参考 `token.aitoolbox.xin`，2026-12-29 晚）

> 后续（21:15）：已实现**浅色主题并设为默认**，深色保留为可切换主题；见 §4.7。本节记录首次深色改版，其中“默认深色 / 强制暗色 / 登录页移除主题开关”已被取代。

按用户提供的 AI 网关落地页视觉语言做**主题级改版**（只借鉴风格，不复制品牌/文案/图片/代码）：

- **全局主题** `src/style/aitoolbox.scss`：深墨底 `#070b10` + 青绿/蓝/紫 radial 光晕 + 46px 细网格；玻璃卡片（细边框、16px 圆角、内高光、backdrop blur）；蓝渐变主按钮 + 半透明 plain 按钮 + 暗玻璃默认按钮；高优先级覆盖 Element Plus 暗色变量与卡片/输入/下拉/日期/表格/分页/弹窗/消息框/标签/描述列表/开关/loading；侧边栏渐变 + 胶囊菜单 + 蓝紫 active + 青色指示条；navbar/tags-view 毛玻璃；修复 pure-admin `layout-theme-default.css` 子菜单 `#0f0303` 高优先级深红背景；Tailwind `text-gray-*`/`bg-white`/`bg-gray-50` 暗色适配；学生/教练/管理端上课历史卡片、时段班课/上课历史 Hero（深玻璃 + 光晕 + 网格）、Coach 胶囊、时间块、我的菜单、表单 label 等逐项重绘（截图复查后修正了胶囊 active、slot 人数 chip、`.cb-time` 对比度、label 颜色）。
- **登录 / 注册页** `src/views/login/index.vue`、`src/views/register/index.vue` + `src/style/ai-auth.scss`（新增）：Hero 落地页 + 玻璃面板——`羽` 渐变 logo + `SMART COURT`，徽章，超大标题（白→青蓝→紫渐变），功能 chips，3 项统计条；登录面板含 `— 账号登录 / ● 服务在线`、账号/密码（placeholder 仍为 **账号/密码**）、蓝渐变登录按钮、演示账号 `admin / admin123`、去注册、`POST /auth/login` / `● 200 READY` 状态脚；注册页同款 Hero + 双列表单 + 学生/教练单选。**所有原登录/注册逻辑（角色跳转、WS 连接、initRouter、校验、注册 API）保持不变**；登录页原有主题切换开关移除（默认深色）；移动端 390 `docW=390`、无溢出。
- **数据看板 ECharts** `src/views/admin/dashboard/index.vue`：暗色坐标轴/分割线/图例/tooltip；场地蓝、教练青绿、学生紫渐变柱；趋势蓝柱 + 青色折线（渐变面积）；空状态浅色字。
- **配置**：`public/platform-config.json` → `Theme: default`、`DarkMode: true`、`OverallStyle: dark`、`EpThemeColor: #3B9EFF`、`TooltipEffect: dark`、`HideFooter: true`、`ResponsiveStorageNameSpace: responsive-v2-`（旧浅色偏好重置）；`src/main.ts` 末尾导入 `aitoolbox.scss` / `ai-auth.scss`，启动即给 `html` 加 `dark` 类。
- **不改**：路由、权限、API、store、业务逻辑、后端/数据库/演示数据。
- **验证**：`role-web-smoke` 33/33、`ui-smoke` 62/62、`ui-mobile-smoke` 76/76；登录/注册/看板/上课历史/用户/学生 5 页/教练 3 页截图流程无控制台异常；ESLint 0 warning、`pnpm typecheck`、`pnpm run build`（3.66 MB）通过。截图：`review/ui-ai-2026-12-29/`；说明：`review/ui-ai-dark-2026-12-29.md`。
- **已知取舍**：全站为深色主题；设置面板的“浅色”未移除但主题规则以深色为主，完整浅色主题待后续适配；welcome 图标浅色底、看板趋势表“起止日期”列在 1440 换行属小瑕疵；旧 `review/role-web-2026-12-29/`、`review/class-history-2026-12-29/`、`review/trend-2026-12-29/`、`review/export-2026-12-29/` 截图为改版前浅色版。

### 4.7 浅色主题（默认，参考 `token.aitoolbox.xin` 浅色）+ 深浅双主题切换（2026-12-29 晚续）

按用户“浅色的也按照参考站来，然后默认为浅色”的二次改版：

- **默认浅色**：`public/platform-config.json` → `DarkMode=false`、`OverallStyle=light`、`Theme=default`、`EpThemeColor=#3B9EFF`、`HideFooter=true`、`ResponsiveStorageNameSpace=responsive-v3-`（旧 `responsive-v2-` 的深色偏好失效）；`src/main.ts` 移除强制 `dark`，导入顺序 `aitoolbox-dark.scss` → `ai-auth.scss` → `aitoolbox-light.scss`（最后）。
- **深色隔离**：`src/style/aitoolbox.scss` 改名 **`aitoolbox-dark.source.scss`**（源），新增 **`scripts/build-aitoolbox-dark.cjs`** 生成 **`aitoolbox-dark.scss`**（sass 编译 + PostCSS 给每条规则加 `html.dark` 前缀；`:root,html.dark` 变量收敛为 `html.dark`；深色 245 条规则全部只在 `html.dark` 下生效；深色视觉与上一版一致）。修改深色请改源文件并运行 `node scripts/build-aitoolbox-dark.cjs`。
- **浅色主题** `src/style/aitoolbox-light.scss`（`html:not(.dark)`）：
  - 变量：AI + Element Plus 浅色（白底、`#dfe6ef` 边框、`#0f172a` 主文字、`#3B9EFF` 主色等）；
  - 页面底：白 + 天蓝/薄荷/淡紫柔光 + 46px 浅网格；侧边栏白玻璃 + 蓝→紫渐变 active 胶囊（白字）+ 父级淡蓝、深色字（覆盖 `layout-theme-default` 的深色侧栏/深红子菜单）；navbar/tags 白玻璃；
  - Element：白玻璃卡片、蓝渐变主按钮 + 白底描边次按钮 + 浅色 plain、白底输入/选择器/popper/日期面板、浅色表格（`#f8fafc` 表头、`#f3f9ff` hover）、分页 active 蓝渐变、浅色单选/标签/弹窗/消息框/描述列表/表单标签；
  - 角色页：复用原有浅色 scoped 样式并补充白玻璃卡片/hover 淡蓝/已报名淡绿/入口卡等；`上课历史`、`时段班课` Hero 改为白 + 蓝/薄荷柔光玻璃、深色标题、蓝紫渐变统计、白玻璃 tabs/脚注；
  - 登录/注册：Hero 深色标题 + 蓝紫渐变高亮、浅蓝徽章、白玻璃 chips、白玻璃面板（顶部渐变细线）、白底输入、蓝渐变按钮、mono 状态脚；`ai-auth.scss` 共用布局，浅色覆盖在 `aitoolbox-light.scss`。
- **主题切换**：新增 `src/components/ThemeToggle/index.vue`（`useDataThemeChange` + `useDark`）；放在登录页顶部、注册页顶部、应用顶栏（通知铃铛与头像之间）。点击切换 `html.dark`、太阳/月亮图标与 title/aria-label；写入 `responsive-v3-layout`（`darkMode/overallStyle`），**刷新保持**；设置面板浅色/深色/系统仍可用。
- **看板 ECharts 随主题**：`src/views/admin/dashboard/index.vue` 使用 `useDark()` + `computed chartTheme`：浅色=浅色坐标/分割线、白底 tooltip、蓝/青/紫渐变柱、深青折线（淡面积）；深色=上一版暗色画板；`watch(isDark)` 重绘四图并 resize。
- **验证**：全新 profile 首屏 `layout-theme-light` + 白底；登录/注册/顶栏切换、深色刷新持久化、侧栏 active 渐变、浅/深看板、学生端深色回归、390 登录与角色页；`role-web-smoke` 33/33、`ui-smoke` 62/62、`ui-mobile-smoke` 76/76（默认浅色）；ESLint/typecheck/build（3.69 MB）通过；截图 `review/ui-ai-light-2026-12-29/`（24 张）；说明 `review/ui-ai-light-2026-12-29.md`。
- **不改**：路由/权限/API/store/业务/后端/数据。旧浅色截图目录与上一版全深色截图（`review/ui-ai-2026-12-29/`）保留对照；最新浅色/深色回归截图在 `review/ui-ai-light-2026-12-29/`。

### 4.8 教练端“查看课程报名学生”（hover 前五 + 省略号 + 详情页，2026-12-29 晚续）

- **组件** `src/components/ScheduleEnrollPreview/index.vue`（排课管理卡片 `.sched-enroll` 内）：
  - 触发按钮：`报名学生` + 前 5 位报名学生头像（按报名先后、6 套渐变首字头像）+ 超过 5 位时末尾 `…` 头像 + 人数；≤768px 隐藏文字/箭头、头像 19px，单行 29px 不换行；
  - `el-popover` hover 浮层（`popper-class="enroll-popover"`，`show-after=120`，teleported）：前 5 位（报名序号、姓名+`@账号`、手机号/分组/剩余课时、状态标签、报名时间）；`total > 5` 显示 `… 还有 N 位学生，点击查看全部`，≤5 显示“已展示全部报名学生”；脚注“按报名先后排序 · 仅展示前 5 位” + “查看全部 N 位学生”；
  - 点击组件或浮层 → `router.push({ name: "CoachScheduleStudents", params: { id } })`；0 人/加载/错误状态；挂载/激活/`bookedCount` 变化时请求并 500ms 去抖；`aria-label`/`title`/按钮可键盘聚焦；
  - 样式集中在 `src/style/coach-enroll.scss`（全局，teleported 浮层需要；浅/深主题全部使用 `--ai-*` 变量与半透明蓝，`main.ts` 引入）。
- **详情页** `src/views/coach/schedule-students/index.vue`（`/coach/schedules/:id/students`，`CoachScheduleStudents`，`roles:["coach"]`，`showLink:false`）：Hero 课程摘要 + 报名学生/当前有效/待确认/已完成统计；全部学生卡片（#1~#N 报名序号、头像、姓名+状态、账号、预约单号、学生 ID、报名时间、手机号、学员分组、剩余课时、确认时间、请假原因/时间）；状态筛选（带人数）、姓名/账号/手机号搜索、清空筛选、刷新、返回排课管理；404/403 错误态与重试；`route.params.id` 变化重载；`--ai-*` 变量样式，浅/深色、1440/390 适配。
- **API**：`src/api/coach.ts` 新增 `getScheduleStudentsApi(scheduleId)`；`src/api/types.ts` 新增 `CoachEnrollmentStudent`、`CoachScheduleStudents` 类型；后端 `GET /coach/schedules/{scheduleId}/students`（`coach:schedule:view`，仅本人；见仓库根 `API.md` §3.2.1）。
- **路由**：`src/router/modules/coach.ts` 增加隐藏详情路由（不占侧边栏菜单；详情页内“返回排课管理”可用）。
- **数据口径**：名单含 `pending/confirmed/leave_pending/completed`（含已完成；不含 `cancelled/rejected/no_confirm`），按 `createTime` 升序（同时间按 ID）；同一学生去重保留最早；`total` 为报名学生总数，`activeCount = pending + confirmed + leave_pending`（= 排课卡片“已约 N 人”）；历史课程会显示“已约 0 人 / 报名学生 3 人（已完成）”，浮层与详情页标注“含已完成”。
- **验证**：`role-web-smoke` **42/42**（+9 项报名学生：真实鼠标 hover 前五、省略行、点击详情、6 位完整名单、字段、筛选、搜索；预约列表 10 张/共 11 条/待确认 6）；新增 `scripts/coach-enroll-smoke.mjs` **24/24**（接口/排序/字段/去重/历史/403/404/401）；`ui-smoke` 62/62、`ui-mobile-smoke` 76/76；JUnit 29；390 排课/详情 `docW=390`；浅/深色与错误态实测。截图 `review/coach-enroll-2026-12-29/`；说明 `review/coach-enroll-2026-12-29.md`。
- **已知小项**：隐藏详情路由下侧边栏“排课管理”/面包屑不高亮（页内返回按钮可用）；详情页只读，无导出/联系学生；仅教练本人可看。

### 4.9 教练端“重复添加时段”（模板 + 一键一天 / 一周 / 一个月，2026-12-30）

- **入口**：排课管理工具栏“重复添加”（`Calendar` 图标，位于“新增排课”左侧）；打开时收起内联新增表单。
- **组件** `src/views/coach/schedules/components/BatchAddDialog.vue`：
  - 时段模板：场地 + 开始/结束时间；默认 **20:00–22:00**；快捷模板：晚间训练 20:00–22:00 / 上午训练 09:00–11:00 / 下午训练 14:00–16:00；单个 `el-form` 校验（场地、时间必填，结束>开始，起始日期≥今天）；
  - 起始日期默认明天（`disabled-date` 禁用过去）；三张范围卡：**一天（1 天）/ 一周（7 天）/ 一个月（30 天）**，实时显示日期区间；
  - 添加预览：`从 X 起，连续 N 天（至 Y），每天在「场地」添加 HH:mm–HH:mm，共 N 个时段` + 冲突跳过说明；
  - 提交“一键添加 N 个时段” → `addSchedulesBatchApi`（`POST /coach/schedule/batch`）；结果面板：`已添加 X 个时段，跳过 Y 个`、新增日期 chips、跳过日期+原因、created=0 提示；**继续添加**（起始日自动变为上段结束日+1）/ **完成**；
  - **模板记忆**：成功提交后写入 localStorage（`lwt-coach-schedule-template-v1`，字段 venueId/startTime/endTime/range），下次打开自动带出并校验场地；提示“已载入上次模板，修改后会自动记住”；
  - 浅/深主题（`--ai-*` 变量）；≤720px 单列、弹窗宽度自适应、内容可滚动（`.batch-dialog` 规则在 `src/style/coach-enroll.scss`）。
- **排课管理接入** `src/views/coach/schedules/index.vue`：`showBatchDialog`；`@success="handleBatchSuccess"` → 清空 `queryDate`、`pageNum=1`、重查列表；表头说明更新。
- **API/类型** `src/api/coach.ts`：`addSchedulesBatchApi({venueId,startDate,startTime,endTime,range})` → `ScheduleBatchResult`；`src/api/types.ts`：`ScheduleBatchRange = "day" | "week" | "month"`、`ScheduleBatchResult`、`ScheduleBatchSkipped`。后端见仓库根 `API.md` §3.1.1。
- **口径**：范围 = 起始日起连续 N 个日历日（含起始日）；逐日按单条排课同一套规则校验（过去/同教练冲突/场地占用/启用状态）；业务校验失败日期跳过并列出原因，其余创建成功（部分成功；事务仅对非业务异常整体回滚）；一次最多 30 天；同日同模板重复添加会因“已有排课冲突”跳过；创建的是普通排课（可启停/删除/查看报名学生/被预约）。
- **验证**：JUnit 37（新增 `CoachScheduleBatchServiceTest` 8）；`scripts/coach-repeat-smoke.mjs` **26/26**；`role-web-smoke` **48/48**（+6 弹窗只读检查）；`ui-smoke` 62/62、`ui-mobile-smoke` 76/76；手测（演示馆一周 → 6 成功/1 跳过“场地已被占用”；继续添加一周 → 7/0；深色/390/模板记忆/列表刷新）；截图 `review/coach-repeat-2026-12-30/`；说明 `review/coach-repeat-2026-12-30.md`。
- **已知小项**：范围不含“每周几/仅工作日/自然月”；默认场地为启用列表第一个（当前 Court 1），模板仅本地保存；无批量撤销/删除。演示日期续期见 `sql/seed-role-web-refresh-2026-12-30.sql`（固定日期种子跨天会陈旧）。

### 4.10 登录页 / 工作台宽屏自适应 + 删除登录页“演示账号”栏（2026-12-30）

- **删除演示账号栏**：`src/views/login/index.vue` 移除 `.ai-demo-hint`（“演示账号：admin / admin123”）；`src/style/ai-auth.scss` 与 `src/style/aitoolbox-light.scss` 删除相关规则。演示账号仍记录在文档中，登录页不再显示。
- **登录/注册页**（`src/style/ai-auth.scss`）：
  - 结构：`.ai-auth` 纵向 flex（`min-height:100dvh`）→ `.ai-auth__nav` → `.ai-auth__main { flex: 1 }` → 页脚贴底；主区内容在导航与页脚间**垂直居中**（改前贴顶、1920×1080 底部空 457px）；
  - 流式容器：`max-width:1360px`（≥1700 → 1520px），内边距 `clamp(24px,4vw,56px)`；网格 `minmax(0,1.05fr) minmax(400px,470px)`、`gap:clamp(36px,5vw,84px)`；
  - 流式字号：Hero 标题 `clamp(36px,3.55vw,68px)`（1920=68 / 1440=51 / 1366=41 / 1024=32）；正文 `clamp(14px,1.05vw,17px)`、max 600；面板 max **470**、padding `clamp(22px,2.4vw,32px)`、输入 44 / 登录按钮 46、标题 `clamp(23px,1.6vw,28px)`；chips/stats 间距与字号随视口放大；
  - 矮屏 `@media (min-width:1001px) and (max-height:790px)`：收紧留白、标题 `clamp(32px,3vw,48px)`、正文 14、表单项间距 13，1366×768 / 1280×720 / 1024×768 整屏无滚动并居中；
  - 平板 ≤1000：单列；Hero 720 居中、面板 480 居中、隐藏主导航链接；手机 ≤600：保持紧凑（28px 标题、隐藏 chips/stats、面板全宽）；注册页同壳（面板 max 500）。
- **角色工作台宽屏**（新增 `src/style/adaptive.scss`，`src/main.ts` 引入）：
  - `.app-main .main-content.<class>`（及 `app-main-nofixed-header`）为 `coach-schedules / coach-bookings / student-bookings / student-history / student-schedules / slots-page` 设 `margin-left/right:auto`，解决固定 1100–1200px 页面在大屏贴左、右侧大片空白（教练排课 1920：改前 x=234/w=1150、右空 536 → 改后 x=405/w=1320 居中、左右各 195）；
  - `@media (min-width:1600px)`：`coach-schedules`/`student-schedules` → 1320；`coach-bookings`/`student-bookings`/`student-history`/`slots-page` → 1240；≤1440 仅居中不改宽度；管理端数据看板/列表保持全宽（1920 内容 1662、图表正常）。
- **实测**：1920×1080 登录面板中心 544≈屏中心 540、内容 1520；1440 面板中心 453.5、内容 1360；1366 面板中心 393.5、无滚动；768 单列面板 x=144/w=480；390×844 `docW=390` 无滚动；390×667 仅纵向滚动；学生“我的预约”1920 宽 1240 居中。
- **验证**：`scripts/ui-adaptive-smoke.mjs` **20/20**；`role-web-smoke` 48/48、`ui-smoke` 62/62、`ui-mobile-smoke` 76/76；ESLint 0 warning、typecheck、build（3.75 MB）通过；无后端/数据改动。截图 `review/ui-adaptive-2026-12-30/`（20 张）；说明 `review/ui-adaptive-2026-12-30.md`。
- **取舍**：登录页为“整屏居中 + 放大”，未增添营销模块；数据密集管理端保持全宽；>1920 登录封顶 1520、角色页封顶 1320/1240。

### 4.11 教练课后评语：教练撰写 / 学生查看（2027-01-02）

- **路由/菜单**：教练端 `/coach/comments`「课堂评语」（`CoachComments`）、学生端 `/student/comments`「课堂评语」（`StudentComments`）；`src/router/modules/coach.ts` / `student.ts`。
- **类型 / API**：`src/api/types.ts`：`BookingVO` 增加只读评语字段（`commentId/commentRating/commentContent/commentTags/commentTime`）、`CourseComment`、`CoachCommentTask`、`CoachCommentSummary`；`coach.ts`：`getCommentTasksApi`（status=all/pending/done、keyword、分页）、`getCommentSummaryApi`、`saveCourseCommentApi`（PUT `/coach/comments` upsert）、`deleteCourseCommentApi`；`student.ts`：`getStudentCommentsApi`。
- **教练端课堂评语页** `src/views/coach/comments/index.vue`：hero 统计（已完成课次 / 已写评语 / 待写评语 / 平均评分）；标签页（全部/待写/已写，带计数）+ 搜索学生昵称/用户名 + 刷新；任务卡（待写优先；已写展示星级/标签/正文/更新时间；`写评语` / `修改评语` / `撤回`）；分页；撤回前 `ElMessageBox` 确认（含“再想想”）；空状态区分全部/待写/已写/搜索；`getFallbackPageNum(current, len, total, size)` 回退。
- **编辑器** `src/views/coach/comments/components/CommentEditorDialog.vue`：1~5 星（默认 5 星；`不评分` → null）、6 个固定标签多选（最多 5）、正文必填 1~500 字（`show-word-limit`；空内容显示 `.comment-error` 不关闭）、3 个快捷句（鼓励进步/技术要点/课后建议；追加可编辑、重复提示、超 500 拦截）；`保存评语`/`保存修改`；保存成功 `saved` + 关闭，父级刷新；`data-testid` 用类 `.comment-dialog/.comment-save/.comment-tag/.comment-star` 等。
- **预约列表接入** `src/views/coach/bookings/index.vue`：已完成卡片 `.cb-comment` 内嵌评语块（已写：星级/标签/正文/评语时间；待写：提示）；`.cb-actions` 对 completed 显示“写评语/修改评语”（`hasPerms("coach:comment:manage")`）；打开共用 `CommentEditorDialog`，保存后刷新列表；原有待确认/请假操作不变。
- **学生端课堂评语页** `src/views/student/comments/index.vue`：hero 统计（收到评语 / 平均评分 / 评语教练 / 最近评语日期）、按教练胶囊筛选（全部教练 + 各教练计数）、评语卡（教练头像/姓名、日期/时间/场地、5 星刻度、标签、引用正文、评语时间、已完成课程）；用 `fetchAllPages(getStudentCommentsApi)` 拉全后本地统计/筛选/分页；空状态“去上课历史”。
- **学生其他页面**：`student/history/index.vue` 每条已完成记录内嵌 `.record-comment`（星级/标签/正文/教练+时间 + “查看全部课堂评语”链接；未写提示）；`student/bookings/index.vue` 已完成且 `commentId` 的卡片显示“查看评语”→ `/student/comments`。
- **样式/主题**：新页面使用 `--ai-*` token 双主题；`src/style/coach-comment.scss` 处理 `.el-dialog.comment-dialog` 宽度/移动端滚动；`adaptive.scss` 纳入 `coach-comments`（≥1600→1320）与 `student-comments`（1240）居中；修复深色主题下 `.is-on/.is-active` 星级被 `html.dark` 覆盖成灰色（5 处显式金色规则）；`main.ts` 引入 `coach-comment.scss`。
- **验证**：JUnit 51；`course-comment-smoke` 46/46；`coach-comment-ui-smoke` 37/37（含 coach4 搜索 Student Zhang → booking 75 写评语保留；student1 3 条/4.7/教练筛选/深色/历史/我的预约/390）；`role-web-smoke` 53/53；`ui-adaptive-smoke` 22/22；`ui-smoke` 62/62；`ui-mobile-smoke` 82/82；ESLint/typecheck/build（3.81 MB）；截图 `review/coach-comment-2027-01-02/`（15 张）；说明 `review/coach-comment-2027-01-02.md`；接口 `API.md` §2.9/§3.8/§6。
- **取舍**：仅 completed + 本人预约可写；一约一条（可改/撤回）；不设草稿、学生回复、管理员审核、评语通知；评分可选、标签前端固定 6 个；列表内存筛选分页。

## 5. 鉴权与会话

- 登录有效期 **24 小时**（与后端 JWT / Redis 会话一致）。登录响应返回 `{ token, userId, userType, permissions }`；token 保存在 `authorized-token` Cookie（JS 可读），`user-info` localStorage 只存 `userId/userType/nickname/roles/permissions/avatarUrl/expires`。
- 登录成功：保存 token → `POST /user/online` → 拉取 `/auth/info` → 初始化路由/菜单 → 建立通知 WebSocket。
- 刷新/直接打开业务页：路由守卫**先调用 `/auth/info` 同步 `userType/roles`**（角色以服务端为准，降低 localStorage 被篡改的影响），再按 `meta.roles` 判定页面权限；网络异常时沿用本地角色，避免刷新即被误踢。运行期路由判定优先读取 Pinia 内存中的角色（登录/刷新时由服务端写入），不依赖可被随手修改的 localStorage。随后 `initRouter()` 恢复菜单并停留在当前页面（不再强制跳 `/welcome`）。
- 登录失效：业务码 `401`（兼容旧码 `1004/1005`）或 HTTP 401 统一由 `src/utils/session.ts` 的 `handleAuthExpired()` 处理：清 token、清 Pinia 会话、断开 WebSocket、重置路由/页签并跳 `/login`；并发多次 401 只执行一次。本地 `expires` 已过期时**直接拒绝请求**（不再放行无 token 请求）。
- 退出登录：先 `POST /user/offline`（失败忽略）→ `POST /auth/logout`（失败忽略，服务端会吊销 token 并清在线）→ 清本地会话、断 WS、跳登录页。
- **按钮级权限（Phase A · 静态角色权限码）**：`/auth/login` 与 `/auth/info` 下发 `permissions: string[]`；`userStore.permissions` 与 `user-info.permissions` 同步保存（登录写入；刷新/直达时路由守卫调用 `/auth/info` 重新同步）。`src/utils/auth.ts` 的 `hasPerms(value)` 读取 `user-info.permissions`：`string` 用 `includes`；数组用 `every`（全部包含）；**未同步到 `permissions` 时返回 `false`**（不再恒为 `true`）。页面关键操作按钮用 `v-if="hasPerms('...')"` 控制；`v-perms` 指令与 `<Perms>` 组件复用同一判断，现在会真正生效。

  静态权限码（由后端 `PermissionCatalog` 按角色固定下发，前端不硬编码角色→权限映射）：

  | 范围 | 权限码 |
  |---|---|
  | 通用 | `notification:view`、`profile:view`、`profile:edit`、`avatar:upload` |
  | 学生 | `student:schedule:view`、`student:coach:view`、`student:booking:view`、`student:booking:create`、`student:booking:cancel`、`student:booking:leave` |
  | 教练 | `coach:venue:view`、`coach:schedule:view`、`coach:schedule:manage`、`coach:booking:view`、`coach:booking:confirm`、`coach:booking:reject`、`coach:leave:handle` |
  | 管理员 | `admin:dashboard:view`、`admin:report:export`、`admin:venue:view`、`admin:venue:manage`、`admin:user:view`、`admin:user:manage`、`admin:recharge`、`admin:notification:view` |

  页面按钮与权限码对照：

  | 页面 | 受控操作 | 权限码 |
  |---|---|---|
  | `/admin/users` | 新增用户；操作列（禁用/启用、重置密码、转角色） | `admin:user:manage` |
  | `/admin/venues` | 新增、编辑、删除、状态启停 | `admin:venue:manage` |
  | `/admin/recharge` | 确认充值 | `admin:recharge` |
  | `/admin/dashboard` | 导出 Excel 报表 | `admin:report:export` |
  | `/coach/schedules` | 新增排课、删除、启停开关 | `coach:schedule:manage` |
  | `/coach/bookings` | 确认预约 / 拒绝预约 / 请假审批（同意或拒绝） | `coach:booking:confirm` / `coach:booking:reject` / `coach:leave:handle` |
  | `/student/schedules` | 预约 | `student:booking:create` |
  | `/student/bookings` | 取消预约 / 请假 | `student:booking:cancel` / `student:booking:leave` |
  | `/student/info`、`/coach/info` | 更换头像、恢复默认头像 | `avatar:upload` |

  无权限时：按钮/操作列隐藏（无操作的行显示 `--`，场地的状态启停与排课的启停改为只读标签）；列表与详情仍可查看。部分权限（如只有 `coach:booking:confirm` 没有 `coach:booking:reject`）时仅显示对应按钮。
- 权限分层：页面级由前端路由 `meta.roles` 控制；按钮级由静态权限码 + `hasPerms` 控制显隐；接口级由后端 `@RequireRole` + `@RequirePermission` + Redis 会话校验兜底；前端权限只影响可见性/体验，不能替代后端校验（接口无权限返回 403/1006，前端中文提示「无权限执行该操作」）。
- 已知限制（未改项）：token 仍存于非 `HttpOnly` Cookie，需要防 XSS 才能避免被脚本读取；改为后端下发 `HttpOnly` Cookie 会话 + CSRF 防护需后端配合，本轮未做。静态权限码按角色固定，暂不支持按用户自定义/动态 RBAC（见第 8 节）。

## 6. 通知与 WebSocket

- 前端零新依赖，手写原生 STOMP 1.2 客户端：`src/utils/stomp.ts`。端点 `/ws-native`（**不使用 SockJS**），地址由 `VITE_API_URL` 自动推导。
- 连接流程：`WS open → CONNECT`（头：`accept-version:1.2`、`host:localhost`、`Authorization:Bearer <token>`）→ `CONNECTED` → `SUBSCRIBE /topic/{role}/{userId}`。仅订阅自己的频道（后端会校验 `SUBSCRIBE` 归属）。
- 断线重连：指数退避（1s → 2s → 4s … 最长 30s），重连成功后自动重新订阅；收到认证/订阅权限类 `ERROR` 时停止重连（避免无意义刷屏）。
- 事件类型映射（`src/utils/notification.ts`）：`BOOKING_NEW`、`BOOKING_CONFIRMED`、`BOOKING_REJECTED`、`LEAVE_NEW`、`LEAVE_APPROVED`、`LEAVE_REJECTED`、`LEAVE_AUTO_APPROVED`（学生提前请假，通知教练+管理员）。
- 收到 `MESSAGE` 后：`ElNotification` 提示 → 刷新未读数（`GET /notifications/unread-count`）与列表（`GET /notifications/page`：通知中心停留在当前页时刷新当前页，其他页面刷新第一页供铃铛展示）→ 通过 mitt 广播 `notification` 事件，当前业务页（预约/排课/看板等）按需刷新。
- 通知已落库：即使 WS 断开，进入通知中心或铃铛仍可通过 `GET /notifications/page` 查看；支持 `PUT /notifications/read/{id}`、`PUT /notifications/read-all`、`DELETE /notifications`。旧 `GET /notifications?limit=` 后端保留兼容，但 Web 端已不再使用（不再一次拉全量）。
- **通知分页与未读数（Phase A）**：`/notifications` 列表使用 `el-pagination`（`total` 来自 `PageHelper.total`；当前页/每页条数绑定 `store.pageNum`/`store.pageSize`，可选 10/20/50；切页调用 `store.fetchList(page)`，刷新调用 `store.refreshAll(store.pageNum)`）；空页自动回退到有效页；`total≤pageSize` 时分页控件仍保留显示。**未读角标/“未读 N 条”使用接口 `unreadCount`**，不再由当前页 `list` 推导：`markRead` 先本地减 1 再以接口校准；`markAllRead` 后当前页全已读且 `unreadCount=0`；`clearAll` 重置 `list/total/pages/pageNum/unreadCount`。铃铛仍用 `store.list.slice(0, 8)` 展示最近通知；打开铃铛时若通知中心停留在第 2+ 页会拉回第一页并校准未读数。`store.unreadList` 仅保留为“当前页未读项”的兼容 getter。
- 登录后/刷新恢复登录态时建立连接，同时拉取第一页通知 + 未读数；退出/登录失效时断开并重置通知 store。

## 7. 错误提示与日期

- 错误提示统一中文化：`src/utils/http/error.ts` 维护业务码（401/1001/1002/1003/1004/1005/1006 等）与常见英文消息的映射；后端返回的中文业务原因（如“课时不足，请先充值”“该预约已处理”）原样透出；网络异常/超时给出中文提示。
- 403 / 1006：接口级无权限（`@RequirePermission` 返回 403 或业务码 1006）以中文友好提示展示（不打断当前页面，`1006` 映射为「无权限执行该操作」）；页面级无权限由路由守卫跳 `/error/403`。
- 日期统一使用本地时区（`src/utils/date.ts`）：`formatLocalDate()` 替代 `toISOString().slice(0, 10)`，避免 UTC+8 的 00:00–07:59 取到“昨天”；时间展示 `formatTimeRange()`（如 `09:00-10:00`）、`formatDateTime()`。

## 8. 已知限制 / 未改项

| 项 | 现状 | 原因 / 后续 |
|---|---|---|
| token 存非 HttpOnly Cookie | JS 可读，存在 XSS 窃取风险 | 改为 HttpOnly Cookie 会话 + CSRF 需后端改造；前端已做本地过期拒绝、401 清会话、退出吊销与在线清理 |
| 头像存储依赖后端配置 | 后端未配置 OSS 时落本地 `uploads/` 并返回 `/uploads/avatars/...`；同源 `/api` 部署需 Nginx 额外反代 `/uploads/`（见第 3 节），否则头像 404；配置 OSS（或 `AVATAR_PUBLIC_BASE_URL` 绝对地址）后为绝对 URL | 前端按 API origin 解析相对头像地址；头像不再以 base64 存 localStorage（旧的 `user-avatar-*` 缓存不再读写，可忽略/清理） |
| 静态角色权限 | 权限码按角色固定（学生/教练/管理员），暂不支持按用户自定义权限或动态 RBAC；前端按 `permissions` 做按钮显隐，接口仍由后端 `@RequirePermission` 校验 | 后续若换数据库 RBAC，只需后端继续下发 `permissions`，前端 `hasPerms` 无需改 |
| 昵称/手机号编辑 | 当前 Web 个人信息页只展示资料与头像，无编辑保存表单（此前版本即无）；后端 `POST /auth/profile`（`profile:edit`）已就绪 | 本轮 Phase A 未要求新增；如需可在信息页补编辑弹窗并调用 `updateProfileApi`（前端已封装） |
| 微信服务通知 | 后端仍为 Mock，Web 端不涉及 | 小程序/后端后续真实对接 |
| 生产/预发布默认 `/api` | 需要 Nginx 同源反代（见第 3 节） | 若独立部署后端域名，构建时覆盖 `VITE_API_URL` 为完整地址 |
| 移动端宽表横向滚动 | 表格保留全部列，窄屏左右滑动查看（有提示）；不是卡片式列表 | 固定操作列在窄屏会把内容挤没，因此统一取消 `fixed`；后续可按页改为卡片列表 |
| 桌面固定操作列 | 已移除 10 个页面的 `fixed="right"`，窄桌面宽表也会横向滚动 | 如确需桌面固定列，可用 ≥769px 媒体查询单独启用，避免移动端挤压 |
| Excel 导出 / Web 趋势范围 | 均只含**已上课（completed）**：上课明细=每节课日期/场地/上课时间/学生/教练；趋势汇总=按周/按月/按季/按日统计 + 分类汇总；不包含 pending/confirmed/cancelled 等全部预约流水、用户列表或充值流水；趋势按周/月/季/日补 0（周>104/月>120/季>40/日>366 时仅列有记录时间）；Web 选项仅周/月/季 | 如需“全部预约明细/用户/充值”导出，可按同一 `ClassReportExcelWriter` 模式扩展；未做流式导出；Excel 未内嵌图表 |
| 上课历史（管理端） | “班课”按 `schedule_date + start_time + end_time + venue_id + coach_id` 对 `completed` 预约自然合并，未关联 `slot_class` 模板/分组名称；搜索命中时保留整班名单（非只列命中学生）；关键词只匹配昵称/用户名（不搜手机号）；仅 completed | 如需显示时段班课模板名/分组或按班级实体聚合，可按相同字段关联 `slot_class` 扩展；数据量大时可将内存分组/分页改为 SQL |
| 教练端 / 学生端 Web | 已按小程序内容重做主要页面（卡片式 + 时段班课 + 历史统计 + 我的菜单）；未做 Web 注册页、未做小程序下拉刷新/触底加载（用刷新 + 分页）；学生可预约/我的预约默认全部日期；`role-web-smoke`/截图依赖演示种子 `seed-history-demo.sql` + `seed-role-web-demo.sql`；时段班课演示截止日期固定，过期后开放列表为空 | 如需 Web 注册页、通知 tab 化、按“今天”默认筛选，或调整时段班课截止时间，可继续 |

## 9. 目录结构（主要）

```
src/
├── api/                  # 接口封装与公共类型（types.ts：PageResult、BookingVO、NotificationItem 等）
├── layout/               # 布局（导航栏、侧边栏、通知铃铛 lay-notice）
├── router/               # 路由与守卫（modules/* 为角色路由；notifications.ts 为通知中心）
├── store/modules/        # Pinia：user（会话/权限/头像）、notification（通知分页/未读/WS）、permission、multiTags 等
├── utils/
│   ├── apiBase.ts        # VITE_API_URL / WS 端点 / 头像等资源 URL 解析
│   ├── auth.ts           # token / 用户信息（含 permissions、avatarUrl）/ hasPerms（静态角色权限）
│   ├── avatar.ts         # 头像上传前置校验（JPG/PNG/WebP、≤2MB）与提示文案
│   ├── bookingStatus.ts  # 7 种预约状态标签与颜色（+ 旧 leave）
│   ├── date.ts           # 本地时区日期/时间格式化
│   ├── http/             # axios 封装 + error.ts 中文错误映射
│   ├── notification.ts   # 通知事件类型映射与兜底文案
│   ├── pagination.ts     # PageHelper 适配、空页回退
│   ├── session.ts        # 登录失效统一处理
│   └── stomp.ts          # 原生 WebSocket STOMP 1.2 客户端
└── views/                # student/*、coach/*、admin/*、notifications、welcome、login、register
```

## 10. 排查提示

- **登录后页面空白 / 菜单为空**：确认后端 `/auth/info` 可用、token 未过期；刷新后由路由守卫同步角色并 `initRouter()`。
- **按钮不显示（新增/编辑/删除/充值/确认/取消/请假等）**：确认登录响应与 `/auth/info` 返回 `permissions` 数组、且 localStorage `user-info.permissions` 含对应权限码（可对照第 5 节）。Phase A 后端未上线/未返回 `permissions` 时 `hasPerms` 返回 `false`，按钮会隐藏；重新登录或刷新页面触发 `/auth/info` 同步。即使按钮可见，接口无权限仍会返回 403/1006。
- **头像上传失败 / 头像 404**：前端仅允许 JPG/PNG/WebP、≤2MB（`src/utils/avatar.ts`）；上传走 `POST /user/avatar`（multipart 字段 `file`），返回地址写入 `user-info.avatarUrl` 并同步 Pinia。若返回 `/uploads/...`，确认 Nginx 已反代 `/uploads/`（第 3 节）或后端已配置 OSS / 绝对 `AVATAR_PUBLIC_BASE_URL`；413 请检查后端/网关的 multipart 大小限制。
- **通知不弹 / 未读数不对**：确认 `VITE_API_URL` 推导出的 WS 地址浏览器可达（`ws://localhost:8080/ws-native` 或 `wss://<域名>/api/ws-native`）；即使 WS 不可用，通知仍会落库，刷新通知中心可见（`GET /notifications/page` + `GET /notifications/unread-count`）；检查浏览器控制台 WebSocket 握手与 STOMP `CONNECTED`。
- **生产登录 404 / 请求打到前端**：检查 Nginx `/api/` 反代与末尾 `/`（去前缀）；只有静态文件没有反代时，`/api/auth/login` 会落到前端路由。
- **`/auth/info` 401 后一直跳登录**：属正常失效处理；重新登录即可。若刚登录就 401，检查后端 Redis 中 `user:token:{userId}` 与会话是否一致（例：在别处重新登录会使旧 token 失效）。
- **页面出现 `[vue-tsc] Definitions of the following identifiers conflict with those in another file: __VLS_IntrinsicElements ... __VLS_PrettifyGlobal`（TS6200）**：
  - 这是 `vue-tsc 2.0.29` 在 **watch 模式**下生成 Volar 全局类型时与 `vite-plugin-checker 0.7.2` 组合的已知问题（参见 [vuejs/language-tools#4620](https://github.com/vuejs/language-tools/issues/4620)），不是场地管理等业务页面的代码错误；`pnpm typecheck`（非 watch）和 `vite build` 可以正常通过。
  - 本项目已在开发用 checker 中**关闭 `vueTsc`**（`build/plugins.ts`：仍保留 `typescript` 与 `eslint` 检查），因此该 `[vue-tsc]` 覆盖层不会再出现；SFC 类型检查请用 `pnpm typecheck`。
  - 若你本地仍出现：确认已拉取最新 `develop`（`1c451bc` 起），并检查是否残留重复目录 `src/src/`（此前一次误提交已 force-push 修正）；`src/src/` 会让同一批 `.vue` 被扫描两份，删除后重启 `pnpm dev`。
- **页面提示“pageSize 不能超过 100”**：后端分页上限为 100；客户端不要传 `pageSize: 1000`。需要全量数据（课时充值页学生列表、欢迎页待确认统计）请使用 `src/utils/pagination.ts` 的 `fetchAllPages()`（按 100 循环翻页）。
- **手机/窄屏页面出现横向溢出或组件相互挤压**：移动端样式在 `src/style/mobile.scss`（≤768px），并已做成 2 列卡片、上下堆叠与表格横向滚动；若新增页面使用了固定像素宽度的筛选控件或超宽表格，请在 360/390 px 下检查（可参照 `scripts/ui-mobile-smoke.mjs`），并复用 `el-form :inline`、`el-row`/`el-col :xs/:sm/:lg` 或 `mobile.scss` 的模式，避免写死 `width: 500px` 之类。
- **上课趋势汇总（Web）不显示 / 切换没反应 / 数据为空**：
  - 确认后端已重启到含 `GET /admin/stats/trend` 的版本、`/auth/info` 权限含 `admin:dashboard:view`；旧后端会 404 → 前端提示“获取趋势汇总失败”。
  - 切换只调 `/admin/stats/trend`；日期筛选（当日/本周/本月/本季/全部/自定义范围）会传入 `startDate/endDate`，`granularity` 为 `week|month|quarter`；若筛选范围内没有已上课记录，给定了日期时表格会显示补 0 周期（全 0），未给日期时为空表 + “暂无已上课数据”。
  - 周为自然周（周一~周日，ISO 周次如 `2026-W01` 可能跨年）、季为自然季度（Q1 1-3 / Q2 4-6 / Q3 7-9 / Q4 10-12）；首尾周期可能超出筛选日期范围，但只统计范围内的已上课记录。环比首期 `—`、上期 0→`新增`、由有到无 `-100.0%`。
- **管理端“上课历史”搜不到 / 班课人数不符 / 菜单不显示**：
  - 只统计 `completed`；`pending/confirmed/cancelled` 等不会出现在这里。班课按“同一日期 + 起止时间 + 场地 + 教练”合并，同一班课的学生数=名单人数（按学生 ID 去重）；如果同一时段被拆成不同教练/场地会分成不同班课。
  - 搜索范围：默认“全部（学生或教练）”匹配昵称/用户名；选了“仅学生/仅教练”时不会跨范围命中。关键词首尾空格会忽略；不搜索手机号。命中时仍显示整班名单，只高亮命中项。
  - 菜单不显示：确认 `/auth/info` 的权限含 `admin:dashboard:view` 且角色为 admin（旧登录缓存需重新登录）；旧后端会 404 → 页面提示获取失败，需重启到含 `/admin/class-history` 的版本。
- **导出 Excel 失败 / 下载到的是 JSON / 按钮不显示**：
  - 按钮不显示：确认 `/auth/login` 与 `/auth/info` 的 `permissions` 含 `admin:report:export`（Phase A 静态权限；旧后端/旧登录缓存需重新登录或刷新触发 `/auth/info`）。
  - 日期范围不合法（开始晚于结束）会返回业务码 400（HTTP 200 + JSON）；无权限为 403/1006，未登录为 401。`exportClassReportApi` 已识别 Blob 的 JSON 类型并转为中文提示；若绕过它直接 `window.open`，浏览器会把 JSON 显示/下载出来。
  - 导出口径：仅 `completed` 预约、按上课日期过滤；明细按“每名学生一行”，同一节课多名学生会有多行；趋势汇总按周/月/季/日补 0（空档 0 行/备注“该周/当月/该季无已上课记录”），首期环比为 `—`、上期 0 本期有课为 `新增`、由有到无 `-100.0%`。跨域读取 `Content-Disposition` 需后端暴露该响应头（已配置）；前端不依赖它，自行生成下载文件名。
