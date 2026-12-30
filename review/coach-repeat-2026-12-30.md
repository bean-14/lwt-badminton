# 2026-12-30 教练端“重复添加时段”：模板 + 一键铺一天 / 一周 / 一个月

## 1. 需求

> “再给教练端排课加一个重复添加时段功能，比如设定好20：00-22：00的模板，可以有一个按钮一键添加，可以是添加一天的，一周的，一个月的。”

落地：

- 教练端 → 排课管理工具栏新增 **“重复添加”** 按钮（新增排课左侧）；
- 弹窗内设定 **时段模板**（场地 + 开始/结束时间，默认 **20:00–22:00**，即“晚间训练”快捷模板；可改场地/时间，也可一键套用 晚间/上午/下午 三个快捷模板）；
- 选择 **起始日期**（默认明天，不可选过去日期）与 **重复范围**：
  - **一天**：仅起始日 1 天；
  - **一周**：从起始日起**连续 7 天**（含起始日）；
  - **一个月**：从起始日起**连续 30 天**（含起始日）；
  - 每个范围卡片会实时显示日期区间（如 `12-31 ~ 01-06`）与天数；下方有添加预览（场地、时间、日期范围、共 N 个时段）；
- 点 **“一键添加 N 个时段”**：调用批量接口逐日创建；已存在排课 / 与本人其他排课冲突 / 场地被其他教练占用 / 已过期日期 **自动跳过并列出原因**，其余日期正常添加（部分成功）；
- 结果面板：`已添加 X 个时段，跳过 Y 个`（成功/警告态）、新增日期 chips、跳过日期 + 原因列表、计划天数/时间/场地；**继续添加**（自动从上一段结束日次日起算）或 **完成**（关闭并查看刷新后的排课列表）；
- 弹窗会**记住上次使用的模板**（场地 + 起止时间 + 范围，localStorage `lwt-coach-schedule-template-v1`），下次打开自动带出（提示“已载入上次模板，修改后会自动记住”）；
- 浅色 / 深色主题自适应，桌面 1440 与 390 手机可用；移动端范围卡片纵向排列、弹窗宽度自适应、内容可滚动。

## 2. 规则与边界

- **范围定义**：`range=day` → 1 天；`week` → 7 天；`month` → 30 天；从 `startDate` 起按本地日历日连续加 1 天（含起始日）；返回 `endDate = startDate + days - 1`。
- **逐日校验**（与单条新增排课完全一致）：不能添加已过去的时间；同一教练任意场地时间重叠不可；同一场地任意教练时间重叠不可；教练/场地需启用；`startTime < endTime`。
- **部分成功**：业务校验不通过（`BusinessException`）的日期跳过并写入 `skippedDetails{date, reason}`；其余日期继续创建。批量方法加了事务，若出现非业务异常（数据库错误等）则整体回滚。
- **起始日期**：不能早于今天（前端日期选择器禁用过去 + 后端 400）；起始日为今天时若该时段已过，则仅跳过今天，后续日期仍可创建。
- **重复提交**：同一天相同模板再次添加会命中“该时段与您已有的排课冲突”并跳过（不产生重复排课）。
- **上限**：一次最多 30 天；分钟级/自定义周期、周几选择、法定节假日跳过等未做（当前需求只要求一天/一周/一个月）。
- **排序/分页**：批量创建的排课与单条排课完全一致（启用状态、`已约 0 人`、可被学生预约、可单独启停/删除/查看报名学生）；成功后前端回到第一页、清空日期筛选并刷新列表。
- **模板记忆**：仅本地浏览器 localStorage（不落库）；模板名称为“场地 + 时间”，未做命名模板管理/多模板列表。

## 3. 后端

### 3.1 新接口 `POST /coach/schedule/batch`

- 权限：`@RequireRole("coach")` + `coach:schedule:manage`；`coachId` 取自 JWT，只能给自己加排课；
- 请求体（`ScheduleBatchDTO`）：
  ```json
  { "venueId": 6, "startDate": "2026-12-31", "startTime": "20:00", "endTime": "22:00", "range": "week" }
  ```
  校验：`venueId/startDate/startTime/endTime` 必填；`range` 必填且只能是 `day|week|month`；`endTime > startTime`；`startDate >= 今天`；场地存在且启用。
- 返回 `data`（`ScheduleBatchResultVO`）：
  `range, days, startDate, endDate, startTime, endTime, venueId, venueName, requested, created, skipped, createdDates[], skippedDetails[{date, reason}]`。
- 错误：非法 range / 过去起始日期 / 时间倒置 / 无效场地 / 缺字段 → 400；未登录 401；学生/管理员 → 403；他人排课不涉及（批量只写自己）。
- 实现：`CoachScheduleService#addSchedulesBatch`（`CoachScheduleServiceImpl`，`@Transactional`），循环构造 `ScheduleDTO` 调用既有 `addSchedule`（复用同一套校验、冲突检查与插入），捕获 `BusinessException` 记录跳过原因；`CoachController` 新增 `/schedule/batch`。

### 3.2 文件

- 新增 DTO/VO：`ScheduleBatchDTO`、`ScheduleBatchResultVO`、`ScheduleBatchSkippedVO`（`lwt-pojo`）；
- 修改：`CoachScheduleService` / `CoachScheduleServiceImpl`（批量方法）、`CoachController`（批量端点）；
- 新增 JUnit：`CoachScheduleBatchServiceTest` **8 项**（day=1 / week=7 / month=30 与日期范围及 insert 次数、冲突日期部分跳过其余创建、非法 range、过去起始日、时间倒置、禁用场地；Mockito + ReflectionTestUtils 不连库）；
- 文档：`API.md` 速查表 + §3.1.1；README / TODO。
- 无 schema/表/权限码改动；既有接口与“报名学生”功能不变。

## 4. 前端

### 4.1 新增 `src/views/coach/schedules/components/BatchAddDialog.vue`

- 单一 `el-form`（场地、开始时间、结束时间、起始日期）；校验规则 + 时间先后/日期校验；
- 三个快捷模板：晚间训练 20:00–22:00（默认高亮）、上午训练 09:00–11:00、下午训练 14:00–16:00；
- 三张范围卡（一天/一周/一个月）含天数、说明、日期区间、单选指示；点击切换实时更新预览与主按钮文案；
- 添加预览：`将从 {起始日} 起，连续 {N} 天（至 {结束日}），每天在「{场地}」添加 {HH:mm}–{HH:mm} 时段，共 {N} 个时段`；下方说明冲突跳过规则；
- 结果面板：成功/警告 banner、计划摘要、新增日期 chips、跳过明细（日期 + 原因）、created=0 提示、下一步提示；底部“继续添加 / 完成”；
- 关闭/取消在提交中禁用；`append-to-body`；移动端 `@media (max-width:720px)` 单列布局；
- 模板记忆：成功提交后保存 `{venueId,startTime,endTime,range}`；打开时校验场地仍在启用列表，否则回退第一个；`已载入上次模板` 提示；
- 样式：`<style scoped>` + `--ai-*` 变量，浅/深色均适配；`.batch-dialog` 宽度/移动端滚动规则在 `src/style/coach-enroll.scss`。

### 4.2 接入排课管理 `src/views/coach/schedules/index.vue`

- 工具栏：`重复添加`（默认按钮，`Calendar` 图标） + `新增排课`（主按钮）；打开重复添加时收起内联新增表单；
- 新增 `showBatchDialog`；`BatchAddDialog v-model` + `:venues="venueList"` + `@success="handleBatchSuccess"`；
- `handleBatchSuccess`：清空 `queryDate`、`pageNum=1`、重查列表（弹窗内同时展示结果）；
- 表头说明补一句“支持一键重复添加一天 / 一周 / 一个月”；
- `src/api/coach.ts`：`addSchedulesBatchApi` + 类型 `ScheduleBatchRange / ScheduleBatchResult / ScheduleBatchSkipped`；`src/api/types.ts` 同步。

## 5. 演示数据日期续期（与功能同日、因时间跨天）

由于当前日期已到 **2026-12-30 14:2x**，上一轮 role 演示里 `2026-12-30 09:00` 的 pending 已过期变为 `no_confirm`，学生端可预约从 9 个降到 7 个，固定日期演示/断言失效。新增并应用 `sql/seed-role-web-refresh-2026-12-30.sql`（幂等；备份 `%TEMP%\lwt-booking-before-refresh-seed.sql`）：

1. 清理 student1 已过期失效预约（`no_confirm/cancelled/rejected` 且已过期；本次清掉 1 条 `2026-12-30 09:00 no_confirm`）；
2. 新增 **2027-01-05 09:00–11:00 演示馆 · 黄教练** 排课 + student1 `pending` 预约；
3. 新增 **2027-01-06 14:00–16:00 练习场B · 林教练** 排课（无预约；保证今天 14:00–15:30 时段过期后仍有 ≥8 个可预约时段）。

**当前库**：student1 可预约 **9 个**（黄教练 3 个：12-31、01-02、01-05；含今日 14:00）；我的预约 **5 条**（`2027-01-05 pending` + `2026-12-31 confirmed` + 3 completed）；completed **64** / 班课 **24** / 7889 分钟不变；pending **7**、confirmed 1；`coach_schedule` **128**（+1）；coach1 预约仍 **11 条**（6 待确认 + 5 完成）；黄教练新增 1 条 pending；`role-web-smoke` 学生/教练既有断言已做**日期无关化**（不再硬编码 2026-12-30 林教练、黄教练筛选数量改为范围断言），演示数据不再因当天时段过期而误报（但固定日期种子跨多日后仍需续期；见 `review/test-data-2026-12-29.md` §8）。

> 重复添加功能本身**不写演示种子**：测试使用远期日期创建并在结束时通过 API 删除，当前排课仍为 coach1 的 3 个演示排课。

## 6. 验证

环境：preview 8849（构建 `VITE_API_URL=http://127.0.0.1:8080`）、8080 新 jar（PID 39020）、默认浅色主题、当前库（含续期数据）。

| 验证 | 结果 |
|---|---|
| JUnit（`mvnw test`） | **37 项**通过：新增 `CoachScheduleBatchServiceTest` **8**；原有 29（CoachEnrollment 5 / ClassHistory 7 / ClassReportExcelWriter 9 / OssClientLoad 1 / PermissionCatalog 2 / JwtUtils 4 / PageHelperTest 1） |
| 新接口冒烟 `scripts/coach-repeat-smoke.mjs` | **26/26**：day=1 天、同天重复→跳过（排课冲突）、week=7 天、month=30 天、本人冲突部分跳过（6 成功/1 跳过）、场地被其他教练占用部分跳过（6/1，原因含“场地”“占用”）、非法 range/过去起始日/时间倒置/无效场地/缺字段→400、学生 403/管理员 403/未登录 401、教练预约仍 11 条、**测试排课全部清理且 coach1 恢复 3 个** |
| `scripts/role-web-smoke.mjs` | **48/48**（原 42 + 6 项重复添加）：打开弹窗、默认模板 20:00–22:00（晚间训练高亮）& 三范围 & 一键添加 7 个时段、默认一周/起始明天/连续 7 天预览、切一个月（30 天/+29）、切一天（1 天）、快捷模板上午↔晚间、取消不产生排课（仍 3 个）。同时学生端断言日期无关化（可预约 9 个、黄教练筛选 3 个、我的预约 5 条 pending+confirmed+3 completed）通过 |
| `scripts/ui-smoke.mjs` | **62/62**（学生/管理端既有页面不受影响） |
| `scripts/ui-mobile-smoke.mjs` | **76/76**（排课/预约 390 无溢出；重复添加弹窗 390：`docW=390`、弹窗宽 374px、范围卡单列、内容滚动、按钮可见） |
| 手工 UI 实测（无头 Edge） | ① 默认模板 20:00–22:00 / 一周 / 起始明天 / 预览 7 个时段；② 切一个月 → 30 个时段、日期至 +29；③ 真实提交（选演示馆、默认明天、一周）→ `已添加 6 个时段，跳过 1 个`，跳过 `2026-12-31 该场地在该时段已被占用`；④ `继续添加` 自动变 2027-01-07，再提交一周 → `已添加 7 个时段`；⑤ 列表刷新 17 个排课并出现 20:00–22:00 新排课；⑥ 深色弹窗正常；⑦ 390 弹窗无溢出；⑧ 无控制台异常；⑨ 测试后 API 清理恢复 3 个排课；另测默认 Court 1 一周 7/7 成功、继续添加 7/7 成功（已清理） |
| 构建 | ESLint 0 warning、`pnpm typecheck`、`pnpm run build`（3.75 MB）通过 |

截图：`review/coach-repeat-2026-12-30/`（7 张）：
- `batch-dialog-light.png`（弹窗默认态：20:00–22:00、一周、起始明天、预览）
- `batch-dialog-month-light.png`（切“一个月”：30 天预览）
- `batch-result-partial-light.png`（部分成功：6 成功 + 跳过 2026-12-31 场地占用原因）
- `batch-result-success-light.png`（继续添加一周：7 成功、无跳过）
- `batch-dialog-dark.png`（深色弹窗 + “已载入上次模板”）
- `batch-dialog-mobile-390.png`（390 手机弹窗）
- `coach-schedules-after-batch-light.png`（添加后列表刷新，含 20:00–22:00 新排课）

## 7. 取舍 / 已知小项

- 范围是“从起始日起连续 N 天”（1/7/30），不是“每周几”或“自然月”；界面与文档均写明；如需要“每周一/三/五”或“仅工作日”可后续扩展（后端 DTO 可加 `weekdays[]`）。
- 冲突日期部分成功并列出原因；不会自动改时间或替换已有排课；全部冲突时 `created=0` 并提示。
- 默认模板场地为“当前启用场地列表第一个”（当前库为 Court 1），时间 20:00–22:00；用户可改场地并会被记住；快捷模板仅切换时间，不改场地。
- 模板只存浏览器 localStorage；换浏览器/清缓存后回到默认 20:00–22:00 + 第一个场地；未做服务端模板管理。
- 批量无撤销/批量删除；如需回滚只能逐条删除（本功能创建的是普通排课，可正常启停/删除；有有效预约时删除会被现有规则拦截）。
- 截图中 `coach-schedules-after-batch-light.png` 是部分成功那轮（9 个排课）；`batch-result-success-light.png` 的 7 个新增当时未在列表截图（已清理）。
- 详情页/报名学生等既有功能未受影响；demo 日期续期脚本见 §5（固定日期跨天会陈旧）。

## 8. 提交

- `develop`：`ac23f5a` feat(web): 教练端排课“重复添加时段”（模板 + 一键一天/一周/一个月）
- `master`：`feat(coach-repeat): 排课批量添加接口/单测/冒烟/截图/文档 + 演示日期续期`
