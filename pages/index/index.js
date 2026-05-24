const { request } = require('../../utils/request')
const ws = require('../../utils/websocket')

let _lastSchedules = []

Page({
  data: {
    activeTab: 'booking',
    // booking tab
    currentDate: '',
    coaches: [],
    selectedCoachId: 0,
    schedules: [],
    loading: false,
    bookingId: null,
    // my-bookings tab
    bookings: [],
    // notification tab
    notificationList: [],
    // profile tab
    userInfo: {},
    hoursDisplay: '--',
    profileLoading: false,
    // badge
    hasUnread: false,
    // status map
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
    wx.hideHomeButton()
    const today = new Date()
    const dateStr = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`
    this.setData({ currentDate: dateStr })
    this.loadCoaches()
    this.loadSchedules()
  },

  onShow() {
    this.checkUnread()
    if (this.data.activeTab === 'booking') {
      this.loadSchedules()
    } else if (this.data.activeTab === 'my-bookings') {
      this.loadMyBookings()
    } else if (this.data.activeTab === 'profile') {
      this.loadProfile()
    }
    if (this.data.activeTab === 'notification') {
      request({ url: '/notifications/read-all', method: 'PUT' }).then(() => {
        this.loadNotificationList()
      }).catch(() => {})
    }
  },

  // ====== Tab切换 ======
  switchTab(e) {
    const tab = e.currentTarget.dataset.tab
    this.setData({ activeTab: tab })
    if (tab === 'booking') {
      this.loadSchedules()
      this.checkUnread()
    } else if (tab === 'my-bookings') {
      this.loadMyBookings()
      this.checkUnread()
    } else if (tab === 'notification') {
      request({ url: '/notifications/read-all', method: 'PUT' }).then(() => {
        this.loadNotificationList()
      }).catch(() => {})
    } else if (tab === 'profile') {
      this.loadProfile()
      this.checkUnread()
    }
  },

  // ====== 未读检查 ======
  checkUnread() {
    request({ url: '/notifications' }).then(list => {
      this.setData({ hasUnread: list.some(n => !n.isRead) })
    }).catch(() => {})
  },

  // ====== 预约 ======
  loadCoaches() {
    request({ url: '/student/coaches' }).then(coaches => {
      this.setData({ coaches })
    }).catch(() => {})
  },

  loadSchedules() {
    this.setData({ loading: true })
    const params = { date: this.data.currentDate }
    if (this.data.selectedCoachId > 0) {
      params.coachId = this.data.selectedCoachId
    }
    let _lastBookings = null
    request({ url: '/student/schedules', data: params }).then(schedules => {
      _lastSchedules = schedules
      if (_lastBookings) {
        this.enrichSchedules(schedules, _lastBookings)
      } else {
        this.setData({ schedules, loading: false })
      }
    }).catch(() => { this.setData({ loading: false }) })

    request({ url: '/student/bookings', data: { date: this.data.currentDate } }).then(bookings => {
      _lastBookings = bookings
      if (_lastSchedules.length > 0) {
        this.enrichSchedules(_lastSchedules, bookings)
      }
    }).catch(() => {})
  },

  enrichSchedules(schedules, bookings) {
    const bookingsMap = {}
    const activeStatuses = ['pending', 'confirmed', 'leave_pending']
    bookings.forEach(b => {
      if (!activeStatuses.includes(b.status)) return
      const key = `${b.scheduleDate}_${b.startTime}_${b.endTime}`
      bookingsMap[key] = b.status
    })
    const enriched = schedules.map(s => {
      const key = `${s.scheduleDate}_${s.startTime}_${s.endTime}`
      const bs = bookingsMap[key]
      return { ...s, _bookingStatus: bs || '' }
    })
    this.setData({ schedules: enriched, loading: false })
  },

  onDateChange(e) {
    this.setData({ currentDate: e.detail.value }, () => this.loadSchedules())
  },

  selectCoach(e) {
    const id = parseInt(e.currentTarget.dataset.id)
    this.setData({ selectedCoachId: id === this.data.selectedCoachId ? 0 : id }, () => this.loadSchedules())
  },

  handleBook(e) {
    const scheduleId = parseInt(e.currentTarget.dataset.id)
    const schedule = this.data.schedules.find(s => s.id === scheduleId)
    if (!schedule) return

    wx.showModal({
      title: '确认预约',
      content: `预约 ${schedule.coachName} · ${schedule.venueName}\n${schedule.scheduleDate} ${schedule.startTime}-${schedule.endTime}`,
      success: (res) => {
        if (res.confirm) {
          this.doBook(scheduleId)
        }
      }
    })
  },

  doBook(scheduleId) {
    this.setData({ bookingId: scheduleId })
    request({
      url: `/student/book/${scheduleId}`,
      method: 'POST'
    }).then(() => {
      wx.showToast({ title: '预约成功', icon: 'success' })
      this.setData({ bookingId: null })
      this.loadSchedules()
    }).catch(() => {
      this.setData({ bookingId: null })
    })
  },

  // ====== 我的预约 ======
  loadMyBookings() {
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

  onMyBookingsDateChange(e) {
    this.setData({ currentDate: e.detail.value }, () => this.loadMyBookings())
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
            this.loadMyBookings()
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
            this.loadMyBookings()
          })
        } else if (res.confirm && !res.content) {
          wx.showToast({ title: '请输入请假原因', icon: 'none' })
        }
      }
    })
  },

  // ====== 通知 ======
  loadNotificationList() {
    request({ url: '/notifications' }).then(list => {
      this.setData({ notificationList: list, hasUnread: false })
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
            this.loadNotificationList()
          }).catch(() => {})
        }
      }
    })
  },

  // ====== 我的 ======
  loadProfile() {
    this.setData({ profileLoading: true })
    request({ url: '/student/info' }).then(userInfo => {
      this.setData({
        userInfo,
        hoursDisplay: userInfo.remainingHours !== null && userInfo.remainingHours !== undefined ? userInfo.remainingHours : '--',
        profileLoading: false
      })
    }).catch(() => {
      this.setData({ profileLoading: false })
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
            this.loadProfile()
          })
        }
      }
    })
  },

  switchToNotification() {
    this.setData({ activeTab: 'notification' })
    this.loadNotificationList()
  },

  switchToMyBookings() {
    this.setData({ activeTab: 'my-bookings' })
    this.loadMyBookings()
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

  // ====== WebSocket ======
  onWebSocketMessage(msg) {
    if (['BOOKING_CONFIRMED', 'BOOKING_REJECTED'].includes(msg.type)) {
      this.loadSchedules()
      this.loadMyBookings()
    }
    if (['LEAVE_APPROVED', 'LEAVE_REJECTED'].includes(msg.type)) {
      this.loadMyBookings()
    }
    this.checkUnread()
  },

  onPullDownRefresh() {
    if (this.data.activeTab === 'booking') {
      this.loadSchedules()
      this.loadCoaches()
    } else if (this.data.activeTab === 'my-bookings') {
      this.loadMyBookings()
    } else if (this.data.activeTab === 'profile') {
      this.loadProfile()
    }
    wx.stopPullDownRefresh()
  }
})
