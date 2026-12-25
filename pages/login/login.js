const { request } = require('../../utils/request')
const ws = require('../../utils/websocket')
const session = require('../../utils/session')

const ROLE_VALUES = ['student', 'coach', 'admin']

function loginErrorMessage(err) {
  if (!err) return '登录失败，请重试'
  if (err.networkError) return '网络异常，请检查网络连接'
  const codeMap = {
    400: '请输入正确的用户名和密码',
    403: '账号已被禁用，请联系管理员',
    500: '服务器繁忙，请稍后重试',
    1001: '用户不存在',
    1003: '密码错误',
    1004: '登录已过期，请重新登录',
    1005: '登录状态已失效，请重新登录'
  }
  if (codeMap[err.code]) return codeMap[err.code]
  if (err.msg && /[\u4e00-\u9fa5]/.test(err.msg)) return err.msg
  return '登录失败，请重试'
}

Page({
  data: {
    username: '',
    password: '',
    loading: false
  },

  onLoad() {
    this.tryRestoreSession()
  },

  onShow() {
    if (!this._checking) this.tryRestoreSession()
  },

  /**
   * 冷启动恢复登录态：有 token + userType 时先校验 /auth/info，
   * 成功按角色 reLaunch 到对应首页；失败清会话留在登录页（不再用旧 token 连 WS）。
   */
  tryRestoreSession() {
    const token = session.getToken()
    const storedRole = session.getRole()
    if (!token || !storedRole) return
    if (this._checking) return
    this._checking = true
    request({
      url: '/auth/info',
      showError: false
    }).then(info => {
      this._checking = false
      const infoRole = info && ROLE_VALUES.indexOf(info.userType) >= 0 ? info.userType : storedRole
      if (infoRole !== storedRole) {
        try { wx.setStorageSync('userType', infoRole) } catch (_) {}
      }
      try { wx.setStorageSync('userInfo', info || {}) } catch (_) {}
      const home = session.homePage(infoRole)
      if (home === '/pages/login/login') {
        session.clearSessionStorage()
        return
      }
      wx.reLaunch({ url: home })
    }).catch(err => {
      this._checking = false
      // 401/1004/1005 已由 request 统一清理并回登录页（当前就在登录页，不会重复跳）
      if (err && err.unauthorized) return
      // 其他失败（网络/服务异常）：清会话留在登录页，避免登录页 + 旧 token 的状态残留
      session.clearSessionStorage()
      try { ws.disconnect() } catch (_) {}
      wx.showToast({ title: '登录状态已失效，请重新登录', icon: 'none' })
    })
  },

  handleLogin() {
    if (this.data.loading) return
    const username = (this.data.username || '').trim()
    const password = this.data.password || ''
    if (!username || !password) {
      wx.showToast({ title: '请输入用户名和密码', icon: 'none' })
      return
    }
    this.setData({ loading: true })
    request({
      url: '/auth/login',
      method: 'POST',
      data: { username, password },
      isAuth: false,
      showError: false
    }).then(res => {
      if (!res || !res.token) {
        this.setData({ loading: false })
        wx.showToast({ title: '登录失败，请重试', icon: 'none' })
        return
      }
      const role = res.userType
      const home = session.homePage(role)
      if (home === '/pages/login/login') {
        this.setData({ loading: false })
        wx.showToast({ title: '账号角色异常，无法登录', icon: 'none' })
        return
      }
      // 切换账号前先断开旧连接、清除旧通知缓存与旧会话
      try {
        ws.disconnect()
        ws.clearNotifications()
      } catch (_) {}
      wx.setStorageSync('token', res.token)
      wx.setStorageSync('userId', res.userId)
      wx.setStorageSync('userType', role)
      ws.subscribeNotifications()
      ws.connect()
      wx.reLaunch({ url: home })
    }).catch(err => {
      this.setData({ loading: false })
      wx.showToast({ title: loginErrorMessage(err), icon: 'none' })
    })
  },

  goRegister() {
    wx.navigateTo({ url: '/pages/register/register' })
  }
})
