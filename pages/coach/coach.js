const { request } = require('../../utils/request')
const ws = require('../../utils/websocket')

Page({
  data: {
    activeTab: 'schedules',
    currentDate: '',
    userInfo: {},
    hoursDisplay: '--',
    schedules: [],
    venues: [],
    bookings: [],
    loading: false,
    showAddForm: false,
    formDate: '',
    formStart: '',
    formEnd: '',
    formVenueId: 0,
    venueNameDisplay: '',
    submitting: false,
    notificationList: [],
    hasUnread: false,
    statusMap: {
      pending: '待确认',
      confirmed: '已确认',
      completed: '已完成',
      cancelled: '已取消',
      rejected: '已拒绝',
      no_confirm: '未确认',
      leave_pending: '请假待审批'
    }
  },

  onLoad() {
    wx.hideHomeButton()
    const today = new Date()
    const dateStr = `${today.getFullYear()}-${String(today.getMonth()+1).padStart(2,'0')}-${String(today.getDate()).padStart(2,'0')}`
    this.setData({ currentDate: dateStr, formDate: dateStr })
    this.loadVenues()
    this.loadSchedules()
  },

  onShow() {
    this.loadSchedules()
    if (this.data.activeTab === 'bookings') this.loadBookings()
    if (this.data.activeTab === 'profile') this.loadProfile()
    this.checkUnread()
  },

  // ====== 数据加载 ======
  loadProfile() {
    request({ url: '/auth/info' }).then(userInfo => {
      this.setData({
        userInfo,
        hoursDisplay: userInfo.remainingHours !== null && userInfo.remainingHours !== undefined ? userInfo.remainingHours : '--'
      })
    }).catch(() => {})
  },
  loadNotifications() {
    request({ url: '/notifications/read-all', method: 'PUT' }).then(() => {
      request({ url: '/notifications' }).then(list => {
        this.setData({ notificationList: list, hasUnread: false })
      }).catch(() => {})
    }).catch(() => {})
  },
  checkUnread() {
    request({ url: '/notifications' }).then(list => {
      const has = list.some(n => !n.isRead)
      this.setData({ hasUnread: has })
    }).catch(() => {})
  },
  loadVenues() {
    request({ url: '/admin/venues' }).then(venues => {
      this.setData({ venues })
    }).catch(() => {})
  },

  loadSchedules() {
    this.setData({ loading: true })
    request({ url: '/coach/schedules', data: { date: this.data.currentDate } }).then(schedules => {
      this.setData({ schedules, loading: false })
    }).catch(() => { this.setData({ loading: false }) })
  },

  loadBookings() {
    this.setData({ loading: true })
    request({ url: '/coach/bookings', data: { date: this.data.currentDate } }).then(bookings => {
      this.setData({ bookings, loading: false })
    }).catch(() => { this.setData({ loading: false }) })
  },

  // ====== Tab切换 ======
  switchTab(e) {
    const tab = e.currentTarget.dataset.tab
    this.setData({ activeTab: tab })
    if (tab === 'schedules') { this.loadSchedules(); this.checkUnread() }
    else if (tab === 'bookings') { this.loadBookings(); this.checkUnread() }
    else if (tab === 'profile') { this.loadProfile(); this.checkUnread() }
    else if (tab === 'notification') this.loadNotifications()
  },

  // ====== 日期切换 ======
  onDateChange(e) {
    this.setData({ currentDate: e.detail.value }, () => {
      if (this.data.activeTab === 'schedules') this.loadSchedules()
      else this.loadBookings()
    })
  },

  // ====== 排课管理 ======
  toggleAddForm() {
    this.setData({ showAddForm: !this.data.showAddForm })
  },

  onFormDate(e) { this.setData({ formDate: e.detail.value }) },
  onFormStart(e) { this.setData({ formStart: e.detail.value }) },
  onFormEnd(e) { this.setData({ formEnd: e.detail.value }) },
  onFormVenue(e) {
    const idx = parseInt(e.detail.value)
    const venue = this.data.venues[idx]
    this.setData({ formVenueId: venue ? venue.id : 0, venueNameDisplay: venue ? venue.name : '' })
  },

  submitSchedule() {
    const { formDate, formStart, formEnd, formVenueId } = this.data
    if (!formStart || !formEnd || !formVenueId) {
      wx.showToast({ title: '请填写完整信息', icon: 'none' })
      return
    }
    if (formStart >= formEnd) {
      wx.showToast({ title: '结束时间必须晚于开始时间', icon: 'none' })
      return
    }
    this.setData({ submitting: true })
    request({
      url: '/coach/schedule',
      method: 'POST',
      data: {
        coachId: wx.getStorageSync('userId'),
        scheduleDate: formDate,
        startTime: formStart,
        endTime: formEnd,
        venueId: formVenueId
      }
    }).then(() => {
      wx.showToast({ title: '添加成功', icon: 'success' })
      this.setData({ showAddForm: false, submitting: false, formStart: '', formEnd: '', formVenueId: 0 })
      this.loadSchedules()
    }).catch(() => { this.setData({ submitting: false }) })
  },

  toggleSchedule(e) {
    const id = e.currentTarget.dataset.id
    const schedule = this.data.schedules.find(s => s.id === id)
    if (!schedule) return
    const enable = schedule.status !== 1
    request({
      url: `/coach/schedule/${id}/toggle?enable=${enable}`,
      method: 'PUT'
    }).then(() => {
      wx.showToast({ title: enable ? '已启用' : '已禁用', icon: 'success' })
      this.loadSchedules()
    })
  },

  deleteSchedule(e) {
    const id = e.currentTarget.dataset.id
    wx.showModal({
      title: '确认删除',
      content: '删除后不可恢复，确定吗？',
      success: (res) => {
        if (res.confirm) {
          request({
            url: `/coach/schedule/${id}`,
            method: 'DELETE'
          }).then(() => {
            wx.showToast({ title: '已删除', icon: 'success' })
            this.loadSchedules()
          })
        }
      }
    })
  },

  // ====== 预约管理 ======
  confirmBooking(e) {
    const id = e.currentTarget.dataset.id
    wx.showModal({
      title: '接收预约',
      content: '确认接收该预约？（将扣除学生1课时）',
      success: (res) => {
        if (res.confirm) {
          request({ url: `/coach/confirm/${id}`, method: 'POST' }).then(() => {
            wx.showToast({ title: '已接收', icon: 'success' })
            this.loadBookings()
          })
        }
      }
    })
  },

  rejectBooking(e) {
    const id = e.currentTarget.dataset.id
    wx.showModal({
      title: '拒绝预约',
      content: '确定拒绝该预约吗？',
      success: (res) => {
        if (res.confirm) {
          request({ url: `/coach/reject/${id}`, method: 'POST' }).then(() => {
            wx.showToast({ title: '已拒绝', icon: 'success' })
            this.loadBookings()
          })
        }
      }
    })
  },

  handleLeave(e) {
    const id = e.currentTarget.dataset.id
    const action = e.currentTarget.dataset.action
    const text = action === 'approve' ? '同意' : '拒绝'
    wx.showModal({
      title: `${text}请假`,
      content: `确定${text}该请假申请吗？`,
      success: (res) => {
        if (res.confirm) {
          request({
            url: `/coach/handle-leave/${id}?action=${action}`,
            method: 'POST'
          }).then(() => {
            wx.showToast({ title: `已${text}`, icon: 'success' })
            this.loadBookings()
          })
        }
      }
    })
  },

  clearNotifications() {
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
  },

  // ====== 修改昵称 ======
  goToNotifications() {
    this.setData({ activeTab: 'notification' })
    this.loadNotifications()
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

  // ====== 退出 ======
  handleLogout() {
    wx.showModal({
      title: '退出登录',
      content: '确定要退出吗？',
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

  // WebSocket消息自动刷新
  onWebSocketMessage(msg) {
    if (msg.type === 'BOOKING_NEW' || msg.type === 'LEAVE_NEW') {
      if (this.data.activeTab === 'bookings') this.loadBookings()
    }
    this.checkUnread()
  },

  onPullDownRefresh() {
    if (this.data.activeTab === 'schedules') this.loadSchedules()
    else if (this.data.activeTab === 'bookings') this.loadBookings()
    else if (this.data.activeTab === 'profile') this.loadProfile()
    wx.stopPullDownRefresh()
  },

})
