// 登录态与会话工具：storage 清理、强制回登录、登出、角色首页映射。
// 注意：request 在顶层 require 本文件，因此本文件对 request / websocket 的引用都放在函数内部，
// 避免 CommonJS 循环依赖在初始化阶段取到不完整的导出。

const SESSION_KEYS = ['token', 'userId', 'userType', 'userInfo']

const ROLE_HOME = {
  student: '/pages/index/index',
  coach: '/pages/coach/coach',
  admin: '/pages/admin/admin'
}

// 防止并发 401 / 1004 / 1005 多次 reLaunch
let redirecting = false
// 登出流程进行中：期间其他请求触发的 401 不再抢着重定向，由登出流程统一收尾
let loggingOut = false

function getToken() {
  try {
    return wx.getStorageSync('token') || ''
  } catch (_) {
    return ''
  }
}

function getRole() {
  try {
    return wx.getStorageSync('userType') || ''
  } catch (_) {
    return ''
  }
}

function homePage(role) {
  return ROLE_HOME[role] || '/pages/login/login'
}

/** 只清理本地会话数据（含历史版本遗留的 notifications 本地缓存键），不动服务端 */
function clearSessionStorage() {
  SESSION_KEYS.forEach(key => {
    try {
      wx.removeStorageSync(key)
    } catch (_) {}
  })
  try {
    wx.removeStorageSync('notifications')
  } catch (_) {}
}

/**
 * 统一会话重置：清本地会话数据 + 断开 WS 并重置其 state/timers/subscriptions。
 * 用于登出、401/1004/1005 失效、登录切换账号、登录页校验失败等所有需要“换会话”的场景。
 */
function resetSession() {
  clearSessionStorage()
  try {
    const ws = require('./websocket')
    ws.disconnect()
  } catch (_) {}
}

/**
 * token 失效统一处理：清 storage → 断 WS → 防抖后 reLaunch 登录页。
 * 已经在登录页时只清理会话，不再跳转，避免循环。
 */
function forceReLogin(reason) {
  resetSession()
  if (loggingOut) return

  let pages = []
  try {
    pages = getCurrentPages() || []
  } catch (_) {
    pages = []
  }
  const current = pages.length ? pages[pages.length - 1] : null
  if (current && current.route === 'pages/login/login') {
    redirecting = false
    return
  }
  if (redirecting) return

  redirecting = true
  try {
    wx.showToast({ title: reason || '登录已过期，请重新登录', icon: 'none', duration: 2500 })
  } catch (_) {}
  wx.reLaunch({
    url: '/pages/login/login',
    complete: () => {
      redirecting = false
    }
  })
}

/**
 * 退出登录：POST /user/offline（失败忽略）→ POST /auth/logout（失败也继续）
 * → resetSession（清 storage + 断 WS/重置订阅/定时器）→ reLaunch 登录页。
 * 返回 Promise 便于页面按需等待。
 */
function logout() {
  return new Promise(resolve => {
    let finished = false
    let fallbackTimer = null

    const finish = () => {
      if (finished) return
      finished = true
      if (fallbackTimer) clearTimeout(fallbackTimer)
      resetSession()
      loggingOut = false
      redirecting = false
      wx.reLaunch({
        url: '/pages/login/login',
        complete: () => resolve()
      })
    }

    loggingOut = true
    // 后端不可达 / 挂起时的兜底，保证用户一定能退出
    fallbackTimer = setTimeout(finish, 3200)

    try {
      const { request } = require('./request')
      // 先标离线（需有效 token，失败忽略），再调登出吊销 token（失败也继续）
      request({
        url: '/user/offline',
        method: 'POST',
        isAuth: true,
        showError: false,
        skipAuthRedirect: true,
        timeout: 1000
      }).catch(() => {}).then(() => request({
        url: '/auth/logout',
        method: 'POST',
        isAuth: true,
        showError: false,
        skipAuthRedirect: true,
        timeout: 1800
      })).then(finish, finish)
    } catch (_) {
      finish()
    }
  })
}

/**
 * 角色守卫：无 token 回登录页；userType 与页面角色不符时 reLaunch 到对应首页。
 * 返回 false 表示已发起跳转，页面应立即停止后续加载。
 */
function checkRole(role) {
  const token = getToken()
  const currentRole = getRole()
  if (!token) {
    wx.reLaunch({ url: '/pages/login/login' })
    return false
  }
  if (role && currentRole && currentRole !== role) {
    wx.reLaunch({ url: homePage(currentRole) })
    return false
  }
  return true
}

module.exports = {
  SESSION_KEYS,
  getToken,
  getRole,
  homePage,
  clearSessionStorage,
  resetSession,
  forceReLogin,
  logout,
  checkRole,
  isRedirecting: () => redirecting
}
