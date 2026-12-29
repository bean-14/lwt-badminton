# 2026-12-29 教练端“查看课程报名学生”：hover 前五 + 省略号 + 详情页

## 1. 需求

> “给教练端查看课程做一个组件，鼠标放上去能看到前五个报名的学生，若比五个多就省略用省略号表示后面的，点击后有详情页，有报名的所有学生信息。”

落地为：

- **排课卡片内的“报名学生”组件**（教练端 → 排课管理，每条排课卡片）：展示前 5 位报名学生头像（按报名先后）+ 超过 5 位时的“…”省略 + 人数；
- **鼠标悬浮**：浮层展示前 5 位报名学生（报名序号、姓名/账号、手机号、分组、剩余课时、状态、报名时间）；若多于 5 位，用“…”行提示“还有 N 位学生，点击查看全部”；
- **点击**（组件本身或浮层任意位置）→ **报名学生详情页** `/coach/schedules/:id/students`，展示该课程**所有**报名学生的完整信息，支持状态筛选、关键词搜索；
- 仅教练本人可看自己的排课；浅色（默认）与深色主题均适配；桌面 + 390 手机。

## 2. 数据口径（与“已约人数”的关系）

- **课程** = 一条排课（`coach_schedule`）；预约通过“教练 + 日期 + 开始时间 + 结束时间”关联，与现有 `bookedCount` 的统计口径完全一致。
- **报名学生名单** = 状态 `pending`（待确认）、`confirmed`（已确认）、`leave_pending`（请假待审批）、`completed`（已完成）；**不含** `cancelled`（已取消）、`rejected`（已拒绝）、`no_confirm`（教练未确认）。理由：前四类学生确实报过名（含已上完课），后三类未形成报名/已退出。
- **排序**：报名时间 `create_time` 升序（最早报名在前；同时间按预约 ID 升序）；同一学生如有多条有效记录只保留最早一条。**前 5 位**即 hover 预览名单，第 6 位起用“…”省略，仅在详情页展示。
- `total` = 去重后的报名学生总数（含已完成）；`activeCount` = pending + confirmed + leave_pending（= 卡片“已约 N 人”）；`pendingCount / confirmedCount / leavePendingCount / completedCount` 为各状态人数。
- 因此**历史课程**会出现“已约 0 人”而“报名学生 3 人（已完成）”的差异：卡片“已约”指当前有效预约，组件“报名学生”指含已完成的名单（浮层/详情页均标注“含已完成”）。未来课程两者一致。
- 只返回课堂管理所需字段，不返回密码等敏感信息。

## 3. 后端

### 3.1 新接口

`GET /coach/schedules/{scheduleId}/students`（`@RequireRole("coach")` + `coach:schedule:view`）

- 仅排课所属教练可查看：他人排课 → `403 无权查看该课程的报名学生`；排课不存在 → `404 排课不存在`；未登录 401；学生/管理员 403；
- 返回 `CoachScheduleStudentsVO`：`schedule`（ScheduleVO，`bookedCount=activeCount`）、`total`、`activeCount`、`pendingCount`、`confirmedCount`、`leavePendingCount`、`completedCount`、`students[]`；
- `students[]` 每项 `CoachEnrollmentStudentVO`：`bookingId, studentId, username, nickname, phone, avatarUrl, groupId, groupName, remainingHours, status, createTime, confirmTime, leaveReason, leaveTime`。

### 3.2 新增 / 修改文件

- 新增 VO：`lwt-pojo/.../vo/CoachEnrollmentStudentVO.java`、`CoachScheduleStudentsVO.java`；
- 新增服务：`lwt-server/.../service/CoachEnrollmentService.java`（构造注入 `CoachScheduleMapper / BookingMapper / SysUserMapper / VenueMapper / StudentGroupMapper`；无 N+1：批量查学生、分组；按状态双保险过滤；学生去重；归属校验）；
- 修改控制器：`CoachController` 注入 `CoachEnrollmentService` 并新增上述接口（放在 `/coach/schedules` 之后）；
- 新增 JUnit：`CoachEnrollmentServiceTest` 5 项（报名先后排序 + 前五数据/状态口径/字段/分组、学生去重保留最早、空名单、403 他人排课、404 不存在）；
- 文档：`API.md` 速查表 + §3.2.1 新接口说明；README / TODO / review 同步。
- **不改**既有接口行为；`/coach/bookings`、`/coach/schedules` 等契约保持；权限码沿用 `coach:schedule:view`，无新增权限/表/schema。

## 4. 演示数据：`sql/seed-coach-enroll-demo.sql`（已应用，幂等）

目标：让默认教练 `coach1` 的 **2027-01-04 09:00-11:00 演示馆**排课有 **6 位报名学生**（>5 才会出现省略号）：

- 原有 `Student Chen`（student2, student5）pending（报名 2026-12-29 10:40，来自 `seed-role-web-demo.sql`）；
- 新增 5 位 pending：**王小明（student3）、李小红（student4）、张小强（student5）、刘小芳（student6）、赵大宝（student7）**，报名时间 2026-12-28 09:00 / 09:01 / 09:02 / 09:03 / 09:04（早于 Student Chen）；
- 结果按报名先后：**#1 王小明 → #2 李小红 → #3 张小强 → #4 刘小芳 → #5 赵大宝**（hover 展示这 5 位），**#6 Student Chen**（仅详情页）；
- 另用已有历史课程 **2026-12-26 15:00-17:00 演示馆** 的 3 位 completed 学生验证“≤5 不省略、全部已完成”的名单（郑小天、刘小芳、王小明）；
- 应用前备份：`%TEMP%\lwt-booking-before-enroll-seed.sql`；只写 `booking`（pending），不改课时/已完成/趋势统计；
- 当前库：completed **64** / 班课 **24** / 总时长 **7889** 分钟不变；pending **7**（原 2 + 新 5）、confirmed 1；`coach_schedule` 126 不变；coach1 预约 **11 条**（5 已完成 + 6 待确认；预约列表第一页 10 条 + 第 2 页 1 条）；student1 的预约（5 条）与历史（3 条）不受影响（本次新增未选 student1）。

> 说明：因新种子影响 coach1 预约条数与 01-04 已约人数，`role-web-smoke` 既有断言已更新（预约列表 6→10 张/共 11 条、待确认 1→6；排课 01-04 已约 1→6 人），并新增 9 项报名学生 UI 断言。

## 5. 前端

### 5.1 `ScheduleEnrollPreview` 组件（`src/components/ScheduleEnrollPreview/index.vue`）

- 放在排课卡片 `.sched-meta` 下方（`.sched-enroll`），每张排课卡片一个；
- 组件挂载 / 激活 / 排课 `bookedCount` 变化时请求 `getScheduleStudentsApi(id)`；模块内不缓存，通过 500ms 去抖避免重复请求；
- **触发器**：`报名学生` + 前 5 位学生头像（圆形首字，6 套渐变色，按 studentId 稳定分配）+ 超过 5 位时末尾“…”头像 + `N 人` + 箭头；
  - 0 人：显示“暂无人报名”，仍可点击进详情页（空态）；加载中“加载中…”；错误“查看报名学生”；
  - 整按钮可点击、可键盘聚焦（`type="button"`、`aria-label`、`title`）；小屏（≤768px）隐藏文字标签/箭头、头像缩小，保证单行不换行；
- **悬浮浮层**（`el-popover` trigger=hover，`show-after=120ms`，`popper-class="enroll-popover"`，teleported）：
  - 头部：`报名学生 · 含已完成`、课程日期时间、`共 N 人`；
  - 前 5 位：报名序号圆标、头像、姓名+`@账号`、手机号 / 分组 / 剩余课时、状态标签（待确认/已确认/请假待审批/已完成不同色）、报名时间；每行 hover 高亮；
  - 多于 5 位：`… 还有 N 位学生，点击查看全部`（明确省略号 + 数量）；≤5 位：“已展示全部报名学生”；
  - 脚注：`按报名先后排序 · 仅展示前 5 位` + `查看全部 N 位学生 →`；
  - 整个浮层可点击/回车 → 详情页；0 人/加载/错误各有提示；
- 视觉：浅色/深色双主题全部用 `--ai-*` 变量与半透明蓝；浮层样式集中在 `src/style/coach-enroll.scss`（teleported 内容需要全局样式），并在 `main.ts` 引入。

### 5.2 详情页（`src/views/coach/schedule-students/index.vue`）

- 路由：`/coach/schedules/:id/students`，name `CoachScheduleStudents`，`roles: ["coach"]`，`showLink: false`（不占侧边栏菜单）；点击组件/浮层 `router.push({ name: "CoachScheduleStudents", params: { id } })`；
- **课程摘要 Hero**：日期大徽标（日/月·星期）、时间、启用/禁用标签、场地、教练、排课编号、完整日期；说明“名单按报名先后排序；hover 前五；超过五位用省略号；本页展示全部”；右侧 4 项统计（报名学生 / 当前有效 / 待确认 / 已完成）；
- **报名学生名单**：
  - 头部：共 N 人、按报名先后、全部学生信息、`当前显示 X / N`；
  - 状态筛选胶囊：全部 / 待确认 / 已确认 / 请假待审批 / 已完成（带人数）；关键词搜索：姓名 / 账号 / 手机号；清空筛选；
  - 每个学生一张卡片（含左侧状态色条、报名序号 `#1`~`#N`、头像、姓名 + 状态标签、`@账号`、预约单号、学生 ID、报名时间；下方字段网格：手机号、学员分组（未分组明确标注）、剩余课时、确认时间；有请假时显示请假原因/申请时间）；
  - 按原报名顺序渲染（筛选/搜索后序号仍为原始报名序号）；空名单/筛选无结果分别提示；
- **状态**：加载中、错误（404/403/网络等用 `el-result` + 重试/返回）、刷新、返回排课管理；`?id` 变化自动重载；直接访问 URL 可独立打开；
- **视觉**：样式使用 `--ai-*` 变量 + 半透明色，浅色/深色均适配；桌面 1440 与 390 手机无横向溢出；移动端 Hero 上下堆叠、统计 2 列、学生字段单列、筛选横向滚动。

### 5.3 改动文件（前端）

- 新增：`src/components/ScheduleEnrollPreview/index.vue`、`src/views/coach/schedule-students/index.vue`、`src/style/coach-enroll.scss`
- 修改：`src/api/coach.ts`（`getScheduleStudentsApi` + 类型导出）、`src/api/types.ts`（`CoachEnrollmentStudent` / `CoachScheduleStudents`）、`src/views/coach/schedules/index.vue`（卡片内接入组件）、`src/router/modules/coach.ts`（详情路由）、`src/main.ts`（引入样式）、`README.md` / `README.en-US.md`
- 未改：既有页面的业务逻辑、权限、其它 API/store；后端无 schema 变更。

## 6. 验证

环境：preview 8849（构建 `VITE_API_URL=http://127.0.0.1:8080`）、8080 新 jar（PID 34216）、当前库（含新种子）；默认浅色主题。

| 验证 | 结果 |
|---|---|
| JUnit（`mvnw test`） | **29 项**通过：`CoachEnrollmentServiceTest` **5**（新增）+ 原有 24（ClassReportExcelWriter 9 / ClassHistory 7 / OssClientLoad 1 / PermissionCatalog 2 / JwtUtils 4 / PageHelper 1） |
| 新接口冒烟 `scripts/coach-enroll-smoke.mjs` | **24/24**：名单 6 人/前五排序/第 6 位 Student Chen/字段完整（账号、手机号、分组、课时、状态、报名时间）/分组空值/历史课程 3 位 completed/他人排课 403/不存在 404/学生 403/管理员 403/未登录 401/非法 ID 400/教练预约仍 11 条 |
| `scripts/role-web-smoke.mjs` | **42/42**（原 33 + 9 项报名学生）：卡片组件显示前五头像+“…”+6 人；真实鼠标 hover 浮层 5 行（王小明→…→赵大宝，含手机号/分组/课时/状态）；浮层“…”+“还有 1 位学生，点击查看全部”且不含 Student Chen；点击浮层行进入 `/coach/schedules/141/students`；详情 6 张卡、#1~#6、含 Student Chen；字段完整；状态筛选、姓名搜索；返回；教练预约第一页 10 张/共 11 条/待确认 6 位 |
| `scripts/ui-smoke.mjs` | **62/62**（学生/管理端既有页面未受影响） |
| `scripts/ui-mobile-smoke.mjs` | **76/76**（教练排课/预约 390 无溢出；新组件单行 29px 高：2 人 98px / 3 人 112px / 6 人 154px） |
| 手工 UI 实测（无头 Edge） | ① 桌面浅色排课：3 张卡片均挂组件；`已约 6 人` 卡片触发 hover 得 5 行 + 省略行；② 深色 hover 浮层背景 `rgb(16,25,36)` 正常；③ 历史课程（12-26）hover：3 位已完成、无省略、显示“已展示全部报名学生”；④ 点浮层行 → 详情；⑤ 详情筛选“待确认”=6、搜索“王小明”=1、清空恢复 6；⑥ 错误课程 999999 → “无法查看报名学生 / 排课不存在 / 重试 / 返回”；⑦ 390：排课页 `docW=390`、组件不溢出；详情页 `docW=390`、6 张卡片无溢出；⑧ 浅/深切换后组件、浮层、详情均正常；无控制台异常 |
| 构建 | ESLint 0 warning、`pnpm typecheck`、`pnpm run build`（3.72 MB）通过 |

截图：`review/coach-enroll-2026-12-29/`（10 张）：
- `coach-schedules-light.png`（排课卡片 + 报名学生组件）
- `enroll-hover-light.png`（hover 前五 + 省略行 + 查看全部）
- `enroll-hover-dark.png`（深色 hover）
- `enroll-hover-past-light.png`（历史课程 3 位已完成、不省略）
- `enroll-detail-light.png` / `enroll-detail-light-full.png` / `enroll-detail-dark.png`
- `enroll-detail-error.png`（404 错误态）
- `coach-schedules-mobile-390.png` / `enroll-detail-mobile-390.png`

## 7. 取舍 / 已知小项

- 报名学生名单包含 `completed`、不含 `cancelled/rejected/no_confirm`；与“已约 N 人”（仅当前有效）在历史课程上会不同，浮层顶部明确标注“含已完成”，详情页也说明排序/口径。
- 详情页为 `showLink: false` 的隐藏路由：侧边栏“排课管理”在详情页**不会高亮**，面包屑只显示“教练端”；页内“返回排课管理”按钮与标签页“排课管理”可返回。若需高亮可后续加 meta/菜单映射（pure-admin 当前版本无 activePath 支持，本次未改框架代码）。
- 详情页只读，不提供导出/联系学生/批量操作；学生信息展示姓名、账号、手机号、分组、剩余课时、状态、报名/确认/请假时间、预约单号，不含密码等敏感字段。
- 仅教练角色可用；管理员/学生访问 403；未做管理员查看任意课程名单入口。
- `role-web-smoke` / `coach-enroll-smoke` 依赖新种子 `seed-coach-enroll-demo.sql`（连同 `seed-role-web-demo.sql`）；`ui-smoke`/`ui-mobile-smoke` 仍不依赖该名单数据（390 排课/预约结构检查）。
- 若种子在另一数据库重新执行，预约 ID 会随自增变化；冒烟只校验相对顺序与字段，不硬编码新学生预约 ID（测试中的王小明 bookingId 仅作展示校验？`coach-enroll-smoke` 已改为 `>0`，`role-web-smoke` 未硬编码 ID）。
- 由于新种子改变了 coach1 的预约数与 01-04 已约数，旧文档中“coach1 6 条预约 / 01-04 已约 1 人 / role-web-smoke 33/33 / JUnit 24”等为当时快照；最新见本文件与 README 新章节。

## 8. 提交

- `develop`：`5ea576a` feat(web): 教练端查看课程报名学生组件（hover 前五 + 省略号）+ 报名学生详情页
- `master`：`feat(coach-enroll): 报名学生接口/测试/演示数据 + 冒烟/截图/文档`
