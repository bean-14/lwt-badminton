const { request } = require('../../utils/request')

Page({
  data: {
    list: []
  },

  onShow() {
    wx.removeTabBarBadge({ index: 2 })
    request({ url: '/notifications/read-all', method: 'PUT' }).then(() => {
      this.loadNotifications()
    }).catch(() => {})
  },

  loadNotifications() {
    request({ url: '/notifications' }).then(list => {
      this.setData({ list })
    }).catch(() => {})
  },

  handleClear() {
    wx.showModal({
      title: '清空通知',
      content: '确定要删除所有通知吗？',
      success: (res) => {
        if (res.confirm) {
          request({ url: '/notifications', method: 'DELETE' }).then(() => {
            wx.showToast({ title: '已清空', icon: 'success' })
            this.loadNotifications()
          }).catch(() => {})
        }
      }
    })
  }
})
