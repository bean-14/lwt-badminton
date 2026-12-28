const { request, requestPage, PAGE_SIZE } = require('../../utils/request')
const ws = require('../../utils/websocket')
const session = require('../../utils/session')
const { normalizeNotifications, parseTimeToMinutes } = require('../../utils/util')

const ACTIVE_BOOKING_STATUSES = ['pending', 'confirmed', 'leave_pending']
// 通知列表按 10 条/页真正分页（Phase A 契约：/notifications/page，pageSize 1..100）。
// 其它业务列表仍使用 config 中的 PAGE_SIZE（当前 100），这里不改 config.js。
const NOTIFICATION_PAGE_SIZE = 10

/**
 * 两个 HH:mm / HH:mm:ss 时间段是否重叠（端点相接不算重叠）。
 * 统一换算为分钟数比较，兼容排课与预约时间一个带秒、一个不带秒的格式差异。
 */
function isTimeOverlap(aStart, aEnd, bStart, bEnd) {
  const as = parseTimeToMinutes(aStart)
  const ae = parseTimeToMinutes(aEnd)
  const bs = parseTimeToMinutes(bStart)
  const be = parseTimeToMinutes(bEnd)
  if (as === null || ae === null || bs === null || be === null) return false
  return as < be && ae > bs
}

function todayStr() {
  const today = new Date()
  return `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`
}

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
    schedulePage: 1,
    schedulesHasMore: false,
    schedulesLoadingMore: false,
    // my-bookings tab
    bookings: [],
    bookingsPage: 1,
    bookingsHasMore: false,
    bookingsLoadingMore: false,
    // 我的预约是否查看全部日期（默认今天）
    myBookingsAll: false,
    // notification tab
    notificationList: [],
    notificationPage: 1,
    notificationHasMore: false,
    notificationLoading: false,
    notificationLoadingMore: false,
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

  onLoad(options) {
    if (!session.checkRole('student')) {
      this._blocked = true
      return
    }
    wx.hideHomeButton()
    this.setData({
      currentDate: todayStr(),
      activeTab: options && options.tab === 'my-bookings' ? 'my-bookings' : 'booking'
    })
    this.loadCoaches()
  },

  onShow() {
    if (this._blocked) return
    ws.ensureConnected()
    this.refreshCurrentTab()
    if (this.data.activeTab !== 'notification') this.checkUnread()
  },

  refreshCurrentTab() {
    const tab = this.data.activeTab
    if (tab === 'booking') this.loadSchedules()
    else if (tab === 'my-bookings') this.loadMyBookings()
    else if (tab === 'notification') this.openNotifications()
    else if (tab === 'profile') this.loadProfile()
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
      this.openNotifications()
    } else if (tab === 'profile') {
      this.loadProfile()
      this.checkUnread()
    }
  },

  // ====== 未读检查 ======
  /** 未读数走轻量接口，不再为了判断未读拉全量通知列表 */
  checkUnread() {
    return request({ url: '/notifications/unread-count' }).then(count => {
      const unread = Number(count) || 0
      this.setData({ hasUnread: unread > 0 })
      return unread
    }).catch(() => {})
  },

  // ====== 预约 ======
  loadCoaches() {
    request({ url: '/student/coaches' }).then(coaches => {
      this.setData({ coaches: Array.isArray(coaches) ? coaches : [] })
    }).catch(() => {})
  },

  /**
   * 加载可预约时段 + 当前学生当日预约，用于计算按钮状态。
   * 两个请求互不阻塞：/student/bookings 失败时按钮仍然可用（不会锁死）；
   * 请求序号防止快速切换日期/教练时旧响应覆盖新数据。
   */
  loadSchedules() {
    const seq = (this._scheduleSeq || 0) + 1
    this._scheduleSeq = seq
    const date = this.data.currentDate
    const params = { date, pageNum: 1, pageSize: PAGE_SIZE }
    if (this.data.selectedCoachId > 0) {
      params.coachId = this.data.selectedCoachId
    }
    this.setData({ loading: true })
    const bookingsReq = date
      ? requestPage({ url: '/student/bookings', data: { date, pageNum: 1, pageSize: PAGE_SIZE } }).catch(() => null)
      : Promise.resolve({ list: [] })

    Promise.all([
      requestPage({ url: '/student/schedules', data: params }),
      bookingsReq
    ]).then(([schedPage, bookingPage]) => {
      if (this._scheduleSeq !== seq) return
      const bookings = bookingPage ? bookingPage.list : []
      this._scheduleBookings = bookings
      const schedules = this.enrichSchedules(schedPage.list, bookings)
      this.setData({
        schedules,
        loading: false,
        schedulesLoadingMore: false,
        schedulePage: schedPage.pageNum,
        schedulesHasMore: !!schedPage.hasMore
      })
    }).catch(() => {
      if (this._scheduleSeq !== seq) return
      // 排课请求失败：清空当前日期的旧数据，避免误展示；按钮自然不会锁死
      this._scheduleBookings = []
      this.setData({
        schedules: [],
        loading: false,
        schedulesLoadingMore: false,
        schedulePage: 1,
        schedulesHasMore: false
      })
    })
  },

  loadMoreSchedules() {
    if (this.data.loading || this.data.schedulesLoadingMore || !this.data.schedulesHasMore) return
    const seq = this._scheduleSeq
    const nextPage = (this.data.schedulePage || 1) + 1
    const params = { date: this.data.currentDate, pageNum: nextPage, pageSize: PAGE_SIZE }
    if (this.data.selectedCoachId > 0) params.coachId = this.data.selectedCoachId
    this.setData({ schedulesLoadingMore: true })
    requestPage({ url: '/student/schedules', data: params }).then(page => {
      if (this._scheduleSeq !== seq) return
      const merged = this.data.schedules.concat(this.enrichSchedules(page.list, this._scheduleBookings || []))
      this.setData({
        schedules: merged,
        schedulePage: page.pageNum,
        schedulesHasMore: !!page.hasMore,
        schedulesLoadingMore: false
      })
    }).catch(() => {
      if (this._scheduleSeq !== seq) return
      this.setData({ schedulesLoadingMore: false })
    })
  },

  /**
   * 计算每个时段对当前学生的预约状态：
   * - 同一教练 + 同一天 + 时间段重叠的有效预约 → 展示该预约状态（pending/confirmed/leave_pending）
   * - 与其他教练该时段重叠的有效预约 → 'time_conflict'（后端不允许同一学生同一时间跨教练重复预约）
   * 同一排课允许多名学生预约，因此只看当前学生自己的预约，不看 bookedCount。
   */
  enrichSchedules(schedules, bookings) {
    const activeBookings = (Array.isArray(bookings) ? bookings : []).filter(b => b && ACTIVE_BOOKING_STATUSES.includes(b.status))
    return (Array.isArray(schedules) ? schedules : []).map(s => {
      const slot = s || {}
      let status = ''
      const own = activeBookings.find(b =>
        Number(b.coachId) === Number(slot.coachId) &&
        b.scheduleDate === slot.scheduleDate &&
        isTimeOverlap(b.startTime, b.endTime, slot.startTime, slot.endTime)
      )
      if (own) {
        status = own.status
      } else {
        const conflict = activeBookings.some(b =>
          b.scheduleDate === slot.scheduleDate &&
          isTimeOverlap(b.startTime, b.endTime, slot.startTime, slot.endTime)
        )
        if (conflict) status = 'time_conflict'
      }
      return Object.assign({}, slot, { _bookingStatus: status })
    })
  },

  onDateChange(e) {
    this.setData({ currentDate: e.detail.value }, () => this.loadSchedules())
  },

  selectCoach(e) {
    const id = parseInt(e.currentTarget.dataset.id, 10) || 0
    this.setData({ selectedCoachId: id === this.data.selectedCoachId ? 0 : id }, () => this.loadSchedules())
  },

  handleBook(e) {
    if (this.data.bookingId) return
    const scheduleId = parseInt(e.currentTarget.dataset.id, 10)
    const schedule = this.data.schedules.find(s => Number(s.id) === scheduleId)
    if (!schedule) return
    if (schedule._bookingStatus) {
      wx.showToast({ title: '该时段不可重复预约', icon: 'none' })
      return
    }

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
      this.checkUnread()
    }).catch(() => {
      this.setData({ bookingId: null })
    })
  },

  // ====== 我的预约 ======
  buildBookingParams(pageNum) {
    const params = { pageNum, pageSize: PAGE_SIZE }
    // 选中“全部日期”时不传 date → 后端返回全部日期；具体日期则按 date 过滤
    if (!this.data.myBookingsAll && this.data.currentDate) {
      params.date = this.data.currentDate
    }
    return params
  },

  loadMyBookings() {
    const seq = (this._bookingSeq || 0) + 1
    this._bookingSeq = seq
    this.setData({ loading: true, bookingsLoadingMore: false })
    requestPage({ url: '/student/bookings', data: this.buildBookingParams(1) }).then(page => {
      if (this._bookingSeq !== seq) return
      this.setData({
        bookings: page.list,
        loading: false,
        bookingsPage: page.pageNum,
        bookingsHasMore: !!page.hasMore
      })
    }).catch(() => {
      if (this._bookingSeq !== seq) return
      this.setData({ loading: false, bookingsLoadingMore: false })
    })
  },

  loadMoreBookings() {
    if (this.data.loading || this.data.bookingsLoadingMore || !this.data.bookingsHasMore) return
    const seq = this._bookingSeq
    const nextPage = (this.data.bookingsPage || 1) + 1
    this.setData({ bookingsLoadingMore: true })
    requestPage({ url: '/student/bookings', data: this.buildBookingParams(nextPage) }).then(page => {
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

  onMyBookingsDateChange(e) {
    this.setData({ currentDate: e.detail.value, myBookingsAll: false }, () => this.loadMyBookings())
  },

  showAllBookings() {
    if (this.data.myBookingsAll) return
    this.setData({ myBookingsAll: true }, () => this.loadMyBookings())
  },

  handleCancel(e) {
    const id = parseInt(e.currentTarget.dataset.id, 10)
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
            this.checkUnread()
          }).catch(() => {})
        }
      }
    })
  },

  handleLeave(e) {
    const id = parseInt(e.currentTarget.dataset.id, 10)
    wx.showModal({
      title: '请假',
      editable: true,
      placeholderText: '请输入请假原因',
      success: (res) => {
        if (!res.confirm) return
        const reason = String(res.content || '').trim()
        if (!reason) {
          wx.showToast({ title: '请输入请假原因', icon: 'none' })
          return
        }
        if (reason.length > 500) {
          wx.showToast({ title: '请假原因不能超过 500 字', icon: 'none' })
          return
        }
        request({
          url: `/student/leave/${id}?reason=${encodeURIComponent(reason)}`,
          method: 'POST'
        }).then(() => {
          wx.showToast({ title: '已提交请假', icon: 'success' })
          this.loadMyBookings()
          this.checkUnread()
        }).catch(() => {})
      }
    })
  },

  // ====== 通知 ======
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

  handleClear() {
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

  // ====== 我的 ======
  loadProfile() {
    this.setData({ profileLoading: true })
    request({ url: '/student/info' }).then(userInfo => {
      const info = userInfo || {}
      this.setData({
        userInfo: info,
        hoursDisplay: info.remainingHours !== null && info.remainingHours !== undefined ? info.remainingHours : '--',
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

  switchToNotification() {
    this.setData({ activeTab: 'notification' })
    this.openNotifications()
  },

  switchToMyBookings() {
    this.setData({ activeTab: 'my-bookings' })
    this.loadMyBookings()
    this.checkUnread()
  },

  goToHistory() {
    wx.navigateTo({ url: '/pages/history/history' })
  },

  goToSlotClass() {
    wx.navigateTo({ url: '/pages/slots/slots' })
  },

  handleLogout() {
    wx.showModal({
      title: '退出登录',
      content: '确定要退出登录吗？',
      success: (res) => {
        if (res.confirm) {
          // 调后端登出（失败也继续）→ 清 storage → 断 WS → reLaunch 登录页
          session.logout()
        }
      }
    })
  },

  // ====== WebSocket ======
  onWebSocketMessage(msg) {
    const type = msg && msg.type
    const bookingRelated = ['BOOKING_CONFIRMED', 'BOOKING_REJECTED', 'LEAVE_APPROVED', 'LEAVE_REJECTED'].includes(type)
    if (bookingRelated) {
      if (this.data.activeTab === 'booking') this.loadSchedules()
      if (this.data.activeTab === 'my-bookings') this.loadMyBookings()
    }
    if (this.data.activeTab === 'notification') {
      // 在通知 Tab 收到 WS：重置第一页列表 + 标已读 + 刷新未读
      this.openNotifications()
    } else {
      this.checkUnread()
    }
  },

  onPullDownRefresh() {
    if (this.data.activeTab === 'booking') {
      this.loadSchedules()
      this.loadCoaches()
    } else if (this.data.activeTab === 'my-bookings') {
      this.loadMyBookings()
    } else if (this.data.activeTab === 'profile') {
      this.loadProfile()
    } else if (this.data.activeTab === 'notification') {
      this.openNotifications()
    }
    // 通知 Tab 的 openNotifications 已负责 read-all 与未读刷新，避免并发覆盖
    if (this.data.activeTab !== 'notification') this.checkUnread()
    wx.stopPullDownRefresh()
  }
})
