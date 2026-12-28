const { request, requestPage, PAGE_SIZE } = require('../../utils/request')
const ws = require('../../utils/websocket')
const session = require('../../utils/session')
const { normalizeNotifications } = require('../../utils/util')

// 通知列表按 10 条/页真正分页（Phase A 契约：/notifications/page，pageSize 1..100）。
// 其它业务列表仍使用 config 中的 PAGE_SIZE（当前 100），这里不改 config.js。
const NOTIFICATION_PAGE_SIZE = 10

function todayStr() {
  const today = new Date()
  return `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`
}

Page({
  data: {
    activeTab: 'schedules',
    currentDate: '',
    userInfo: {},
    hoursDisplay: '--',
    schedules: [],
    schedulesPage: 1,
    schedulesHasMore: false,
    schedulesLoadingMore: false,
    venues: [],
    bookings: [],
    bookingsPage: 1,
    bookingsHasMore: false,
    bookingsLoadingMore: false,
    loading: false,
    showAddForm: false,
    formDate: '',
    formStart: '',
    formEnd: '',
    formVenueId: 0,
    venueNameDisplay: '',
    submitting: false,
    notificationList: [],
    notificationPage: 1,
    notificationHasMore: false,
    notificationLoading: false,
    notificationLoadingMore: false,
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
    if (!session.checkRole('coach')) {
      this._blocked = true
      return
    }
    wx.hideHomeButton()
    const dateStr = todayStr()
    this.setData({ currentDate: dateStr, formDate: dateStr })
    // 首次加载统一由 onShow → refreshCurrentTab() 触发（配置页默认 schedules）
  },

  onShow() {
    if (this._blocked) return
    ws.ensureConnected()
    this.refreshCurrentTab()
    if (this.data.activeTab !== 'notification') this.checkUnread()
  },

  /** 当前 Tab 对应的刷新（顶部刷新按钮 / 下拉刷新 / 回前台共用） */
  refreshCurrentTab() {
    const tab = this.data.activeTab
    if (tab === 'schedules') {
      this.loadVenues()
      this.loadSchedules()
    } else if (tab === 'bookings') {
      this.loadBookings()
    } else if (tab === 'profile') {
      this.loadProfile()
    } else if (tab === 'notification') {
      this.openNotifications()
    }
  },

  // ====== 数据加载 ======
  loadProfile() {
    request({ url: '/auth/info' }).then(userInfo => {
      const info = userInfo || {}
      this.setData({
        userInfo: info,
        hoursDisplay: info.remainingHours !== null && info.remainingHours !== undefined ? info.remainingHours : '--'
      })
    }).catch(() => {})
  },

  /**
   * 分页加载通知列表：
   * - reset !== false：请求第 1 页并重置列表（进入通知 Tab / 下拉刷新 / WS 刷新 / 清空后）；
   * - reset === false：按 notificationPage + 1 追加下一页（加载更多）。
   * 返回 Promise<Array|null>：成功返回本次新增的归一化通知，失败返回 null；
   * 请求序号防止“加载更多”与重置并发时旧响应覆盖新列表。
   */
  loadNotificationList(reset) {
    const isReset = reset !== false
    if (!isReset && (this.data.notificationLoading || this.data.notificationLoadingMore || !this.data.notificationHasMore)) {
      return Promise.resolve(null)
    }
    if (isReset) {
      this._notificationSeq = (this._notificationSeq || 0) + 1
    } else if (!this._notificationSeq) {
      this._notificationSeq = 1
    }
    const seq = this._notificationSeq
    const nextPage = isReset ? 1 : (this.data.notificationPage || 1) + 1
    if (isReset) {
      this.setData({ notificationLoading: true, notificationLoadingMore: false })
    } else {
      this.setData({ notificationLoadingMore: true })
    }
    return requestPage({
      url: '/notifications/page',
      data: { pageNum: nextPage, pageSize: NOTIFICATION_PAGE_SIZE }
    }).then(page => {
      if (this._notificationSeq !== seq) return null
      const normalized = normalizeNotifications(page.list)
      const list = isReset ? normalized : this.data.notificationList.concat(normalized)
      this.setData({
        notificationList: list,
        notificationPage: page.pageNum,
        notificationHasMore: !!page.hasMore,
        notificationLoading: false,
        notificationLoadingMore: false
      })
      return normalized
    }).catch(() => {
      if (this._notificationSeq !== seq) return null
      this.setData({ notificationLoading: false, notificationLoadingMore: false })
      return null
    })
  },

  /** 加载更多通知（失败保留当前列表与 hasMore，可再次点击重试） */
  loadMoreNotifications() {
    return this.loadNotificationList(false)
  },

  /**
   * 通知列表加载成功后再标已读；read-all 失败不阻断列表，未读角标保留。
   * 无论成功失败都以 /notifications/unread-count 刷新角标（成功时先清零）。
   */
  markNotificationsRead() {
    return request({ url: '/notifications/read-all', method: 'PUT' }).then(() => {
      this.setData({ hasUnread: false })
      this.checkUnread()
      return true
    }).catch(() => {
      this.checkUnread()
      return false
    })
  },

  /** 进入通知 Tab（含“我的→通知中心”）：重置第一页并展示，然后再标已读 */
  openNotifications() {
    return this.loadNotificationList(true).then(list => {
      if (list === null) {
        // 列表请求失败：不标已读，保留未读角标
        this.checkUnread()
        return []
      }
      return this.markNotificationsRead()
    })
  },

  /** 未读数走轻量接口，不再为了判断未读拉全量通知列表 */
  checkUnread() {
    return request({ url: '/notifications/unread-count' }).then(count => {
      const unread = Number(count) || 0
      this.setData({ hasUnread: unread > 0 })
      return unread
    }).catch(() => {})
  },

  /**
   * 教练可读场地列表：GET /coach/venues（仅启用、不分页）。
   * 原 /admin/venues 需要 admin 角色，教练调用 403 导致无法新增排课。
   */
  loadVenues() {
    request({ url: '/coach/venues' }).then(list => {
      const venues = Array.isArray(list) ? list : []
      const patch = { venues }
      // 已选场地被停用/删除后清空选择，避免表单显示与提交不一致
      if (this.data.formVenueId && !venues.some(v => Number(v.id) === Number(this.data.formVenueId))) {
        patch.formVenueId = 0
        patch.venueNameDisplay = ''
      }
      this.setData(patch)
    }).catch(() => {})
  },

  loadSchedules() {
    const seq = (this._scheduleSeq || 0) + 1
    this._scheduleSeq = seq
    this.setData({ loading: true, schedulesLoadingMore: false })
    requestPage({
      url: '/coach/schedules',
      data: { date: this.data.currentDate, pageNum: 1, pageSize: PAGE_SIZE }
    }).then(page => {
      if (this._scheduleSeq !== seq) return
      this.setData({
        schedules: page.list,
        loading: false,
        schedulesPage: page.pageNum,
        schedulesHasMore: !!page.hasMore
      })
    }).catch(() => {
      if (this._scheduleSeq !== seq) return
      this.setData({ schedules: [], loading: false, schedulesLoadingMore: false, schedulesHasMore: false })
    })
  },

  loadMoreSchedules() {
    if (this.data.loading || this.data.schedulesLoadingMore || !this.data.schedulesHasMore) return
    const seq = this._scheduleSeq
    const nextPage = (this.data.schedulesPage || 1) + 1
    this.setData({ schedulesLoadingMore: true })
    requestPage({
      url: '/coach/schedules',
      data: { date: this.data.currentDate, pageNum: nextPage, pageSize: PAGE_SIZE }
    }).then(page => {
      if (this._scheduleSeq !== seq) return
      this.setData({
        schedules: this.data.schedules.concat(page.list),
        schedulesPage: page.pageNum,
        schedulesHasMore: !!page.hasMore,
        schedulesLoadingMore: false
      })
    }).catch(() => {
      if (this._scheduleSeq !== seq) return
      this.setData({ schedulesLoadingMore: false })
    })
  },

  loadBookings() {
    const seq = (this._bookingSeq || 0) + 1
    this._bookingSeq = seq
    this.setData({ loading: true, bookingsLoadingMore: false })
    requestPage({
      url: '/coach/bookings',
      data: { date: this.data.currentDate, pageNum: 1, pageSize: PAGE_SIZE }
    }).then(page => {
      if (this._bookingSeq !== seq) return
      this.setData({
        bookings: page.list,
        loading: false,
        bookingsPage: page.pageNum,
        bookingsHasMore: !!page.hasMore
      })
    }).catch(() => {
      if (this._bookingSeq !== seq) return
      this.setData({ bookings: [], loading: false, bookingsLoadingMore: false, bookingsHasMore: false })
    })
  },

  loadMoreBookings() {
    if (this.data.loading || this.data.bookingsLoadingMore || !this.data.bookingsHasMore) return
    const seq = this._bookingSeq
    const nextPage = (this.data.bookingsPage || 1) + 1
    this.setData({ bookingsLoadingMore: true })
    requestPage({
      url: '/coach/bookings',
      data: { date: this.data.currentDate, pageNum: nextPage, pageSize: PAGE_SIZE }
    }).then(page => {
      if (this._bookingSeq !== seq) return
      this.setData({
        bookings: this.data.bookings.concat(page.list),
        bookingsPage: page.pageNum,
        bookingsHasMore: !!page.hasMore,
        bookingsLoadingMore: false
      })
    }).catch(() => {
      if (this._bookingSeq !== seq) return
      this.setData({ bookingsLoadingMore: false })
    })
  },

  // ====== Tab切换 ======
  switchTab(e) {
    const tab = e.currentTarget.dataset.tab
    this.setData({ activeTab: tab })
    if (tab === 'schedules') {
      this.loadVenues()
      this.loadSchedules()
      this.checkUnread()
    } else if (tab === 'bookings') {
      this.loadBookings()
      this.checkUnread()
    } else if (tab === 'profile') {
      this.loadProfile()
      this.checkUnread()
    } else if (tab === 'notification') {
      this.openNotifications()
    }
  },

  // ====== 日期切换 ======
  onDateChange(e) {
    this.setData({ currentDate: e.detail.value }, () => {
      if (this.data.activeTab === 'schedules') this.loadSchedules()
      else if (this.data.activeTab === 'bookings') this.loadBookings()
    })
  },

  // ====== 排课管理 ======
  toggleAddForm() {
    const open = !this.data.showAddForm
    if (open) {
      // 打开表单时重置为干净状态；日期默认跟随当前列表日期
      this.setData({
        showAddForm: true,
        formDate: this.data.currentDate || this.data.formDate,
        formStart: '',
        formEnd: '',
        formVenueId: 0,
        venueNameDisplay: ''
      })
      this.loadVenues()
    } else {
      this.setData({
        showAddForm: false,
        formStart: '',
        formEnd: '',
        formVenueId: 0,
        venueNameDisplay: ''
      })
    }
  },

  onFormDate(e) { this.setData({ formDate: e.detail.value }) },
  onFormStart(e) { this.setData({ formStart: e.detail.value }) },
  onFormEnd(e) { this.setData({ formEnd: e.detail.value }) },
  onFormVenue(e) {
    const idx = parseInt(e.detail.value, 10)
    const venue = this.data.venues[idx]
    this.setData({ formVenueId: venue ? venue.id : 0, venueNameDisplay: venue ? venue.name : '' })
  },

  submitSchedule() {
    if (this.data.submitting) return
    const { formStart, formEnd, formVenueId } = this.data
    const formDate = this.data.formDate || this.data.currentDate
    if (!formDate || !formStart || !formEnd || !formVenueId) {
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
      // 新增成功：列表日期同步为表单日期，并完整重置表单（含场地显示）
      this.setData({
        showAddForm: false,
        submitting: false,
        currentDate: formDate,
        formDate,
        formStart: '',
        formEnd: '',
        formVenueId: 0,
        venueNameDisplay: ''
      })
      this.loadSchedules()
    }).catch(() => {
      this.setData({ submitting: false })
    })
  },

  toggleSchedule(e) {
    const id = parseInt(e.currentTarget.dataset.id, 10)
    const schedule = this.data.schedules.find(s => Number(s.id) === id)
    if (!schedule) return
    const enable = Number(schedule.status) !== 1
    request({
      url: `/coach/schedule/${id}/toggle?enable=${enable}`,
      method: 'PUT'
    }).then(() => {
      wx.showToast({ title: enable ? '已启用' : '已禁用', icon: 'success' })
      this.loadSchedules()
    }).catch(() => {})
  },

  deleteSchedule(e) {
    const id = parseInt(e.currentTarget.dataset.id, 10)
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
          }).catch(() => {})
        }
      }
    })
  },

  // ====== 预约管理 ======
  confirmBooking(e) {
    const id = parseInt(e.currentTarget.dataset.id, 10)
    wx.showModal({
      title: '接收预约',
      content: '确认接收该预约？（将扣除学生1课时）',
      success: (res) => {
        if (res.confirm) {
          request({ url: `/coach/confirm/${id}`, method: 'POST' }).then(() => {
            wx.showToast({ title: '已接收', icon: 'success' })
            this.loadBookings()
            this.checkUnread()
          }).catch(() => {})
        }
      }
    })
  },

  rejectBooking(e) {
    const id = parseInt(e.currentTarget.dataset.id, 10)
    wx.showModal({
      title: '拒绝预约',
      content: '确定拒绝该预约吗？',
      success: (res) => {
        if (res.confirm) {
          request({ url: `/coach/reject/${id}`, method: 'POST' }).then(() => {
            wx.showToast({ title: '已拒绝', icon: 'success' })
            this.loadBookings()
            this.checkUnread()
          }).catch(() => {})
        }
      }
    })
  },

  handleLeave(e) {
    const id = parseInt(e.currentTarget.dataset.id, 10)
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
            this.checkUnread()
          }).catch(() => {})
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
            // 清空后重置列表并同步未读数
            this.setData({
              notificationList: [],
              notificationPage: 1,
              notificationHasMore: false,
              hasUnread: false
            })
            this.loadNotificationList(true)
            this.checkUnread()
          }).catch(() => {})
        }
      }
    })
  },

  // ====== 修改昵称 ======
  goToNotifications() {
    this.setData({ activeTab: 'notification' })
    this.openNotifications()
  },

  editNickname() {
    wx.showModal({
      title: '修改昵称',
      editable: true,
      placeholderText: '请输入新昵称',
      success: (res) => {
        if (!res.confirm) return
        const nickname = String(res.content || '').trim()
        if (!nickname) {
          wx.showToast({ title: '请输入新昵称', icon: 'none' })
          return
        }
        if (nickname.length > 50) {
          wx.showToast({ title: '昵称不能超过 50 个字', icon: 'none' })
          return
        }
        request({
          url: '/auth/profile?nickname=' + encodeURIComponent(nickname),
          method: 'POST'
        }).then(() => {
          wx.showToast({ title: '昵称已更新', icon: 'success' })
          this.loadProfile()
        }).catch(() => {})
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
          // 调后端登出（失败也继续）→ 清 storage → 断 WS → reLaunch 登录页
          session.logout()
        }
      }
    })
  },

  // WebSocket消息自动刷新
  onWebSocketMessage(msg) {
    const type = msg && msg.type
    if (type === 'BOOKING_NEW' || type === 'LEAVE_NEW' || type === 'LEAVE_AUTO_APPROVED') {
      if (this.data.activeTab === 'bookings') this.loadBookings()
      if (this.data.activeTab === 'schedules') this.loadSchedules()
    }
    if (this.data.activeTab === 'notification') {
      // 在通知 Tab 收到 WS：重置第一页列表 + 标已读 + 刷新未读
      this.openNotifications()
    } else {
      this.checkUnread()
    }
  },

  onPullDownRefresh() {
    this.refreshCurrentTab()
    // 通知 Tab 的 openNotifications 已负责 read-all 与未读刷新，避免并发覆盖
    if (this.data.activeTab !== 'notification') this.checkUnread()
    wx.stopPullDownRefresh()
  }
})
