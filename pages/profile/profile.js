const { request } = require('../../utils/request')
const ws = require('../../utils/websocket')

Page({
  data: {
    userInfo: {},
    hoursDisplay: '--',
    loading: false
  },

  onShow() {
    this.loadInfo()
    this.checkUnread()
  },

  checkUnread() {
    request({ url: '/notifications' }).then(list => {
      const has = list.some(n => !n.isRead)
      if (has) {
        wx.setTabBarBadge({ index: 2, text: ' ' })
      } else {
        wx.removeTabBarBadge({ index: 2 })
      }
    }).catch(() => {})
  },

  loadInfo() {
    this.setData({ loading: true })
    request({ url: '/student/info' }).then(userInfo => {
      this.setData({
        userInfo,
        hoursDisplay: userInfo.remainingHours !== null && userInfo.remainingHours !== undefined ? userInfo.remainingHours : '--',
        loading: false
      })
    }).catch(() => {
      this.setData({ loading: false })
    })
  },

  editNickname() {
    wx.showModal({
      title: '修改昵称',
      editable: true,
      placeholderText: '请输入新昵称',
      success: (res) => {
        if (res.confirm && res.content) {
          request({
            url: '/auth/profile?nickname=' + encodeURIComponent(res.content),
            method: 'POST'
          }).then(() => {
            wx.showToast({ title: '昵称已更新', icon: 'success' })
            this.loadInfo()
          })
        }
      }
    })
  },

  goToNotifications() {
    wx.switchTab({ url: '/pages/notifications/notifications' })
  },

  goToBookings() {
    wx.switchTab({ url: '/pages/my-bookings/my-bookings' })
  },

  goToHistory() {
    wx.navigateTo({ url: '/pages/history/history' })
  },

  handleLogout() {
    wx.showModal({
      title: '退出登录',
      content: '确定要退出登录吗？',
      success: (res) => {
        if (res.confirm) {
          wx.removeStorageSync('token')
          wx.removeStorageSync('userId')
          wx.removeStorageSync('userType')
          ws.disconnect()
          wx.reLaunch({ url: '/pages/login/login' })
        }
      }
    })
  },

  onPullDownRefresh() {
    this.loadInfo()
    wx.stopPullDownRefresh()
  }
})
