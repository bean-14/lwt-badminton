const ws = require('./utils/websocket')

App({
  globalData: {
    userInfo: null
  },

  onLaunch() {
    if (wx.getStorageSync('token')) {
      ws.subscribeNotifications()
      ws.connect()
    }
  }
})
