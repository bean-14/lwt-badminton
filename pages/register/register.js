const { request } = require('../../utils/request')

// 与后端校验保持一致：用户名 3-50，密码 6-32；仅开放 student / coach（不提供 admin）
const USERNAME_MIN = 3
const USERNAME_MAX = 50
const PASSWORD_MIN = 6
const PASSWORD_MAX = 32
const NICKNAME_MAX = 50

function backToLogin() {
  const pages = getCurrentPages()
  if (pages && pages.length > 1) {
    wx.navigateBack()
  } else {
    // 从分享/深链直接进入注册页时栈内无上一页，兜底回登录页
    wx.reLaunch({ url: '/pages/login/login' })
  }
}

Page({
  data: {
    username: '',
    password: '',
    nickname: '',
    phone: '',
    // 默认学生；可选教练；不提供 admin
    userType: 'student',
    loading: false
  },

  selectRole(e) {
    const role = e.currentTarget.dataset.role
    if (role === 'student' || role === 'coach') {
      this.setData({ userType: role })
    }
  },

  handleRegister() {
    if (this.data.loading) return
    const username = String(this.data.username || '').trim()
    const password = String(this.data.password || '')
    const nickname = String(this.data.nickname || '').trim()
    const phone = String(this.data.phone || '').trim()
    const userType = this.data.userType === 'coach' ? 'coach' : 'student'

    if (!username || !password) {
      wx.showToast({ title: '请输入用户名和密码', icon: 'none' })
      return
    }
    if (username.length < USERNAME_MIN || username.length > USERNAME_MAX) {
      wx.showToast({ title: `用户名长度需为 ${USERNAME_MIN}-${USERNAME_MAX} 位`, icon: 'none' })
      return
    }
    if (password.length < PASSWORD_MIN || password.length > PASSWORD_MAX) {
      wx.showToast({ title: `密码长度需为 ${PASSWORD_MIN}-${PASSWORD_MAX} 位`, icon: 'none' })
      return
    }
    if (nickname.length > NICKNAME_MAX) {
      wx.showToast({ title: `昵称不能超过 ${NICKNAME_MAX} 个字`, icon: 'none' })
      return
    }
    if (phone && !/^1\d{10}$/.test(phone)) {
      wx.showToast({ title: '请输入正确的 11 位手机号', icon: 'none' })
      return
    }

    this.setData({ loading: true })
    request({
      url: '/auth/register',
      method: 'POST',
      data: { username, password, nickname, phone, userType },
      isAuth: false
    }).then(() => {
      wx.showToast({ title: '注册成功', icon: 'success' })
      setTimeout(() => {
        backToLogin()
      }, 1200)
    }).catch(() => {
      this.setData({ loading: false })
    })
  },

  goLogin() {
    backToLogin()
  }
})
