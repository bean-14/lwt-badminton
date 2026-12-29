# 2026-12-28 Web 移动端适配记录（≤768px）

> **后续追加（2026-12-29）**：看板新增趋势卡片/上课历史，以及教练端/学生端页面仿小程序重做后，移动冒烟已扩展至 **76/76** 通过（390×844）；上课历史/学生时段班课/教练排课/预约等全部页面 390 无整页横向溢出，360 审计学生 5 页 + 教练 3 页均 `docW=360`、卡片不溢出；桌面 UI 冒烟 62/62、角色页面冒烟 33/33。详见 `review/class-history-2026-12-29.md`、`review/trend-2026-12-29.md`、`review/role-web-2026-12-29.md`。

## 1. 问题与复现

用户反馈：Web 端手机适配不完整，组件展示相互挤压。用无头 Edge 在 390×844（DPR 2）下登录三角色逐页截图确认（截图为 `review/mobile-2026-12-28/before-*.png`）：

| 页面 | 现象 |
|---|---|
| 欢迎页（三角色） | 统计/快捷操作 `el-col :span="6"` 在 390px 下 4 张并排，每张约 80px，文字逐字换行（“数据看板”竖排成 4 行）；统计标签被截断 |
| 课时充值 | `:span="16"` + `:span="8"` 硬并排，学生列表只剩用户名/昵称、手机号被裁；右侧“充值操作”仅 ~90px，文字一行 2 字 |
| 场地/用户/预约/通知等有表格的页面 | 表格操作列写了 `fixed="right"`（120~300px），在 390px 下把其余列全部挤出可视区；用户管理几乎只剩“操作”列；表格被挤得只有零星几列 |
| 所有分页 | `total, sizes, prev, pager, next, jumper` 全部展示，宽度超出卡片，左右被裁切（“共 N 条”/箭头/前往页看不到） |
| 筛选区 | `el-form :inline` 的日期/教练/查询按钮换行不好看；日期范围 350px 溢出；M12 时段班课/学员分组/成班分配头部的按钮与筛选下拉被裁（“新增模板”等超出） |
| 对话框 | `width="860px"`（时段模板）、`380px`（预约确认）在 390px 下超出屏幕；label 与输入框左右挤压 |
| 补丁说明（踩坑） | 第一次把 `mobile.scss` 用 `@import` 放进 `src/style/index.scss`，它在 `main.ts` 中先于 `tailwind.css` 与 `element-plus/dist/index.css` 加载 → 同等优先级的 `.el-card__body`、`.el-pagination` 等规则被组件库后加载的样式覆盖，只有带 `!important` 的规则生效；已改为 **在 `main.ts` 中、Element Plus CSS 之后导入** `mobile.scss` |

## 2. 修改内容

### 2.1 新增全局覆盖层 `src/style/mobile.scss`（仅 `@media (max-width: 768px)`）

- 导入位置：`src/main.ts`，紧跟 `import "element-plus/dist/index.css"`（**必须晚于 Tailwind/Element Plus**）；不影响桌面端。
- 页面/卡片：`.p-6` 12px；卡片头/身 padding 收窄（头 12/14、身 12/14；欢迎页统计卡 10px）；卡片头部 `.flex` 允许换行，标题 + 筛选/按钮不再被裁。
- 栅格：`.el-row { row-gap: 12px }`，换行后卡片不贴在一起。
- 筛选表单：`.el-form--inline` 改纵向、每项 100%，控件与日期范围 100% 宽；按钮换行。
- 表格：
  - 字体 12px、按钮更紧凑；
  - 兜底把 `.el-table-fixed-column--left/right` 改为 `position: static`（即使以后有人写回 `fixed` 也不至于挤没列）；
  - 卡片内出现表格时，用 `:has(.el-table)::before` 在表格上方显示“左右滑动表格查看完整内容 →”（不支持的浏览器只是不显示提示，不影响布局）；
  - 保留全部列，交给 Element Plus 内部横向滚动容器（`overflow-x: auto`）。
- 分页：隐藏 `.el-pagination__sizes`、`.el-pagination__jump`；总数、页码、上下页居中并允许换行；pager 按钮缩小。
- 对话框/确认框：`.el-dialog { width: calc(100vw - 20px) !important; max-width: 720px; margin: 3vh auto 20px }`；`.el-message-box` 同宽限制；对话框内 `.el-form-item` 改为块级、label 在上、控件在下、`margin-left: 0`；`.el-input-number` 100%。
- 通知下拉：`.notice-panel { width: min(340px, calc(100vw - 16px)) !important }`。
- 其它：提示 `el-alert` 字号、描述单元格换行、消息提示最大宽度。

### 2.2 模板调整

- **欢迎页** `views/welcome/index.vue`：
  - 统计卡 `:xs="12" :sm="12" :md="6"`（手机 2 列）；快捷操作 `:xs="12" :sm="12" :md="6"`；
  - 图标 `w-9 h-9 sm:w-12 sm:h-12`、`gap-2 sm:gap-4`、`shrink-0`；标签 `text-xs sm:text-sm whitespace-nowrap`；卡片加 `welcome-stat-card` 以在手机端 10px 内边距；360px 下 “待确认预约” 实际 `clientWidth=60, scrollWidth=60` 不再截断。
- **数据看板** `views/admin/dashboard/index.vue`：统计卡 `:xs="12" :sm="12" :lg="6"`（手机 2×2，不再 4 张纵向拉很长）。
- **课时充值** `views/admin/recharge/index.vue`：`:span="16"` → `:xs="24" :lg="16"`；`:span="8"` → `:xs="24" :lg="8"`；手机端列表在上、充值操作在下（全宽 318px），桌面不变。
- **学生/教练个人信息** `views/student/info`、`views/coach/info`：头像行 `avatar-card-row flex items-center gap-4 sm:gap-6`（可换行），文字容器 `min-w-0 flex-1`。
- **表格固定列**：10 个页面移除 `fixed="right"`：
  `admin/{venues,users,slot-classes,student-groups,time-slots}`、`coach/{schedules,bookings}`、`student/{schedules,bookings}`、`notifications`。
  （原固定列在 390px 下占 120–300px，几乎吞掉整个表格；移除后各列都保留在滚动容器里，可滑到操作列；桌面端也不再固定，宽表在窄桌面会横向滚动。）
- **README**：`README.md` 新增 §4.1“移动端适配”、§8 两条取舍、排查提示；`README.en-US.md` 补一段摘要。

### 2.3 测试脚本

- 新增 `scripts/ui-mobile-smoke.mjs`：390×844，三角色共 **20 个路由**，每路由检查：页面渲染、整页无横向溢出（忽略本身横向滚动的标签栏/表格容器）、所有可见表格可横向滚动且能滚到最后一列；另查欢迎页统计标签不溢出、新增场地对话框不出屏且表单项纵向堆叠、登录页不溢出。**67 项全部通过**。
- 修改 `scripts/ui-smoke.mjs`：`Network.loadingFailed` 现在记录请求 URL（之前只记 requestId），使原本针对外部图标请求 `api.unisvg.com` 的超时过滤真正生效（该外网请求超时与业务无关；不记 URL 时过滤失效导致误报“看板图表渲染失败”）。**48 项全部通过**。

## 3. 验证结果

环境：当前 `master`（`3781006`，含 `@Lazy` 循环依赖修复）重新 `mvn clean package` 成功、JUnit 8 项通过，jar 起在 **8081**；`develop`（`e3cde72`）`pnpm run build` 后 `vite preview` 起在 **8849**（`VITE_API_URL=http://127.0.0.1:8081`）。用户自己的 8080 / 8848 在验证过程中停止（非本轮操作），所以使用 8081/8849 完成验证；8081/8849 验证后已停止。

| 验证 | 结果 |
|---|---|
| ESLint `--max-warnings 0` | 通过 |
| `pnpm typecheck`（tsc + vue-tsc） | 通过 |
| `pnpm run build`（默认 `/api` 生产配置） | 通过（46 s，3.58 MB） |
| `stylelint src/style/mobile.scss` | 通过（先 `--fix` 调整属性顺序/gap 简写） |
| 移动端冒烟 `scripts/ui-mobile-smoke.mjs`（390×844） | **PASS=67 FAIL=0** |
| 360×800 小屏审计（三角色 17 个页面） | 全部 `docW=360`；无非滚动元素溢出（仅顶部标签栏本身横向滚动）；表格 `overflow-x:auto` |
| 桌面 UI 冒烟 `scripts/ui-smoke.mjs` | **PASS=48 FAIL=0**（含登录、24h token、WS、看板三图、充值、通知分页、权限码、头像入口、角色篡改等） |
| 表格横向滚动实测 | 场地 `cw=288/sw=550` → 可滚到操作列/状态；用户 `288/660`；通知 `288/996`；学生时段 `288/750`（均可滚到底） |
| 对话框实测 | 新增场地/用户/分组/时段模板、新增排课、预约确认：均不超出 390px；表单项纵向堆叠；时段模板 860px 对话框变为 370px 宽可滚动 |
| 截图 | `review/mobile-2026-12-28/before-*.png`（改前 5 张拼图）与 `after-*.png`（改后 9 张：主要页面、横向滚动/充值/对话框、360px 小屏） |

## 4. 已知取舍 / 未做

- 宽表采用**横向滚动**而不是移动端卡片式重排：保留全部字段、改动面小、对各业务页一致；代价是需要左右滑动（卡片内有提示；顶部标签栏本身也可横向滚动）。
- **桌面端固定操作列一并取消**（10 个页面）：保证窄屏不挤压的最直接方式；宽表在窄桌面会横向滚动。若后续想恢复，可用 `@media (min-width: 769px)` 按页启用，不影响手机。
- `:has()` 提示在较老浏览器不显示（仅少一行提示，不影响功能）。
- 未在实体手机/微信内置浏览器实测；只做了无头 Edge 的 390 / 360 CSS 像素验证。360 下最终仅修正了欢迎页统计标签（其他页面只用 390 截图确认 + 360 溢出审计）。
- M12 的成班展开行、分配教练等低频弹窗未逐个截图；它们沿用同一 `el-dialog` 规则（已用时段模板 860px 对话框与 4 个业务对话框验证），展开行内表格同样受 `.el-table` 滚动规则覆盖。
- 未改后端/接口/权限/路由；未改登录页设计（登录/注册页本来就有窄屏样式，390px 截图正常）。

## 5. 提交

| 仓库/分支 | 提交 |
|---|---|
| `develop`（Web 前端，19 文件） | `e3cde72` feat(web): 移动端适配（≤768px）… |
| `master`（冒烟脚本 + 截图 + 本记录） | 本次文档提交（`scripts/ui-mobile-smoke.mjs`、`scripts/ui-smoke.mjs`、`review/mobile-2026-12-28/`、`review/mobile-adaptation-2026-12-28.md`、README） |

> 后续（2026-12-28 晚）：管理员看板新增“导出 Excel 报表”按钮（`admin:report:export`）后，移动冒烟增加 1 项（看板导出按钮不超屏）→ **68/68**，桌面 UI 冒烟 **49/49**；详见 `review/export-2026-12-28.md`。移动端适配本身未改动。

## 6. 后续建议（可选）

1. 在真机（Android Chrome / 微信内置浏览器）走一遍：360–430px 宽，重点看表格滑动是否顺手、对话框滚动是否受底部安全区影响。
2. 如果希望表格在手机上不用左右滑：优先把学生/教练的“可预约时段/我的预约/预约列表/通知中心”改为移动端卡片列表（字段少、操作少），管理端宽表保留横向滚动。
3. 新页面沿用 `el-form :inline`、`el-row`/`el-col :xs/:sm/:lg`、`flex-wrap` 和 `mobile.scss` 的模式；不要写死 `width: 500px`；在 390/360 下跑一次 `ui-mobile-smoke.mjs`。
