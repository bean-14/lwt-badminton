# 羽毛球课程预约 - 微信小程序

羽毛球课程预约系统的微信小程序前端。

## 目录结构

```
miniprogram-2/
├── pages/
│   ├── index/              # 学生首页（预约浏览）
│   ├── my-bookings/        # 我的预约
│   ├── history/            # 上课历史
│   ├── profile/            # 个人中心
│   ├── login/              # 登录
│   ├── register/           # 注册
│   ├── coach/coach.js      # 教练端
│   ├── admin/admin.js      # 管理端
│   └── notifications/      # 通知中心
├── utils/
│   ├── request.js          # HTTP 请求封装
│   └── websocket.js        # WebSocket/STOMP 客户端
└── images/tab/             # 底部导航栏图标
```

## 开发

用微信开发者工具打开 `miniprogram-2` 目录。

### 修改后端地址

`utils/request.js` 中的 `BASE_URL` 需改为实际后端地址：

```js
const BASE_URL = 'http://你的IP:8080'
```

## 功能

- 学生：预约课程、我的预约、请假、上课历史、通知
- 教练：排课管理、预约管理（确认/拒绝）、请假审批、通知
- 管理员：看板、场地管理、用户管理、课时充值、通知
- 实时通知（WebSocket）

## 后端

配套后端：[lwt-badminton-master](../lwt-badminton-master)
