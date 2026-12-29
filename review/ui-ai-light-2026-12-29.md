# 2026-12-29 浅色主题（默认）+ 浅色 / 深色双主题切换（参考 token.aitoolbox.xin）

## 1. 需求

> “浅色的也按照参考站来，然后默认为浅色。”

在上一版全站深色主题（`review/ui-ai-dark-2026-12-29.md`）基础上：

- 参考站浅色模式（`https://token.aitoolbox.xin` 切换“浅色”）的视觉语言实现**全站浅色主题**；
- **默认浅色**（`DarkMode=false / OverallStyle=light`，新会话、旧缓存重置后都是浅色）；
- 保留深色主题（上一版视觉）；登录页/注册页/顶栏均可一键切换，**刷新后保持所选主题**。

## 2. 参考站浅色模式提取（无头 Edge 实测）

- 背景：纯白 `#ffffff`，叠加非常淡的**天蓝（左上）/ 薄荷绿（右上）/ 淡紫粉（下方）**柔光 + 浅灰细网格；
- 文字：近黑 `lab(2.75 0 0)`（≈ `#0b0b0b`）；次要文字中性灰；浅灰边框 `#e8e8e8`；
- 大标题第二行仍为**蓝→紫渐变**（与深色一致）；徽章为浅蓝底 + 蓝字 + 青绿点；
- 卡片/终端为**白色玻璃**（白底、浅灰细边、轻阴影）；主按钮为亮蓝渐变/蓝；次按钮白底描边；
- 整体比深色更“通透、留白、轻盈”，而不是简单把深色反相。
- 仅借鉴风格，不复制品牌/文案/图片/代码。

## 3. 实现

### 3.1 默认浅色

- `public/platform-config.json`：`DarkMode=false`、`OverallStyle=light`、`Theme=default`（保持与深色一致的布局主题名，便于两套主题共用选择器）、`EpThemeColor=#3B9EFF`、`HideFooter=true`、`ResponsiveStorageNameSpace=responsive-v3-`（旧 `responsive-v2-` 的深色偏好自动失效，默认回到浅色）。
- `src/main.ts`：移除写死的 `document.documentElement.classList.add("dark")`；改为按顺序引入深色主题、登录/注册样式、浅色主题；主题状态交给 pure-admin `useDataThemeChange`（`html.dark` ↔ 无 dark）与 `responsive-v3-layout` 持久化。

### 3.2 深色规则隔离（避免深浅互相打架）

- 原 `src/style/aitoolbox.scss` 改名为 **`src/style/aitoolbox-dark.source.scss`**（可维护源文件），新增生成脚本 **`scripts/build-aitoolbox-dark.cjs`**：
  - 先编译 SCSS，再用 PostCSS 给每条选择器加 `html.dark ` 前缀；已是 `html.dark` 的规则保留；`:root, html.dark` 变量块收敛为 `html.dark`；移除仅全局的 `html, body, #app` 高度规则（由浅色主题提供）。
  - 输出 **`src/style/aitoolbox-dark.scss`**（自动生成，勿直接改；改源文件后重跑脚本）。
  - 结果：深色 245 条规则全部只在 `html.dark` 下生效；浅色下不会残留深色玻璃/深色侧栏，深色下则与上一版视觉一致（已用切换 + 截图复核：看板、学生排课/时段班课等）。
- 新增 **`src/style/aitoolbox-light.scss`**：默认主题（`html:not(.dark)`），包括：
  - 浅色 AI 变量 + Element Plus 浅色变量（主色 `#3B9EFF`、成功 `#10B981`、警告 `#F59E0B`、危险 `#EF4444`、白底、浅灰边框、柔和阴影）；
  - 页面底：白 + 天蓝/薄荷/淡紫柔光 + 46px 浅网格；
  - **浅色侧边栏**：白玻璃渐变、浅灰边、logo 深色渐变文字；菜单文字 `#475569`、hover `#f1f5f9`、父级激活淡蓝；**active 蓝→紫渐变胶囊（白字）**（覆盖 pure-admin `layout-theme-default` 的深色侧栏、子菜单 `#0f0303` 背景与默认 active 伪元素色）；
  - navbar / tags-view 白玻璃；面包屑、用户区、关闭按钮浅色；
  - Element：白玻璃卡片（16px 圆角、细边、轻阴影）、蓝渐变主按钮 + 白底描边次按钮 + 浅色 plain、白底输入/选择器/日期、白底 popper/下拉/日期面板、浅色表格（`#f8fafc` 表头、`#f3f9ff` hover）、分页（active 蓝渐变）、单选按钮组、胶囊标签（浅蓝/浅绿/浅黄/浅红/浅灰）、白底 Dialog/MessageBox/Message、描述列表、表单标签、loading 等；
  - 学生/教练/管理端卡片页在浅色下复用其原有浅色 scoped 样式，并补充白玻璃卡片、hover 淡蓝、已预约/已报名淡绿、Coach 胶囊/入口卡/我的菜单浅色细节；
  - `上课历史` / `时段班课` Hero 改为**白 + 天蓝/薄荷柔光玻璃**（深色标题、次要文字灰、统计数字蓝→紫渐变、分隔线浅灰、分组胶囊白玻璃、刷新白玻璃、tabs 白玻璃 active 蓝渐变、脚注浅色）；
  - 登录 / 注册页浅色：白底 + 蓝/薄荷/淡紫柔光 + 浅网格；深色标题 + 蓝紫渐变高亮、浅蓝徽章、白玻璃 chips、白玻璃登录面板（顶部蓝紫渐变细线）、白底输入、蓝渐变按钮、浅色 mono 状态脚。布局与深色共用 `ai-auth.scss`，颜色全部由 `aitoolbox-light.scss` 覆盖。

### 3.3 一键切换浅色 / 深色

- 新增组件 **`src/components/ThemeToggle/index.vue`**：使用 pure-admin `useDataThemeChange` + `useDark`；点击设置 `dataTheme`、调用 `dataThemeChange("dark" | "light")`，同步 `$storage.layout`（持久化）与 `html.dark`；太阳/月亮图标与 `title`/`aria-label` 随状态切换（“切换到浅色模式 / 切换到深色模式”）。
- 放置位置：
  - **登录页**顶部（注册账号按钮左侧）与 **注册页**顶部（返回登录按钮左侧）；
  - 应用顶栏：`lay-navbar` 通知铃铛与头像之间（桌面 / 手机均显示）。
- 设置面板原有“整体风格：浅色 / 深色 / 系统”仍可用，与顶栏切换共用同一套状态。
- 实测（全新 profile）：首屏 `html.layout-theme-light`、body `#fff` → 点登录页切换 → `html…dark`、body `#070b10` → 再点 → `layout-theme-default`（无 dark）、body `#fff`；登录后顶栏切换 → 深色 → **刷新页面仍保持深色**（`responsive-v3-layout.darkMode=true`）→ 再点回浅色。`title` 同步变化。

### 3.4 看板 ECharts 随主题换色

`src/views/admin/dashboard/index.vue`：
- 引入 `useDark()` + `computed` 画板 `chartTheme`：深色沿用上一版（暗坐标/暗 tooltip/青绿折线/渐变柱），浅色使用浅色坐标 `#64748b/#94a3b8`、分割线 `#eef2f7`、白底 tooltip（`#e2e8f0` 边、`#0f172a` 字）、blue→blue/teal/purple 渐变柱与深青折线 `#0d9488`（面积更淡）；
- `watch(isDark)` 在切换时 `nextTick` 重绘四张图（场地/教练/学生/趋势）并 resize；
- 实测：浅色看板（白底 + 蓝/青/紫渐变柱 + 深青折线 + 白 tooltip 配色）与切换后深色看板（暗色画板）均正常；四张图随主题即时换色。

## 4. 验证

| 验证 | 结果 |
|---|---|
| 默认浅色（全新 profile） | `html.layout-theme-light`、body 白 `rgb(255,255,255)`；登录页浅色（标题近黑、面板白玻璃）；登录后 `layout-theme-default`（无 dark）；侧边栏白玻璃、app 背景 `rgb(249,251,253)`、卡片 `rgba(255,255,255,.84)` |
| 切换 / 持久化 | 登录页 ✓、注册页 ✓、顶栏 ✓；浅→深→浅正常；深色下刷新仍为 `layout-theme-default dark`；顶栏图标/title 同步；`responsive-v3-layout` 记录 `darkMode/overallStyle` |
| 浅色侧边栏 | active 伪元素 `linear-gradient(135deg,#3b9eff,#6d6afc)`、白字；父级淡蓝；嵌套菜单浅色；无深红/深蓝残留 |
| ECharts | 浅色画板 & 深色画板截图各 1 张（看板），切换后自动重绘 |
| 390 登录页 | `docW=390`、`vw=390`、可见输入 2、登录按钮可见、主题按钮可见；浅色手机截图 |
| 角色页面浅色 | 学生 5 页、教练 3 页、管理端历史/用户/欢迎/通知：截图目检通过；无控制台异常/失败请求 |
| 角色页面深色（回归） | 切换后学生排课 / 时段班课、管理员看板截图目检通过；深色样式与上一版一致 |
| 移动端 390 | 学生排课 / 时段班课、教练预约：`docW=390/vw=390`；`ui-mobile-smoke` 全量通过 |
| `scripts/role-web-smoke.mjs`（默认浅色） | **33/33** 通过 |
| `scripts/ui-smoke.mjs`（默认浅色） | **62/62** 通过 |
| `scripts/ui-mobile-smoke.mjs`（默认浅色） | **76/76** 通过 |
| 构建 | ESLint 0 warning、`pnpm typecheck`、`pnpm run build`（3.69 MB）通过 |
| 回归（未改后端/数据/接口） | JUnit 24、export 28/28、trend 45/45、history 37/37 未重复跑（上一轮刚通过） |

## 5. 截图

目录 **`review/ui-ai-light-2026-12-29/`**（24 张）：
- 浅色登录桌面 / 390 手机、浅色注册桌面、登录页切深色（`login-dark-desktop.png`）；
- 管理端：看板浅色、看板深色（切换后 + 刷新保持）、上课历史、用户管理、欢迎、通知中心（浅色）；
- 学生端浅色：可预约时段 / 我的预约 / 时段班课 / 上课历史 / 个人信息（桌面）+ 可预约时段 / 时段班课（390）；
- 学生端深色回归：可预约时段、时段班课（`*-dark-desktop.png`）；
- 教练端浅色：排课管理 / 预约列表 / 个人信息（桌面）+ 预约列表（390）。

上一版深色截图仍在 `review/ui-ai-2026-12-29/`（全深色主题版）；`review/role-web-2026-12-29/`、`review/class-history-2026-12-29/`、`review/trend-2026-12-29/`、`review/export-2026-12-29/` 为更早的浅色旧版截图（保留对照）。

## 6. 文件清单

前端（develop）：
- 新增：`src/style/aitoolbox-light.scss`、`src/style/aitoolbox-dark.scss`（生成）、`scripts/build-aitoolbox-dark.cjs`、`src/components/ThemeToggle/index.vue`
- 重命名/调整：`src/style/aitoolbox.scss` → `src/style/aitoolbox-dark.source.scss`（源文件，仅深色）
- 修改：`public/platform-config.json`、`src/main.ts`、`src/views/login/index.vue`、`src/views/register/index.vue`、`src/layout/components/lay-navbar/index.vue`、`src/style/ai-auth.scss`、`src/views/admin/dashboard/index.vue`、`README.md`、`README.en-US.md`
- 不改：路由/权限/API/store/业务逻辑/后端/数据库/演示数据

后端仓库（master）：
- 新增：`review/ui-ai-light-2026-12-29.md`、`review/ui-ai-light-2026-12-29/`（24 张）
- 修改：`README.md`、`TODO.md`、`review/ui-ai-dark-2026-12-29.md`（标注已被双主题版取代）、`review/role-web-2026-12-29.md`（改版说明）
- 无 SQL/脚本/Java 改动

## 7. 取舍 / 已知小项

- 默认浅色；深色保留为可选（上一版视觉）。登录页/顶栏都可切换；切换持久化。
- 浅色侧边栏 active 为蓝→紫渐变胶囊（参考站主按钮的蓝紫气质）；深色仍沿用上一版 active 样式。
- 深色 CSS 采用“源 SCSS + 生成脚本 + 生成文件”的方式，只是为了与浅色隔离；不要直接编辑 `aitoolbox-dark.scss`，改 `aitoolbox-dark.source.scss` 后运行 `node scripts/build-aitoolbox-dark.cjs`。
- 看板趋势表“起止日期”列在 1440 下仍折行（上一版已存在）；浅色下欢迎页图标浅色底自然融合。
- 未做“跟随系统”的额外入口（pure-admin 设置面板原本带系统选项，本次未改其逻辑）。

## 8. 提交

- `develop`：`c0fd763` feat(web): 默认浅色主题（参考 token.aitoolbox.xin 浅色）+ 深浅双主题切换 + 看板随主题重绘
- `master`：本次提交（`docs(ui-ai-light): 浅色主题截图、说明与默认浅色文档同步`）
