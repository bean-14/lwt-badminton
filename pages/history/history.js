const { request } = require('../../utils/request')

Page({
  data: {
    records: [],
    loading: false
  },

  onShow() {
    this.loadHistory()
  },

  loadHistory() {
    this.setData({ loading: true })
    request({ url: '/student/history' }).then(records => {
      this.setData({ records, loading: false })
    }).catch(() => {
      this.setData({ loading: false })
    })
  },

  onPullDownRefresh() {
    this.loadHistory()
    wx.stopPullDownRefresh()
  }
})
