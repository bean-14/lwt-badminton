const { request } = require('../../utils/request')

Page({
  data: {
    username: '',
    password: '',
    nickname: '',
    phone: '',
    loading: false
  },

  handleRegister() {
    const { username, password, nickname, phone } = this.data
    if (!username || !password) {
      wx.showToast({ title: '请输入用户名和密码', icon: 'none' })
      return
    }
    this.setData({ loading: true })
    request({
      url: '/auth/register',
      method: 'POST',
      data: { username, password, nickname, phone, userType: 'student' },
      isAuth: false
    }).then(() => {
      wx.showToast({ title: '注册成功', icon: 'success' })
      setTimeout(() => wx.navigateBack(), 1500)
    }).catch(() => {
      this.setData({ loading: false })
    })
  },

  goLogin() {
    wx.navigateBack()
  }
})
