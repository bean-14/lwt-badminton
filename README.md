# 羽毛球课程预约 - 微信小程序

羽毛球课程预约系统的微信小程序前端（原生微信小程序，`app.json` 中启用 `glass-easel`）。

## 目录结构

```
lwt-badminton-wechat/
├── pages/
│   ├── login/          # 登录（冷启动校验登录态并恢复）
│   ├── register/       # 注册（可选“学生 / 教练”，不提供管理员）
│   ├── index/          # 学生端：预约 / 我的预约 / 通知 / 我的（Tab 内置）
│   ├── history/        # 学生上课历史
│   ├── coach/          # 教练端：排课 / 预约 / 通知 / 我的（Tab 内置）
│   └── admin/          # 管理端：看板 / 场地 / 用户 / 统计 / 通知 / 我的
├── utils/
│   ├── config.js       # BASE_URL、分页默认 pageSize（唯一后端地址配置处）
│   ├── request.js      # HTTP 封装：统一 401/1004/1005 处理、分页 requestPage、错误码中文化
│   ├── websocket.js    # WebSocket/STOMP：重连退避、心跳、管理员频道、通知分发、在线状态上报
│   ├── session.js      # 会话：resetSession、登出、强制回登录、角色守卫与首页映射
│   └── util.js         # 通知时间格式化、通知归一化、日期/时长解析
├── app.js / app.json / app.wxss
├── images/tab/         # 底部导航栏图标
└── README.md
```

> 旧调试页 `pages/logs` 与旧工具 `formatTime` 已删除（未注册、无引用）；通知不再维护本地缓存，列表以服务端 `GET /notifications/page` 为准，未读数以 `GET /notifications/unread-count` 为准。

## 开发

用微信开发者工具打开本目录（`lwt-badminton-wechat`）。

### 后端地址 / 环境配置

**所有环境的后端地址只在 `utils/config.js` 中维护**（`request.js` 与 `websocket.js` 均引用它，页面里不再硬编码地址）：

```js
// utils/config.js
const BASE_URL = 'http://172.22.149.103:8080'
```

- **当前值（2026-12-28）**：`http://172.22.149.103:8080` 是当前电脑以太网（SCAUNET）的局域网 IP；**换网络/IP 后需用 `ipconfig` 查新 IP 同步修改**（此前 `172.20.10.9` 是旧热点地址，已不可达，会导致 `ERR_CONNECTION_TIMED_OUT`）。
- **开发者工具（与后端同机）**：可继续用该局域网 IP，也可改回 `http://localhost:8080`；需在「详情 → 本地设置」勾选「不校验合法域名、web-view（业务域名）、TLS 版本以及 HTTPS 证书」（`project.private.config.json` 已设 `urlCheck: false`，换机器/丢失该文件时手动勾选）。
- **真机调试**：`BASE_URL` 填电脑局域网 IP，手机与电脑同一 Wi-Fi，并勾选上面的「不校验合法域名」。
- **排查连接超时**：先用电脑浏览器/`Test-NetConnection` 访问 `http://<BASE_URL>/auth/login` 或 `Test-NetConnection <电脑IP> -Port 8080`；8080 后端必须正在运行，Windows 防火墙放行 TCP 8080（本机已有规则 `LWT backend 8080`，Domain/Private/Public 均允许）；手机与电脑必须处于同一网络（当前 SCAUNET 为 172.22.x；如连手机热点，IP 会变成 172.20.10.x，需要重新查 IP 并改 `BASE_URL`）。
- **体验版 / 正式版**：`BASE_URL` 改为已备案、已在小程序后台配置为 **request 合法域名** 的 `https://` 地址；WebSocket 地址由 `BASE_URL` 自动推导（`http → ws`、`https → wss`），同一域名需同时配置为 **socket 合法域名**。`http/ws + IP` 仅用于本地调试，不能用于发布。

> 微信订阅消息 / 真实 AppID 对接暂未实现：通知通过 WebSocket + 站内通知落库，小程序端不调用 `wx.requestSubscribeMessage`。`project.config.json` 中的 AppID 与线上域名需按实际环境替换。

### 登录态与退出

- 冷启动入口为登录页：若本地有 `token + userType`，登录页先请求 `GET /auth/info` 校验，成功按角色 `reLaunch` 到学生 / 教练 / 管理员首页；失败则 `resetSession()` 清会话留在登录页。
- 业务页 `onLoad` 做角色守卫（缺 token 回登录页；角色不符 `reLaunch` 到自己的首页）；`onShow` 调 `ws.ensureConnected()`，`app.js` 的 `onShow` 在从后台回前台且 WS 断开时兜底重连。
- 任意请求收到业务码 `401` / `1004` / `1005` 或 HTTP `401`：`resetSession()`（清 `token/userId/userType/userInfo` 与历史 `notifications` 键 + 断 WS 并重置 state/timers/subscriptions），并加锁防抖 `reLaunch` 到登录页；并发失效只跳一次。
- 退出登录：`POST /user/offline`（失败忽略）→ `POST /auth/logout`（失败也继续）→ `resetSession()` → `reLaunch` 登录页。
- WS 每次首次连接 / 重连成功（STOMP `CONNECTED`）都会 `POST /user/online` 重新标记在线；退出时先置离线，WS 断开时后端也会兜底清在线。

### 通知

- **列表真正分页**：三端通知 Tab 统一调用 `GET /notifications/page?pageNum=&pageSize=10`（`requestPage` 解析 `PageHelper`），不再一次拉全量；进入通知 Tab、下拉刷新、WS 刷新、清空后都重置到第 1 页；点击底部「加载更多」按 `notificationPage + 1` 追加，失败保留已加载列表与 `hasMore` 可重试；到底显示「没有更多了」。字段：`notificationList / notificationPage / notificationHasMore / notificationLoading / notificationLoadingMore`。
- **未读数独立接口**：`checkUnread()` 改调 `GET /notifications/unread-count`（`data` 为数字），`data > 0` 即 `hasUnread=true`，不再为了判断未读拉全量列表；登录后各 Tab 的 `onShow`/切换/业务操作后、WS 收到消息时都会刷新未读数。
- 进入通知 Tab（包括从“我的 → 通知中心”）统一走 `openNotifications()`：先加载第 1 页展示（`createTime` 格式化为 `time`），成功后再 `PUT /notifications/read-all`；`read-all` 失败不阻断列表，未读角标保留（以 unread-count 为准）；成功后未读角标清零并重新查 unread-count。列表加载失败时不标已读。
- 清空通知（`DELETE /notifications`）后清空列表、重置分页并刷新未读数。收到 WS 推送时只弹窗并刷新页面数据/未读角标，**不写本地通知缓存**（`notifications` storage 键只在 `resetSession` 时清理历史遗留数据）。
- 通知列表 `wx:key="id"`；WS 消息到达时：学生刷新当前预约/我的预约与未读；教练刷新当前预约/排课与未读；管理员刷新看板与未读；位于通知 Tab 时重置第一页列表并标已读；`LEAVE_AUTO_APPROVED` 等类型映射不变。

### 分页

后端列表统一返回 `PageHelper { pageNum, pageSize, total, pages, list }`，默认 `pageSize=10`。除通知外，其他业务列表使用 `config.js` 的 `PAGE_SIZE=100`；通知列表按 `10` 条/页真正分页：

- `utils/request.js` 提供 `requestPage()`，返回 `{ list, total, pages, pageNum, pageSize, hasMore }`，不再丢弃 `total/pages`；普通 `request()` 保持自动解包 `list`。
- 学生可预约、我的预约（含“全部日期”）、历史、教练排课/预约、管理员场地/用户均按 100 条/页请求。
- 我的预约、历史、教练排课/预约、管理员场地/用户提供「加载更多」（历史页同时支持触底）；历史页统计基于**全部已加载记录**，加载更多后重新计算。
- 通知列表（学生/教练/管理员）按 10 条/页请求 `/notifications/page`，底部「加载更多 / 没有更多了」；未读数单独走 `/notifications/unread-count`，不随列表分页拉取。

### 体验与健壮性

- 登录失败按返回 `code` / 网络错误区分中文提示（1001 用户不存在、1003 密码错误、403 账号禁用、网络异常等）；`request` 对 1001/1002/1003/1004/1005/403/500 等做中文映射，后端中文业务提示优先；网络 `fail` 遵循 `showError`。
- 输入校验：用户名 3-50、密码 6-32、昵称 ≤50、手机号 11 位（选填时校验）、请假原因 trim 且 ≤500、昵称修改 trim 且 ≤50、充值必须为 1-999 的整数、场地名称/位置 trim 与长度限制。
- 历史页日期徽标由 JS 预计算 `dateDay/dateMonth`（不在 WXML 调用 `split`）；`startTime/endTime` 为 null 或格式异常时跳过该条时长，不抛错。
- 学生预约按钮：每个时段都有 `_bookingStatus`（含默认空串），`/student/bookings` 失败不会锁死按钮；同教练重叠显示对应预约状态，跨教练时间重叠显示“时段冲突”，`leave_pending` 显示“请假待审批”。
- 看板：`venueCount/totalCoaches/studentCount/totalBookings` 取后端总数（`totalVenues/totalCoaches/totalStudents/totalBookings`）；统计柱宽以 `Math.max(...counts, 1)` 归一化并 `Math.min(100, …)`，列表按 count 降序。

## 功能

- **学生**：按日期 / 教练浏览可预约时段并预约（同一排课可多人预约；同一学生同一时间跨教练不可重叠）、我的预约（默认今天，可切“全部日期”，支持取消 / 请假）、**时段班课**（从“我的预约”页顶部入口卡片或“我的”菜单进入 `pages/slots/slots`：查看可报名时段、意向报名、我的报名、结算前取消报名；报名不扣课时，管理员分配教练成课时才扣 1 课时）、上课历史（分页加载）、通知中心、修改昵称、退出。
  - 时段班课报名前需要管理员在 Web 管理后台「学员分组」中给你设置组别；未分组会提示联系管理员。
  - 「时段班课」页面对应的后端接口见根目录 `API.md` 第 13 节；需要启动已包含 slotclass 模块的最新后端（老 jar 需要重新构建并重启）。
- **教练**：查看启用场地（`GET /coach/venues`）并新增排课、启停 / 删除排课、预约接收 / 拒绝、请假审批（含提前请假 `LEAVE_AUTO_APPROVED`）、通知、修改昵称、退出。
- **管理员**：看板（已上课预约 / 场地数 / 教练数 / 学生数，柱状图按最大值归一化并降序）、场地管理、用户管理（新增教练 / 学生 / 管理员，密码由后端哈希）、课时充值（1–999 正整数）、统计（`startDate/endDate`，改日期自动重查）、管理员通知中心（WS `/topic/admin/{userId}` + 落库通知）、修改昵称、退出。
- **实时通知**：`/ws-native` STOMP；订阅 `/topic/student/{id}`、`/topic/coach/{id}`、`/topic/admin/{id}`；断线指数退避重连（5s→10s→20s→30s 封顶，重连成功计数清零）；认证失败 ERROR 帧清会话回登录；重连后自动恢复订阅。

## 后端与数据库

- 配套后端位于仓库根目录（`lwt-*` 模块），接口契约见根目录 `API.md`、启动说明见根目录 `README.md`。本小程序目录仅包含前端调用代码。
- 建库/迁移请以后端 `README.md` 与 `sql/schema.sql` + 迁移脚本为准；旧快照 `sql/lwt.sql` 缺列，已废弃，不要用它初始化数据库。
