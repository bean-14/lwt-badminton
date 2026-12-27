# 2026-12-27 管理端数据看板恢复记录

## 现象

用户反馈“一些之前管理端的数据看板不见了”。

## 原因

本仓库 `develop` 分支上一版（`8640be6`，5 月）的管理端看板包含：

- 4 个概览卡片（总预约数 / 场地数 / 教练数 / 学生数）
- 快捷日期范围（当日 / 本周 / 本月 / 本季 / 自定义）+ 日期选择器
- 3 个 ECharts 图表：**场地使用统计、教练上课统计、学生上课统计**
- 对应的 `/admin/stats/venue|coach|student` API 封装与类型

而桌面 `lwt-badminton-frontend` 快照是另一个较简版本：只有“总预约数 + 场地表格 + 教练表格”，没有学生上课统计、没有 ECharts 图表、没有快捷日期。
12 月 24 日把桌面快照提交到 `develop`（`7a81fe8`）时，相当于用简版看板覆盖了旧分支的完整看板，所以这些“之前的看板”就不见了。
（这不是迁移数据造成的数据丢失；`/admin/stats/student` 等接口一直有数据。）

## 修复（`develop` 提交 `9479fb8`）

以旧 `develop` 看板为蓝本，并结合本次 completed 口径与原始总数卡片，恢复并增强：

- **3 个 ECharts 图表**：场地使用统计、教练上课统计、学生上课统计（无数据时显示“暂无已上课数据”）
- **3 个明细表格**：场地使用明细（含位置）、教练上课明细、学生上课明细（带占已上课比例进度条）
- **快捷日期**：当日 / 本周 / 本月 / 本季 / 全部 + 自定义日期范围；使用本地时区 `formatLocalDate`，修复旧实现 `toISOString()` 的 UTC 偏移；切到“全部”会立即刷新
- **概览卡片**：已上课（已完成，completed）、场地总数、教练总数、学生总数（后三者为原始总数，不受日期筛选影响）
- **API**：`src/api/admin.ts` 新增 `getVenueStatsApi` / `getCoachStatsApi` / `getStudentStatsApi` 及 `VenueStatsItem` / `CoachStatsItem` / `StudentStatsItem` 类型
- 保留原有 completed 统计口径与 `/admin/dashboard` 的汇总数据

## 验证

- ESLint（`--max-warnings 0`）、`pnpm typecheck`、`pnpm exec vite build` 均通过
- 无头 Edge UI 冒烟（`scripts/ui-smoke.mjs`，8848 前端 + 8080 后端）：**33/33 通过**
  - 看板包含“场地使用统计 / 教练上课统计 / 学生上课统计”标题
  - 3 个 ECharts canvas 已渲染（`canvas >= 3`）
  - 迁移后的统计明细可见（演示馆 / 黄教练 / 王小明）
  - 无控制台异常、无失败请求
  - 其余管理端/学生端页面、分页控件照常通过

## 说明

- 上面恢复的是**本仓库旧版**已有的看板；如果你说的“之前看板”是指 `lwt` 里那套新版 Flyway 应用（分组/名额报名/课程反馈/公告/余额流水等）的管理界面，那些界面/接口本仓库代码里从来没有，需要另做功能开发，不能仅靠恢复前端。
