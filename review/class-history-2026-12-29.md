# 2026-12-29 管理端“上课历史”：按班课排列 + 按学生/教练搜索

> **傍晚追加演示数据**：已应用 `sql/seed-history-demo.sql`（+18 班课 / +52 completed / +18 排课）；随后又应用 `sql/seed-role-web-demo.sql`（+3 班课 / +5 completed）用于学生端历史演示 → 当前库最终为 **64 条 completed / 24 个班课**（原 7 条 / 3 个班课保留）。`scripts/history-smoke.mjs` 数据无关 **37/37**；UI **62/62**、移动 **76/76**、角色页面 **33/33**、JUnit 24 通过；管理端截图已按最终数据重拍（24 个班课、第一页 10 张卡；王小明命中 9 个、黄教练命中 8 个）。详见 `review/test-data-2026-12-29.md`、`review/role-web-2026-12-29.md`。

## 1. 用户需求与理解

> “在管理端加上一个直接看上课历史的功能，按班课排列并且可以按学生或教练搜索”

实现为管理端独立菜单/页面 **`上课历史`**（`/admin/class-history`），不需导出 Excel 即可直接浏览历史已上课记录：

- **按班课排列**：把同一 `schedule_date + start_time + end_time + venue_id + coach_id` 的已上课（`completed`）预约合并成一个“班课”卡片；
  - 同一班课的多名学生只显示为一张卡片（例如 09-06 黄教练的 4 名学生合为 1 个班课），卡片内展示完整学生名单、教练、日期、星期、时间段、时长、场地与位置；
  - 班课按日期倒序、开始时间倒序（最新在前）；
  - 分页以“班课”为单位（`total` = 班课数，不是预约条数）。
- **按学生或教练搜索**：
  - 一个关键词输入框，匹配学生或教练的 **昵称 / 用户名**（包含匹配、不区分大小写、忽略首尾空格）；
  - “范围”可选：**全部（学生或教练）/ 仅学生 / 仅教练**；`searchType=all|student|coach`；
  - 命中后始终展示**整班完整名单**（方便看到同班其他学生/教练），仅给命中的学生/教练加绿色高亮与“匹配教练”标签；
  - 卡片上的学生/教练名字也可点击，直接按该学生/教练发起搜索（快捷入口）；
  - 支持可选“上课日期”范围筛选；可与关键词/范围叠加；查询/重置/回车/清空输入自动查询。
- 口径：**只看 `completed` 已上课记录**，与看板、导出、学生端上课历史一致；不含 pending/confirmed/cancelled 等全部预约流水。
- 权限：管理端页面（路由 `roles: ["admin"]`）；接口 `GET /admin/class-history` 复用 `admin:dashboard:view` 只读权限（`@RequireRole("admin")` + `@RequirePermission`），未新增权限码。

### 关于“班课”的取舍

当前 `booking` 没有班级外键；本功能把“同一日期、同一时间段、同场地、同教练的 completed 预约”视为同一个班课（自然班课/场次）。时段班课的 `slot_class` 数据也按相同字段落库，因此同样能被归到对应班课；但本页暂不显示 `time_slot_template` 的班课标题/分组名。如果希望“成班分配”的班课直接以模板名称/分组名展示，可再按 `(schedule_date,start_time,end_time,venue_id,coach_id)` 关联 `slot_class` 扩展。

## 2. 页面（前端）

- 菜单：管理端 → **上课历史**（位于“数据看板”之后、“场地管理”之前）；路由 `/admin/class-history`，页面名 `AdminClassHistory`。
- 筛选栏（`el-card` + `el-form :inline`，移动端自动堆叠）：
  - 搜索：`输入框` 学生或教练姓名 / 用户名（`clearable`、最多 50 字、回车查询、清空自动查询）；
  - 范围：`el-select` 全部（学生或教练）/ 仅学生 / 仅教练；
  - 上课日期：`el-date-picker` daterange（`YYYY-MM-DD`，可清空）；
  - 按钮：查询（loading）、重置。
- 结果卡片：
  - 头部：**上课历史** + “按班课排列 · 仅已上课（completed）· 最新在前” + 右侧 `共 N 个班课`；
  - 有搜索关键词时显示结果摘要：`当前搜索：按学生/教练/学生或教练 · “xxx”`、`命中 N 个班课`、`清除筛选`；
  - 每个班课一张卡：日期 + 星期标签、时间段 + 时长（分钟）、场地 + 位置、`N 人班` 标签；教练行（名字、@用户名、匹配教练标签）；学生行（整班学生胶囊，名字 + @用户名，命中高亮）；
  - 空状态：无关键词/日期 → “暂无已上课记录”；有关键词 → “没有找到与“xxx”匹配的上课记录”；有日期 → “所选日期范围内暂无已上课记录”；
  - 分页：`total, sizes, prev, pager, next, jumper`（10/20/50），移动端沿用现有分页适配。
- 视觉：卡片式列表（非宽表），移动端天然不横向溢出；360/390 实测 `docW=vw`、卡片不超屏；学生/教练胶囊自动换行。
- 截图：`review/class-history-2026-12-29/`：`history-default-desktop.png`、`history-search-student-desktop.png`、`history-search-coach-desktop.png`、`history-default-mobile-390.png`、`history-default-mobile-360.png`。

## 3. 后端

### 3.1 接口：`GET /admin/class-history`

`@RequireRole("admin")` + `@RequirePermission("admin:dashboard:view")`

| 参数 | 说明 |
|---|---|
| keyword | 可选，学生/教练昵称或用户名（包含、忽略大小写、trim；`@Size(max=50)`） |
| searchType | 可选，`all`（默认，学生或教练）/ `student`（仅学生）/ `coach`（仅教练）；非法 → 400 `searchType 只能为 all、student、coach` |
| startDate / endDate | 可选，`yyyy-MM-dd`，按 `booking.schedule_date`；`startDate > endDate` → 400 `开始日期不能晚于结束日期` |
| pageNum | 默认 1；`@Min(1)`，否则 400 |
| pageSize | 默认 10；`@Min(1)`、`@Max(100)`，否则 400 |

返回 `Result<PageHelper<ClassHistoryVO>>`：
```json
{
  "code": 200,
  "data": {
    "pageNum": 1, "pageSize": 10, "total": 3, "pages": 1,
    "list": [
      {
        "classKey": "2026-09-06|01:00|03:00|1|7",
        "scheduleDate": "2026-09-06", "weekday": "周日",
        "startTime": "01:00", "endTime": "03:00", "timeRange": "01:00-03:00",
        "venueId": 1, "venueName": "演示馆", "venueLocation": "演示地址",
        "coachId": 7, "coachName": "黄教练", "coachUsername": "coach4",
        "studentCount": 4, "durationMinutes": 120,
        "matchedStudentCount": 1, "coachMatched": false,
        "students": [
          { "studentId": 9, "studentName": "王小明", "username": "student3", "matched": true },
          { "studentId": 10, "studentName": "李小红", "username": "student4", "matched": false }
        ]
      }
    ]
  }
}
```
- `weekday`：周一~周日；`timeRange`：`HH:mm-HH:mm`（缺时间时单边或 `—`）；`durationMinutes` 按 `start_time~end_time` 计算，负数/缺失为 0；
- `matchedStudentCount` / `coachMatched` / 每个学生的 `matched`：当前关键词的命中标记（未搜索/未命中为 0/false）；
- `students` 永远是该班课完整名单（按预约 ID 顺序去重）；`studentCount` = 名单人数；
- `PageHelper.pages` 由 `total` 与 `pageSize` 计算（如 total=3、pageSize=10 → pages=1；pageSize=1 → pages=3）。

### 3.2 实现

- `AdminClassHistoryController`（新）：参数校验 + 权限；`ClassHistoryService.list`。
- `ClassHistoryService`（新）：
  1. 查询 `booking.status='completed'`，可叠加 `schedule_date` 范围；按 `schedule_date DESC, start_time DESC, id ASC`；
  2. 批量取 `sys_user`（学生/教练）与 `venue`，避免 N+1；
  3. 按 `scheduleDate|startTime|endTime|venueId|coachId` 分组为班课，完整保留学生名单；
  4. 班课按日期/开始时间/结束时间倒序（再按场地/教练兜底）；
  5. 关键词过滤（`all/student/coach` 范围）在班课级别判断并写入命中标记；
  6. 对班课列表分页（`from=(pageNum-1)*pageSize`，含越界保护）。
- DTO：`lwt-pojo/.../vo/ClassHistoryVO.java`、`ClassHistoryStudentVO.java`。
- 无数据库 schema 变更、无新增依赖。

## 4. 验证

环境：`master` 本次提交（`mvn clean package`；JUnit 24）、`develop` 本次提交；后端 8081/8080、前端 preview 8849；当前 DB 最终 **64 条 completed / 24 个班课**（追加演示数据后；追加前 7 条 / 3 个班课）。

| 验证 | 结果 |
|---|---|
| JUnit **24 项** | 通过；新增 `ClassHistoryServiceTest` **7 项**：按班课分组 + 完整名单/排序/时长、学生搜索保留整班+命中标记、教练搜索/范围/用户名大小写、按班课分页/越界、日期范围、非法 searchType/日期范围、空结果 |
| `scripts/history-smoke.mjs` | **PASS=37 FAIL=0**（数据无关，追加前后均通过）：班课键/去重/字段/完整名单/倒序；分页按班课与越界；动态取首张卡学生“王小明”→命中 9 个班课且目标班课仍 4 人整班、仅 1 人 matched；动态取首卡教练“黄教练”→7 个班课且 coachMatched=true；student/coach 范围不误命中；用户名大小写；日期范围/组合；空结果；400（searchType/日期/pageNum/pageSize/keyword 长度）；403/401 |
| UI 冒烟 `scripts/ui-smoke.mjs` | **62/62**（含角色页面加入后的学生时段班课 2 项）：上课历史 6 项（数据无关）——总数≥3、当前页 10 条/页、日期倒序、每班含完整名单；首卡含日期/星期/时间/时长/场地/教练/学生；按首卡学生（王小明）搜索命中 9 个班课、首班仍 4 人完整名单且高亮；按首卡教练（黄教练）搜索命中 8 个班课且教练高亮；重置恢复；无异常 |
| 移动冒烟 `scripts/ui-mobile-smoke.mjs` | **76/76**：`#/admin/class-history` 页面正常渲染、无整页横向溢出、当前页 10 张卡片均不超屏、筛选控件不超屏、卡片有学生胶囊；390 下 `docW=390`；360 审计 `docW=360` |
| 截图 | 桌面 1440：默认（24 个班课/第一页 10 张）/学生搜索（9 个班课）/教练搜索（8 个班课）；移动 390、360 默认；已用最终数据重拍，见 `review/class-history-2026-12-29/` |
| 构建 | 后端 `mvn clean package`；前端 ESLint 0 warning、`pnpm typecheck`、`pnpm run build`（默认 `/api` 与 `VITE_API_URL=8081`）通过 |
| CI | 推送后 `backend-ci`（JUnit 24）与 `web-ci`；结果见 GitHub Actions |

## 5. 变更文件

后端 / master：
- 新增：`lwt-pojo/.../vo/ClassHistoryVO.java`、`ClassHistoryStudentVO.java`；`lwt-server/.../controller/AdminClassHistoryController.java`；`lwt-server/.../service/ClassHistoryService.java`；`lwt-server/src/test/.../service/ClassHistoryServiceTest.java`
- 新增脚本：`scripts/history-smoke.mjs`（37 项，数据无关）
- 修改：`scripts/ui-smoke.mjs`（60）、`scripts/ui-mobile-smoke.mjs`（73）
- 文档/样例：`API.md`（§4.10、速查表、变更 28）；`README.md`；`TODO.md`；`review/class-history-2026-12-29.md` + 5 张截图；`review/export-2026-12-29.md`、`review/trend-2026-12-29.md` 计数同步

前端 / develop：
- `src/api/admin.ts`（`ClassHistorySearchType/ClassHistoryStudent/ClassHistoryItem/getClassHistoryApi`）
- `src/router/modules/admin.ts`（`/admin/class-history` 路由 + 菜单）
- `src/views/admin/class-history/index.vue`（新页面）
- `README.md`（新增 §4.4 + 已知限制/排查）、`README.en-US.md`

## 6. 取舍 / 未做

- “班课”是**按预约自然合并**的场次，不是 `slot_class` 实体；暂不显示成班模板名称/学员分组；如需要按 `slot_class` 班课名称展示可扩展。
- 只统计 `completed`；未把 pending/confirmed/cancelled/leave 等状态放进此页（管理端尚无全量预约流水页）。
- 学生搜索命中时**展示整班名单**（不是只列命中学生）；命中项高亮。若希望“只显示命中的学生行”，可改为过滤学生名单。
- 搜索匹配字段：昵称 + 用户名；未匹配手机号；不含拼音/模糊纠错。
- 分页按班课，不按学生人次；`PageHelper` 只返回分页数据，没有额外的全量总人次/总时长汇总（头部显示班课数）。
- 数据加载：先查询 completed 预约再在内存分组/过滤/分页（当前数据量小；大数据量可改 SQL 分组 + 班课分页）；未做索引迁移（现有 `idx_status_date` 可用）。

## 7. 提交

- `develop`：`2182773` feat(web): 管理端新增“上课历史”页面——按班课排列 + 按学生/教练搜索
- `master`：本次提交（`feat(history): 管理端上课历史 API（按班课聚合 + 学生/教练搜索）与页面/测试`）
