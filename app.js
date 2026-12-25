const ws = require('./utils/websocket')

App({
  globalData: {
    userInfo: null
  },

  onLaunch() {
    // 冷启动入口是登录页：不在这里直接用旧 token 建 WS。
    // 登录页会校验 /auth/info 后按角色 reLaunch；进入角色首页时再由页面 onShow 调 ensureConnected()。
  },

  onShow() {
    // 从后台回到前台：当前若已在业务页且 WS 断开，则自动重连
    try {
      const pages = getCurrentPages() || []
      const cur = pages.length ? pages[pages.length - 1] : null
      if (!cur) return
      const route = cur.route || ''
      if (route === 'pages/login/login' || route === 'pages/register/register') return
      if (ws && typeof ws.ensureConnected === 'function') ws.ensureConnected()
    } catch (_) {}
  }
})
