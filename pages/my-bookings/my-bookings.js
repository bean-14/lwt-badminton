const { request } = require('../../utils/request')

Page({
  data: {
    currentDate: '',
    bookings: [],
    loading: false,
    statusMap: {
      pending: '待教练确认',
      confirmed: '已确认',
      completed: '已完成',
      cancelled: '已取消',
      rejected: '已拒绝',
      no_confirm: '教练未确认',
      leave_pending: '请假待审批'
    }
  },

  onLoad() {
    const today = new Date()
    const dateStr = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`
    this.setData({ currentDate: dateStr })
  },

  onShow() {
    this.loadBookings()
    this.checkUnread()
  },

  checkUnread() {
    request({ url: '/notifications' }).then(list => {
      if (list.some(n => !n.isRead)) {
        wx.setTabBarBadge({ index: 2, text: ' ' })
      } else {
        wx.removeTabBarBadge({ index: 2 })
      }
    }).catch(() => {})
  },

  loadBookings() {
    this.setData({ loading: true })
    request({
      url: '/student/bookings',
      data: { date: this.data.currentDate }
    }).then(bookings => {
      this.setData({ bookings, loading: false })
    }).catch(() => {
      this.setData({ loading: false })
    })
  },

  onDateChange(e) {
    this.setData({ currentDate: e.detail.value }, () => this.loadBookings())
  },

  handleCancel(e) {
    const id = parseInt(e.currentTarget.dataset.id)
    wx.showModal({
      title: '取消预约',
      content: '确定要取消该预约吗？',
      success: (res) => {
        if (res.confirm) {
          request({
            url: `/student/cancel/${id}`,
            method: 'POST'
          }).then(() => {
            wx.showToast({ title: '已取消', icon: 'success' })
            this.loadBookings()
          })
        }
      }
    })
  },

  handleLeave(e) {
    const id = parseInt(e.currentTarget.dataset.id)
    wx.showModal({
      title: '请假',
      editable: true,
      placeholderText: '请输入请假原因',
      success: (res) => {
        if (res.confirm && res.content) {
          request({
            url: `/student/leave/${id}?reason=${encodeURIComponent(res.content)}`,
            method: 'POST'
          }).then(() => {
            wx.showToast({ title: '已提交请假', icon: 'success' })
            this.loadBookings()
          })
        } else if (res.confirm && !res.content) {
          wx.showToast({ title: '请输入请假原因', icon: 'none' })
        }
      }
    })
  },

  // WebSocket消息自动刷新


  onWebSocketMessage(msg) {
    if (['BOOKING_CONFIRMED','LEAVE_APPROVED','LEAVE_REJECTED'].includes(msg.type)) {
      this.loadBookings()
    }
  },

  onPullDownRefresh() {
    this.loadBookings()
    wx.stopPullDownRefresh()
  },

})
