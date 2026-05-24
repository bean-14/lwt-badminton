const { request } = require('../../utils/request')
const ws = require('../../utils/websocket')

Page({
  data: {
    username: '',
    password: '',
    loading: false
  },

  handleLogin() {
    const { username, password } = this.data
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
      wx.setStorageSync('token', res.token)
      wx.setStorageSync('userId', res.userId)
      wx.setStorageSync('userType', res.userType)
      ws.subscribeNotifications()
      ws.connect()

      if (res.userType === 'student') {
        wx.reLaunch({ url: '/pages/index/index' })
      } else if (res.userType === 'coach') {
        wx.reLaunch({ url: '/pages/coach/coach' })
      } else {
        wx.reLaunch({ url: '/pages/admin/admin' })
      }
    }).catch(() => {
      wx.showToast({ title: '用户名或密码错误', icon: 'none' })
      this.setData({ loading: false })
    })
  },

  goRegister() {
    wx.navigateTo({ url: '/pages/register/register' })
  }
})
