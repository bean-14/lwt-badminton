# 2027-01-02 教练课后评语：每节课后给学生写评语（教练撰写 / 学生查看）

## 1. 需求

> “还需要给教练添加一个评语撰写的功能，每节课后可以给学生写评语。”

落地为完整的“教练写 → 学生看”闭环：

- **教练端**新增侧边栏 **「课堂评语」**（`/coach/comments`）：以“已完成课程 · 每位学生”为任务（`booking.status = completed` 的一条预约 = 一节课一位学生），可筛选 **全部 / 待写评语 / 已写评语**、按学生昵称/用户名搜索、查看统计与平均评分；每条任务点 **“写评语”** 或 **“修改评语”** 打开编辑器；已写评语可 **“撤回”**。
- **教练端“预约列表”**（`/coach/bookings`）：已完成预约卡片内直接展示教练评语块（星级、标签、正文、评语时间）与 **“写评语 / 修改评语”** 按钮，复用同一个编辑器。
- **评语编辑器**（`CommentEditorDialog.vue`）：
  - **课堂表现**：1~5 星可选（默认 5 星；可点“不评分”）；
  - **课堂标签**：6 个固定标签多选（技术动作 / 课堂态度 / 课堂专注 / 体能耐力 / 进步明显 / 需加强），最多 5 个；
  - **评语正文**：必填 1~500 字（去首尾空白；字数实时显示；空内容点保存有行内校验，不关闭弹窗、不落库）；
  - **快捷句**：鼓励进步 / 技术要点 / 课后建议，点击追加到正文（可继续编辑，重复句会提示）；
  - 保存 = `PUT /coach/comments`（按 bookingId upsert；首次新建，之后修改）；**撤回** = `DELETE /coach/comments/{bookingId}`（确认框；可重新撰写）；
  - 仅 **已完成**、且属于当前教练的预约可写；未完成 400、非本人 403、不存在 404。
- **学生端**新增侧边栏 **「课堂评语」**（`/student/comments`）：只显示自己的评语；顶部统计（收到评语 / 平均评分 / 评语教练 / 最近评语日期）、按教练筛选胶囊、评语卡片（教练、日期/时间/场地、星级、标签、正文、评语时间）；空状态引导去“上课历史”。
- **学生端“上课历史”**（`/student/history`）：每条已完成记录内嵌“教练评语”块（星级/标签/正文/评语时间 + “查看全部课堂评语”链接）；尚未收到评语时显示“暂未收到”提示。
- **学生端“我的预约”**（`/student/bookings`）：已完成且已写评语的卡片增加 **“查看评语”** 按钮 → 跳转 `/student/comments`（待确认/已确认原有操作不变）。
- 浅色 / 深色主题、1440 / 1920 / 768 / 390 响应式均适配（390 页面与弹窗均在 E2E 中断言）。

## 2. 规则与数据模型

- 新表 `course_comment`（`sql/migration_course_comment.sql`；`sql/schema.sql` 同步）：`id, booking_id(唯一), coach_id, student_id, rating(1~5 可空), content(1~500), tags(逗号分隔), create_time, update_time`。
  - **一条已完成预约（一节课·一位学生）最多一条评语**；同节排课的多位学生各写各的；不修改 booking 表，不影响排课/预约/课时/统计。
  - `rating` 可空；`tags` 可空，后端接受 ≤5 个、每个 ≤12 字、去重保序；前端固定提供 6 个标签选项。
  - `booking_id` 唯一 + upsert：修改不产生重复行；`create_time` 保留首次时间，`update_time` 每次刷新。
  - 服务写入/撤回使用 `@Transactional`；修改用显式 `UpdateWrapper.set(...)`，可把 `rating`/`tags` 清空为 NULL（`updateById` 默认忽略 null 会导致“仅文字评语”仍保留旧评分——本轮实测发现并修复）。
- **作权限 / 状态**：
  - 教练：`coach:comment:manage`；列表仅看自己名下 `completed` 预约；写/改/撤回校验预约归属（403“无权评价该课程/无权撤回该评语”）、状态（400“仅已完成课程可撰写评语”）、存在性（404）。
  - 学生：`student:comment:view`；只返回 `student_id = 当前学生` 且对应预约仍为 `completed` 的评语（兜底过滤脏数据/越权）。
  - 管理员/未登录不可访问教练/学生评语接口（403/401）；不新增管理员管理页/审核。
- **内容校验**（DTO Bean Validation + Service 双重）：`content` 去空白后非空且 ≤500；`rating` 1~5 或空；`tags` ≤5 个、每个 ≤12 字；`bookingId` 必填。`status` 仅 `all|pending|done`（非法 400）。
- **排序**：教练任务列表 **待写优先**，同组按上课日期/开始时间倒序、bookingId 稳定排序；学生评语按上课日期倒序（同日期按开始时间倒序）。
- **撤回**：删除该预订对应评语；幂等（评语不存在也返回 200）；不删除预约/不退款；学生端随即不再显示，历史卡片回到“待写提示”。
- 评语保存/撤回 **不发送通知、不改课时**（当前需求未要求；见取舍）。
- **权限码**：`PermissionCatalog` 新增 `COACH_COMMENT_MANAGE = "coach:comment:manage"`、`STUDENT_COMMENT_VIEW = "student:comment:view"`；`PermissionCatalogTest` 增加断言（教练专属/学生专属/管理员互斥）。

## 3. 后端

### 3.1 新增接口

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/coach/comments/tasks` | `coach:comment:manage` | 教练评语任务（已完成预约）：`status=all/pending/done`、`keyword`（学生昵称/用户名）、`pageNum/pageSize`；待写优先；返回 `PageHelper<CoachCommentTaskVO>`（`bookingId, studentId, studentName, studentUsername, scheduleDate, startTime, endTime, venueId, venueName, comment: CourseCommentVO\|null`） |
| GET | `/coach/comments/summary` | 同上 | `{total, commented, pending, ratedCount, averageRating}`（平均分保留 1 位；无评分 null） |
| PUT | `/coach/comments` | 同上 | 新建/修改评语；body `{bookingId, content, rating?, tags?}` → `CourseCommentVO` |
| DELETE | `/coach/comments/{bookingId}` | 同上 | 撤回评语（幂等） |
| GET | `/student/comments` | `student:comment:view` | 我的评语；`pageNum/pageSize` → `PageHelper<CourseCommentVO>`（含教练/场地/日期/起止时间/评分/标签/正文/时间） |

- `BookingVO` 新增评语字段：`commentId, commentRating, commentContent, commentTags(List<String>), commentTime`；`BookingServiceImpl.buildBookingVOs` 批量补评语（仅已完成且有评语时非空）。因此 `/coach/bookings`、`/student/bookings`、`/student/history` 无需额外请求即可展示评语状态；既有字段不变。
- 新增文件：`CourseComment`（entity）、`CourseCommentDTO`、`CourseCommentVO`、`CoachCommentTaskVO`、`CoachCommentSummaryVO`、`CourseCommentMapper`、`CourseCommentService`；`CoachController` 4 个端点；`StudentController` 1 个端点；`PermissionCatalog`；`BookingVO`/`BookingServiceImpl` 评语补充。
- `CoachCommentTaskVO` 内嵌 `comment.coachName` 由任务列表一并加载教练用户（本轮实测初版漏加载导致 coachName=null，已修复并在 API 冒烟断言）。
- 无新表以外的 schema 改动；不改既有接口语义。

### 3.2 单元测试

新增 `CourseCommentServiceTest` **14 项**（Mockito，不连库）：新建（trim/rating/tags 去重/名称/时区无关）、修改（同 id、保持 createTime、更新时间更新）、仅已完成可写 400、非本人 403、不存在 404、内容/评分/标签校验、任务列表待写优先/全部/待写/已写/关键词/分页/非法 status、汇总统计（平均 4.3/4.5/无评分 null）、学生端只返回自己的已完成评语与课程字段、撤回归属 403/404/幂等、标签拆分工具。
**JUnit 合计 51 项**（原 37 + 14；`PermissionCatalog` 断言在既有 2 项内）。

## 4. 前端

- **路由/菜单**：教练端 `课堂评语`（`/coach/comments`，`CoachComments`）；学生端 `课堂评语`（`/student/comments`，`StudentComments`）。`src/router/modules/coach.ts` / `student.ts`。
- **类型/API**：`types.ts`：`BookingVO` 评语字段；`CourseComment`、`CoachCommentTask`、`CoachCommentSummary`；`coach.ts`：`getCommentTasksApi / getCommentSummaryApi / saveCourseCommentApi / deleteCourseCommentApi`；`student.ts`：`getStudentCommentsApi`。
- **新页面**：
  - `src/views/coach/comments/index.vue`：hero 统计 + 标签页（带计数）+ 搜索/刷新 + 评语任务卡（待写/已写、星级、标签、正文、时间、写/修改/撤回）+ 分页；空状态区分“全部/待写/已写/搜索”；用 `getFallbackPageNum(currentPage, listLength, total, pageSize)` 处理撤回后当前页为空回退。
  - `src/views/coach/comments/components/CommentEditorDialog.vue`：上面的编辑器（`.comment-dialog`；`data-v` scoped 样式 + `coach-comment.scss` 全局对话框宽度/移动端滚动）；空内容校验 `.comment-error`；保存 emit `saved`。
  - `src/views/student/comments/index.vue`：hero 统计（收到评语/平均评分/评语教练/最近日期）+ 教练胶囊筛选 + 评语卡（星级/标签/引用正文/教练/时间）+ 分页；用 `fetchAllPages` 拉全后本地统计/筛选；空状态含“去上课历史”。
- **既有页面接入**：
  - `coach/bookings/index.vue`：已完成卡片内嵌 `.cb-comment`（已写：星级/标签/正文/时间；待写：提示）；`cb-actions` 对 completed 显示“写评语/修改评语”（`hasPerms("coach:comment:manage")`）；复用 `CommentEditorDialog`，保存后刷新列表；保留原待确认/请假/其他状态行为。
  - `student/history/index.vue`：在 `.record-main` 内嵌 `.record-comment`（已写）+ 未写提示；链接到 `/student/comments`；`formatDateTime`。
  - `student/bookings/index.vue`：completed 且 `commentId` 的卡片显示“查看评语”→ `/student/comments`。
- **样式/主题**：新页面使用 `--ai-*` token（浅/深双主题）；修复深色下星级 `.is-on` 被 `html.dark` 覆盖为灰色的问题（5 处显式 `html.dark ... .is-on/.is-active` 金色）；`src/style/coach-comment.scss` 处理 `.el-dialog.comment-dialog` 宽度/移动端；`adaptive.scss` 纳入 `coach-comments`（≥1600 → 1320）与 `student-comments`（1240）居中规则；`main.ts` 引入新样式。
- **构建**：产物 3.81 MB（新增页面/组件）；ESLint 0 warning、typecheck 通过。

## 5. 演示数据与日期续期（2027-01-02）

当前日期已到 **2027-01-02 14:xx**，距上次续期 2 天，出现两处漂移，已写入 `sql/seed-role-web-refresh-2027-01-02.sql`（幂等；应用前备份 `%TEMP%\lwt-booking-before-comment-seed.sql`；时段续期前另备份 `%TEMP%\lwt-booking-before-slot-refresh.sql`）：

1. **student1 已确认预约续期**：booking 81（黄教练 · 演示馆 · 09:00–11:00）由 2026-12-31 改期到 **2027-01-07**，保持 `confirmed`（不进入 completed；若后端过期任务已先改为 completed，也会恢复为 confirmed）→ completed 仍 64、student1 仍 5 条预约（2027-01-05 pending + 2027-01-07 confirmed + 3 completed：12-27 / 12-21 / 12-15）。
2. **补齐可预约时段**：新增 2027-01-07 / 01-08 / 01-09 / 01-10 09:00–11:00 演示馆·黄教练 4 个启用排课（01-07 供 booking 81）→ 学生可预约 **9 个**（黄教练 **5 个**：01-05/07/08/09/10；今天 14:00–16:00 林教练仍可约；16:00 后为 8 个，仍 ≥8）；`coach_schedule` 128 → **132**。
3. **时段班课演示续期**：原 3 个时段在 2027-01-02 14:00 后均已 SETTLED、student1 报名 VOIDED；将 3 个时段移到下一个同星期几的未来日期并重置 OPEN/截止时间，student1 报名恢复 REGISTERED（待结算）：
   - 跨年进阶班 → 2027-01-07（周四）19:00–21:00；周末进阶班 → 2027-01-09（周六）09:00–11:00；周日体验班 → 2027-01-10（周日）14:00–16:00；`time_slot_template_day` 同步；
   - `slot_class` 当前为空（原时段未成班/已作废）；role-web-smoke 的“3 个开放时段 / 1 条已报名待结算”恢复通过。
4. **评语演示数据** `sql/seed-course-comment-demo.sql`（初始 **5 条**，幂等，已有则不覆盖）：
   - coach1（5 个已完成课次）：booking 57 王小明（5★ 技术动作/进步明显/课堂专注）、56 刘小芳（4★ 体能耐力/课堂态度/需加强）、29 孙三宝（4★ 技术动作/课堂态度）→ 已写 3；booking 55 郑小天（12-26）、28 郑小天（10-18）→ 待写 2；
   - student1（3 个已完成课次）：booking 73 林教练（5★ 技术动作/体能耐力/进步明显）、76 测试教练（4★ 课堂态度/技术动作）→ 已写 2；booking 75 黄教练（12-21）初始留白，供 E2E 由 **黄教练（coach4）** 通过 UI 写评语，写后学生端 3 条。
   - **E2E 后的最终演示状态**：共 **6 条评语**（coach1 3 条 + student1 3 条）；coach1 统计 5/3/2、平均 4.3；coach4（黄教练）28 个已完成 / 已写 1（booking 75）/ 待写 27、平均 5.0（刚写的那条）；student1 课堂评语 **3 条**（林教练 12-27 5★、黄教练 12-21 5★、测试教练 12-15 4★）平均 4.7、评语教练 3；student1 上课历史 3 条全部内嵌评语；我的预约 5 条（3 条 completed 均“查看评语”）。
   - 测试用的 booking 55（coach1）评语由 E2E 开始/结束撤回恢复待写；booking 75 的评语保留为最终演示；E2E 可重复执行（开始会重置 55/75 并重新写入 75）。

**当前库核对**：completed **64** / pending **7** / confirmed **1**；总预约 72；`coach_schedule` **132**；`course_comment` **6**；`slot_class` 0；`time_slot` 3 个 OPEN；`slot_signup` 1 条 REGISTERED；student1 可预约 9、黄教练 5、我的预约 5；coach1 排课 3、预约 11。

备份：`%TEMP%\lwt-booking-before-comment-seed.sql`（本轮改动前完整库）、`lwt-booking-before-slot-refresh.sql`（时段续期前）；此前备份保留。

## 6. 验证

环境：后端 8081（新 jar，含评语接口；避免占用 8080）、preview 8848（`VITE_API_URL=http://127.0.0.1:8081`）、1440×1000 默认浅色、Edge 无头；最终数据即 §5。

| 验证 | 结果 |
|---|---|
| JUnit（`mvnw test`） | **51 项**通过：新增 `CourseCommentServiceTest` **14**；原 37（含 PermissionCatalog 2，增加评语权限断言） |
| `scripts/course-comment-smoke.mjs`（API） | **46/46**：任务列表全部/待写/已写/关键词/分页/非法 status；summary 5/3/2/4.3；新建（trim/5★/3 标签/coachName/ venueName）→ 4/1、4.5；修改同 id（4★/两标签、createTime 不变、updateTime 更新、不重复）；仅文字评语（rating=null、tags=[]、旧评分清空）→ ratedCount=3/avg 4.3；参数校验（空/超 500/rating 0/6/标签 6 个/标签 13 字/缺 bookingId）400；未完成 400；非本人 403；不存在 404；学生/教练/管理员/未登录互斥；撤回 403/404/幂等/恢复 5/3/2；预约列表评语字段；学生端只返回自己（测试前后数量一致）；coach1 11 / student1 5 / completed 64 不变 |
| `scripts/coach-comment-ui-smoke.mjs`（UI E2E） | **37/37**：coach1 课堂评语页（统计/标签页/搜索/待写优先）；390 页面与弹窗；空内容校验；快捷句追加；4★+两标签；保存→已写（4/1、4.3）；修改回填与更新；撤回（再想想/确认撤回→回待写 5/3/2）；预约列表内嵌评语 + 共用编辑器；coach4 搜索 Student Zhang → booking 75 写评语（28/1/27、5.0）；student1 3 条评语（4.7、3 教练、顺序 73/75/76、教练筛选）；深色主题；上课历史 3 条内嵌评语+链接；我的预约 3 个“查看评语”；390 学生页；控制台 0 报错；最终 API 核对（coach1 5/3/2、coach4 28/1/27、student1 3 条、预约 5） |
| `scripts/role-web-smoke.mjs` | **53/53**（原 48 + 新增：学生课堂评语页 2 项、教练课堂评语页/弹窗/取消不写库 3 项；更新“已完成预约卡片”断言为内嵌评语块 + 写/修改按钮；时段班课/学生预约/可预约/历史断言在续期后通过） |
| `scripts/ui-adaptive-smoke.mjs` | **22/22**（+教练课堂评语 1920 宽 1320 居中、学生课堂评语 1920 宽 1240 居中） |
| `scripts/ui-smoke.mjs` | **62/62** |
| `scripts/ui-mobile-smoke.mjs` | **82/82**（+coach1/student1 课堂评语页各 3 项：正常渲染/无横向溢出/无表格挤压；390 页面 `docW=390`） |
| 构建 | ESLint 0 warning、`pnpm typecheck`、`pnpm run build`（3.81 MB）通过 |
| 手工/截图 | 15 张（见下）：浅/深主题、弹窗默认/填写/移动端、coach4 写入后、学生评语页/教练筛选/深色/移动端、上课历史内嵌；无控制台异常 |

截图 `review/coach-comment-2027-01-02/`（15 张）：

- `coach-comments-light.png`（coach1 课堂评语页：5/3/2/4.3、待写优先）
- `coach-comment-dialog-light.png`（撰写弹窗默认态）、`coach-comment-dialog-filled-light.png`（快捷句/标签/4★/正文）
- `coach-comments-after-save-light.png`（写入后 5/4/1、4.3）
- `coach4-comment-done-light.png`（黄教练为 Student Zhang 写完后的搜索视图）
- `coach-bookings-comment-light.png`（预约列表已完成卡片：评语块 + 写/修改按钮）
- `coach-comments-dark.png`、`coach-comment-dialog-dark.png`（深色）
- `coach-comments-mobile-390.png`、`coach-comment-dialog-mobile-390.png`
- `student-comments-light.png`（3 条、4.7、3 教练）、`student-comments-coach-filter-light.png`、`student-comments-dark.png`、`student-comments-mobile-390.png`
- `student-history-comment-light.png`（上课历史 3 条内嵌评语）

> 备注：E2E 首次运行时误把 coach4 的第一条待写任务（booking 58）当作 booking 75 写入了一条 `【黄教练评语】…` 测试评语（因为黄教练有 28 个已完成课次，75 不在第一页）；已通过 API 撤回（id 11 删除）并把脚本改为**搜索 Student Zhang** 精确定位 booking 75；coach4 初始统计为 28/0/28（不是 1/0/1），最终 28/1/27。当前库无该残留。

## 7. 取舍 / 已知小项

- 评语只针对 `completed` 预约；`confirmed` 未到课、`leave_pending`、`pending` 等不可写；当前没有“课后自动提醒写评语”“待写数量角标/通知”。
- 一处预约一条评语（可反复修改）；不支持同一节课多条/追加回复、不设草稿；撤回即删除（幂等），学生端不显示已撤回内容。
- 评分可选、0 条评分时平均分显示“—”；标签前端固定 6 个（后端接受自定义 ≤12 字、≤5 个，便于后续扩展）。
- 学生端只读：不能回复/点赞评语；管理员不参与评语管理/审核；评语保存/撤回不推送通知、不影响课时/统计。
- 标签存逗号分隔字符串（非独立表）；不涉及复杂检索（学生/教练/关键词/状态/分页足够当前规模；任务列表与上课历史一样为内存筛选分页）。
- 黄教练有 28 个已完成课次但种子只给 student1 的 1 条待写演示；其余 27 条为待写（白白）。E2E 通过搜索精确定位 booking 75；实际使用时可用待写标签/搜索定位。
- 演示种子仍为固定日期；跨天/过报名截止后会再次漂移（本轮已续期 booking 81、新增 4 个排课、3 个时段班课与报名），后续按同样思路续期即可。

## 8. 提交

- `develop`：`f514f62` feat(web): 教练课后评语（课堂评语页/评语编辑器/预约列表接入）+ 学生课堂评语/历史/我的预约展示
- `master`：`88f75e3` feat(coach-comment): 课后评语接口/表/单测/冒烟/UI E2E/截图/文档 + 2027-01-02 演示续期
