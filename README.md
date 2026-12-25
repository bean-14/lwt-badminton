# 羽毛球课程预约 - 微信小程序

羽毛球课程预约系统的微信小程序前端（原生微信小程序，`app.json` 中启用 `glass-easel`）。

## 目录结构

```
wechat/
├── pages/
│   ├── login/          # 登录（冷启动校验登录态并恢复）
│   ├── register/       # 注册（可选“学生 / 教练”，不提供管理员）
│   ├── index/          # 学生端：预约 / 我的预约 / 通知 / 我的（Tab 内置）
│   ├── history/        # 学生上课历史
│   ├── coach/          # 教练端：排课 / 预约 / 通知 / 我的（Tab 内置）
│   ├── admin/          # 管理端：看板 / 场地 / 用户 / 统计 / 通知 / 我的
│   └── logs/           # 旧调试页（未在 app.json 注册）
├── utils/
│   ├── config.js       # BASE_URL、分页默认 pageSize（唯一后端地址配置处）
│   ├── request.js      # HTTP 封装：统一 401/1004/1005 处理、分页 requestPage、错误码中文化
│   ├── websocket.js    # WebSocket/STOMP：重连退避、心跳、管理员频道、通知分发
│   ├── session.js      # 会话：清理 storage、登出、强制回登录、角色首页
│   └── util.js         # 时间格式化、通知归一化、日期/时长解析
├── app.js / app.json / app.wxss
├── images/tab/         # 底部导航栏图标
└── README.md
```

## 开发

用微信开发者工具打开本目录（`wechat`）。

### 后端地址 / 环境配置

**所有环境的后端地址只在 `utils/config.js` 中维护**（`request.js` 与 `websocket.js` 均引用它，页面里不再硬编码地址）：

```js
// utils/config.js
const BASE_URL = 'http://localhost:8080'
```

- **开发者工具（与后端同机）**：保持默认 `http://localhost:8080`；本地 `project.private.config.json` 已设置 `urlCheck: false`，如换机器需在「详情 → 本地设置」勾选「不校验合法域名、web-view（业务域名）、TLS 版本以及 HTTPS 证书」。
- **真机调试**：把 `BASE_URL` 改为电脑的局域网 IP（手机与电脑同一 Wi-Fi），如 `http://192.168.1.10:8080`；开发者工具中需勾选上面的「不校验合法域名」。
- **体验版 / 正式版**：把 `BASE_URL` 改为已备案、已在小程序后台配置为 **request 合法域名** 的 `https://` 地址；WebSocket 地址由 `BASE_URL` 自动推导（`http → ws`、`https → wss`），同一域名需同时配置为 **socket 合法域名**。`http/ws + IP` 仅用于本地调试，不能用于发布。

> 微信订阅消息 / 真实 AppID 对接暂未实现：后端通知当前通过 WebSocket + 站内通知落库，小程序端不调用 `wx.requestSubscribeMessage`。`project.config.json` 中的 AppID 与真机域名需按实际环境替换。

### 登录态与退出

- 冷启动入口为登录页：若本地有 `token + userType`，登录页先请求 `GET /auth/info` 校验，成功按角色 `reLaunch` 到学生 / 教练 / 管理员首页；失败则清会话留在登录页。
- 业务页 `onShow` 会调用 `ws.ensureConnected()`，从后台回前台且 WS 断开时自动重连（`app.js` 的 `onShow` 亦兜底）。
- 任意请求收到业务码 `401` / `1004` / `1005` 或 HTTP `401`：清 `token/userId/userType/userInfo/notifications`、断开 WS，并防抖 `reLaunch` 到登录页。
- 退出登录：调用 `POST /auth/logout`（失败也继续）→ 清 storage（含 `userInfo`、本地 `notifications`）→ 断 WS → `reLaunch` 登录页。

### 分页

后端列表统一返回 `PageHelper { pageNum, pageSize, total, pages, list }`，默认 `pageSize=10`。小程序统一显式传 `pageSize=100`：

- `utils/request.js` 提供 `requestPage()`，返回 `{ list, total, pages, pageNum, pageSize, hasMore }`，不再丢弃 `total/pages`；普通 `request()` 保持自动解包 `list`。
- 学生可预约、我的预约（含“全部日期”）、历史、教练排课/预约、管理员场地/用户均按 100 条/页请求。
- 我的预约、历史、教练排课/预约、管理员场地/用户提供「加载更多」（部分支持触底加载）；历史页统计基于**全部已加载记录**，加载更多后会重新计算。
- 学生可预约时段按当天 + 教练过滤，单日通常不足 100 条，同样支持“加载更多”。

## 功能

- **学生**：按日期 / 教练浏览可预约时段并预约（同一排课可多人预约；同一学生同一时间跨教练不可重叠）、我的预约（默认今天，可切“全部日期”，支持取消 / 请假）、上课历史（分页加载）、通知中心、修改昵称、退出。
- **教练**：查看启用场地（`GET /coach/venues`）并新增排课、启停 / 删除排课、预约接收 / 拒绝、请假审批、通知、修改昵称、退出。
- **管理员**：看板（已上课预约 / 场地数 / 教练数 / 学生数，柱状图按最大值归一化并降序）、场地管理、用户管理（新增教练 / 学生 / 管理员，密码由后端哈希）、课时充值（1–999 正整数）、统计（`startDate/endDate`，改日期自动重查）、管理员通知中心（WS `/topic/admin/{userId}` + 落库通知）、修改昵称、退出。
- **实时通知**：`/ws-native` STOMP；订阅 `/topic/student/{id}`、`/topic/coach/{id}`、`/topic/admin/{id}`；断线指数退避重连（5s→10s→20s→30s 封顶，重连成功计数清零）；认证失败 ERROR 帧清会话回登录；重连后自动恢复订阅；收到消息刷新当前页数据与未读角标。

## 后端

配套后端位于仓库根目录（`lwt-*` 模块），接口契约见根目录 `API.md`。本小程序副本仅调用后端，不包含后端代码。
