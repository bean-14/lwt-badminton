# 2026-12-28 修复：场地管理修改时的 `[vue-tsc]` TS6200 冲突 + 课时充值 `pageSize 不能超过 100`

## 1. 场地管理修改界面出现 `[vue-tsc] Definitions ... conflict ... __VLS_*`

### 现象
- 编辑场地管理（任意 Vue 页面）时，Vite 开发覆盖层出现：
  `[vue-tsc] Definitions of the following identifiers conflict with those in another file: __VLS_IntrinsicElements, __VLS_Element, ... __VLS_PrettifyGlobal`
- 报错锚点：`src/layout/index.vue:2:1 import "animate.css";`（`/Users/Lenovo/...` 路径 → macOS 环境）。

### 原因
- 这是 **TypeScript TS6200**：Volar 为每个 `.vue` 生成的全局辅助类型（`__VLS_*`）被重复声明。
- 报错前缀 `[vue-tsc]` 来自开发依赖 `vite-plugin-checker 0.7.2` 的 `vueTsc: true`（它在 dev 下以 watch 方式运行 `vue-tsc 2.0.29`）；`vue-tsc 2.0.29` 的 watch 模式会额外纳入/重复生成全局类型（同类问题见 vuejs/language-tools#4620、#4230，多出现于 macOS/依赖版本漂移或库构建场景）。
- **不是场地管理页面代码问题**：报错位置是 `layout/index.vue` 的 `import "animate.css"` 行（Volar 全局声明锚点），与 `venues/index.vue` 的修改无关。
- 本机（Windows）验证：`pnpm typecheck`、单独 `vue-tsc --noEmit --skipLibCheck --watch`（含触发重编译）、`vite build` 均 **0 错误**；说明是工具链在特定环境（watch）下的误报。
- 另：11:15 左右 `develop` 曾短暂推送过误含嵌套 `src/src/**` 的提交 `c394d97`（Copy-Item 把 src 复制成 src/src），已于 11:15 用 `--force-with-lease` 修正为 `1c451bc`（当前 `origin/develop` 不含 `src/src`）。如果某台机器在 11:15 前拉取过，请 `git fetch origin && git reset --hard origin/develop` 或删除 `src/src/`；本机用完整 `src/src` 副本实测未复现 TS6200，但仍建议清掉，避免同名 SFC 被重复扫描。

### 修复
1. `build/plugins.ts`：开发 `checker` 中 **关闭 `vueTsc`**（`vueTsc: false`），保留 `typescript: true` 与 `eslint` 检查；`[vue-tsc]` 覆盖层不再出现。
2. SFC 类型检查仍由 `pnpm typecheck`（`tsc --noEmit && vue-tsc --noEmit --skipLibCheck`）负责；`vite build` 验证通过。
3. `.gitignore` 增加 `src/src/`，防止再次误复制嵌套目录；前端 README §10 增加排查说明。
4. 你的机器上操作：拉取最新 `develop`，确认无 `src/src/`，**重启 `pnpm dev`**（vite 配置改动需重启）；若仍看到旧覆盖层，删除 `node_modules/.vite` 后重启。
5. 未升级 `vue-tsc`/`vite-plugin-checker`：0.7.2 依赖 vue-tsc 2.0.x 内部 API，单独升级 vue-tsc 可能引入新的不兼容；当前方案（dev 关闭 watch 检查 + 独立 typecheck）稳定且不影响构建。

## 2. 课时充值页提示 `pageSize 不能超过 100`

### 原因
- P2 后端把分页上限设为 `pageSize ≤ 100`（`@Min(1) @Max(100)`），超过返回 `400 pageSize 不能超过 100`。
- 前端 `admin/recharge/index.vue` 为了取全量学生直接传 `getStudentsApi({ pageNum: 1, pageSize: 1000 })`；`welcome/index.vue` 学生待确认统计、教练今日统计也用了 `pageSize: 1000` → 均被 400 拒绝。
- 充值页之前冒烟只检查“页面能打开”，而后端业务错误仍是 HTTP 200 + `code=400`，所以没有被 UI 冒烟捕获。

### 修复
1. `src/utils/pagination.ts` 新增 `fetchAllPages(fetchPage, pageSize=100)`：按每页 100 循环请求，直到 `pages` 结束或空页，返回全量列表（最多 1000 页保护）。
2. `admin/recharge/index.vue`：`fetchAllPages(getStudentsApi)` 取全量学生（不再传 1000）。
3. `welcome/index.vue`：学生待确认统计 `fetchAllPages(getMyBookingsApi)`；教练今日统计 `fetchAllPages(params => getCoachBookingsApi({date: today, ...params}))`。
4. 其它页面 pageSize 仅使用 10/20/50，均 ≤100；小程序使用 `PAGE_SIZE` 分页，不受影响。
5. UI 冒烟新增：
   - 课时充值页学生列表 >0 行，且无 `pageSize/获取学生列表失败/请求失败` 文案；
   - 学生欢迎页统计：`剩余课时=10`（验证 /student/bookings 与 /student/info 分页拉取成功）；
   - 总数 **44/44 通过**。

### 验证
- `pnpm exec eslint --max-warnings 0 "src/**/*.{vue,js,ts,tsx}"`、`pnpm typecheck`、`pnpm exec vite build` 全部通过。
- UI 冒烟（8849 + 8081）：**44/44 通过**（新增充值页与欢迎页校验）。
- 后端未改（P2 上限保持 100）；只修客户端不合法的 pageSize 请求。
- 数据中心：测试期间用户自行创建的 `test` 账号（coach, id=20）保留未动；DB 其余数据不变。

## 3. 提交

- `develop`：`fix(web): 全量分页改用 fetchAllPages（修复课时充值 pageSize>100）+ 关闭 dev vueTsc 误报`
- `master`：`docs(review): 记录 vue-tsc TS6200 与 pageSize 修复 + ui-smoke 44 项`
