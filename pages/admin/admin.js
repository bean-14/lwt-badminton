const { request, requestPage, PAGE_SIZE } = require('../../utils/request')
const ws = require('../../utils/websocket')
const session = require('../../utils/session')
const { normalizeNotifications } = require('../../utils/util')

const STATS_URLS = {
  venue: '/admin/stats/venue',
  coach: '/admin/stats/coach',
  student: '/admin/stats/student'
}

const USER_PAGE_URLS = {
  coach: '/admin/coaches',
  student: '/admin/students'
}

const MAX_RECHARGE_HOURS = 999
// 通知列表按 10 条/页真正分页（Phase A 契约：/notifications/page，pageSize 1..100）。
// 其它业务列表仍使用 config 中的 PAGE_SIZE（当前 100），这里不改 config.js。
const NOTIFICATION_PAGE_SIZE = 10

Page({
  data: {
    activeTab: 'dashboard',
    loading: false,
    userInfo: {},
    notificationList: [],
    notificationPage: 1,
    notificationHasMore: false,
    notificationLoading: false,
    notificationLoadingMore: false,
    hasUnread: false,

    // 看板
    dashboard: null,
    venueStatsList: [],
    coachStatsList: [],
    venueCount: 0,
    coachCount: 0,
    studentCount: 0,
    totalBookings: 0,

    // 场地
    venues: [],
    venuesPage: 1,
    venuesHasMore: false,
    venuesLoadingMore: false,
    showVenueForm: false,
    venueName: '',
    venueLocation: '',
    editingVenue: null,

    // 用户
    coaches: [],
    students: [],
    userType: 'coach',
    coachPage: 1,
    coachHasMore: false,
    studentPage: 1,
    studentHasMore: false,
    usersLoadingMore: false,
    addUserForm: { username: '', password: '', nickname: '', phone: '', userType: 'coach' },
    showUserForm: false,
    // 充值
    rechargeStudentId: 0,
    rechargeHours: '',
    showRecharge: false,

    // 统计
    statsType: 'venue',
    venueStats: [],
    coachStats: [],
    studentStats: [],
    // 后端参数为 startDate / endDate
    statsDateRange: { startDate: '', endDate: '' }
  },

  onLoad() {
    if (!session.checkRole('admin')) {
      this._blocked = true
      return
    }
    wx.hideHomeButton()
    const now = new Date()
    const y = now.getFullYear()
    const m = String(now.getMonth() + 1).padStart(2, '0')
    const d = String(now.getDate()).padStart(2, '0')
    this.setData({
      'statsDateRange.startDate': `${y}-${m}-01`,
      'statsDateRange.endDate': `${y}-${m}-${d}`
    })
  },

  onShow() {
    if (this._blocked) return
    ws.ensureConnected()
    this.refreshCurrentTab()
    if (this.data.activeTab !== 'notification') this.checkUnread()
  },

  refreshCurrentTab() {
    const tab = this.data.activeTab
    if (tab === 'dashboard') this.loadDashboard()
    else if (tab === 'venues') this.loadVenues()
    else if (tab === 'users') this.loadUsers()
    else if (tab === 'stats') this.loadStats()
    else if (tab === 'profile') this.loadProfile()
    else if (tab === 'notification') this.openNotifications()
  },

  // ====== Tab切换 ======
  switchTab(e) {
    const tab = e.currentTarget.dataset.tab
    this.setData({ activeTab: tab })
    this.refreshCurrentTab()
    if (tab !== 'notification') this.checkUnread()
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

  /** 未读数走轻量接口，不再为了判断未读拉全量通知列表 */
  checkUnread() {
    return request({ url: '/notifications/unread-count' }).then(count => {
      const unread = Number(count) || 0
      this.setData({ hasUnread: unread > 0 })
      return unread
    }).catch(() => {})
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

  loadProfile() {
    request({ url: '/auth/info' }).then(userInfo => {
      this.setData({ userInfo: userInfo || {} })
    }).catch(() => {})
  },

  // ====== 看板 ======
  toStatsList(stats) {
    const list = Object.entries(stats || {}).map(([name, count]) => ({
      name,
      count: Number(count) || 0
    }))
    // 按 count 降序，柱状图以最大值为分母并限制 ≤100%
    list.sort((a, b) => b.count - a.count)
    const max = Math.max.apply(null, list.map(i => i.count).concat([1]))
    return list.map(i => Object.assign({}, i, {
      percent: Math.min(100, Math.round((i.count / max) * 100))
    }))
  },

  loadDashboard() {
    this.setData({ loading: true })
    request({ url: '/admin/dashboard' }).then(data => {
      const d = data || {}
      const venueStatsList = this.toStatsList(d.venueStats)
      const coachStatsList = this.toStatsList(d.coachStats)
      this.setData({
        dashboard: d,
        venueStatsList,
        coachStatsList,
        // 场地数/教练数/学生数取后端总数（含零预约），不再用统计对象 key 数量
        venueCount: d.totalVenues !== undefined && d.totalVenues !== null ? d.totalVenues : venueStatsList.length,
        coachCount: d.totalCoaches !== undefined && d.totalCoaches !== null ? d.totalCoaches : coachStatsList.length,
        studentCount: d.totalStudents !== undefined && d.totalStudents !== null ? d.totalStudents : 0,
        // 总预约数口径为“已上课”（completed）
        totalBookings: d.totalBookings !== undefined && d.totalBookings !== null ? d.totalBookings : 0,
        loading: false
      })
    }).catch(() => { this.setData({ loading: false }) })
  },

  // ====== 场地管理 ======
  loadVenues() {
    const seq = (this._venueSeq || 0) + 1
    this._venueSeq = seq
    this.setData({ venuesLoadingMore: false })
    requestPage({ url: '/admin/venues', data: { pageNum: 1, pageSize: PAGE_SIZE } }).then(page => {
      if (this._venueSeq !== seq) return
      this.setData({
        venues: page.list,
        venuesPage: page.pageNum,
        venuesHasMore: !!page.hasMore
      })
    }).catch(() => {})
  },

  loadMoreVenues() {
    if (this.data.venuesLoadingMore || !this.data.venuesHasMore) return
    const seq = this._venueSeq
    const nextPage = (this.data.venuesPage || 1) + 1
    this.setData({ venuesLoadingMore: true })
    requestPage({ url: '/admin/venues', data: { pageNum: nextPage, pageSize: PAGE_SIZE } }).then(page => {
      if (this._venueSeq !== seq) return
      this.setData({
        venues: this.data.venues.concat(page.list),
        venuesPage: page.pageNum,
        venuesHasMore: !!page.hasMore,
        venuesLoadingMore: false
      })
    }).catch(() => {
      if (this._venueSeq === seq) this.setData({ venuesLoadingMore: false })
    })
  },

  toggleVenueForm() {
    this.setData({
      showVenueForm: !this.data.showVenueForm,
      venueName: '',
      venueLocation: '',
      editingVenue: null
    })
  },

  editVenue(e) {
    const id = parseInt(e.currentTarget.dataset.id, 10)
    const venue = this.data.venues.find(v => Number(v.id) === id)
    if (!venue) return
    this.setData({
      showVenueForm: true,
      editingVenue: venue,
      venueName: venue.name,
      venueLocation: venue.location || ''
    })
  },

  onVenueName(e) { this.setData({ venueName: e.detail.value }) },
  onVenueLocation(e) { this.setData({ venueLocation: e.detail.value }) },

  saveVenue() {
    if (this.data.loading) return
    const venueName = String(this.data.venueName || '').trim()
    const venueLocation = String(this.data.venueLocation || '').trim()
    const { editingVenue } = this.data
    if (!venueName) { wx.showToast({ title: '请输入场地名称', icon: 'none' }); return }
    if (venueName.length > 50) { wx.showToast({ title: '场地名称不能超过 50 个字', icon: 'none' }); return }
    if (venueLocation.length > 100) { wx.showToast({ title: '场地位置不能超过 100 个字', icon: 'none' }); return }
    this.setData({ loading: true })
    const url = '/admin/venue'
    const method = editingVenue ? 'PUT' : 'POST'
    const data = editingVenue
      ? { id: editingVenue.id, name: venueName, location: venueLocation, status: editingVenue.status }
      : { name: venueName, location: venueLocation }

    request({ url, method, data }).then(() => {
      wx.showToast({ title: '保存成功', icon: 'success' })
      this.setData({ showVenueForm: false, editingVenue: null, loading: false, venueName: '', venueLocation: '' })
      this.loadVenues()
    }).catch(() => { this.setData({ loading: false }) })
  },

  deleteVenue(e) {
    const id = parseInt(e.currentTarget.dataset.id, 10)
    wx.showModal({
      title: '删除场地',
      content: '确定要删除该场地吗？',
      success: (res) => {
        if (res.confirm) {
          request({
            url: `/admin/venue/${id}`,
            method: 'DELETE'
          }).then(() => {
            wx.showToast({ title: '已删除', icon: 'success' })
            this.loadVenues()
          }).catch(() => {})
        }
      }
    })
  },

  // ====== 用户管理 ======
  switchUserType(e) {
    const t = e.currentTarget.dataset.type
    if (t !== 'coach' && t !== 'student') return
    this.setData({ userType: t }, () => this.loadUsers())
  },

  loadUsers() {
    const type = this.data.userType === 'student' ? 'student' : 'coach'
    const url = USER_PAGE_URLS[type]
    const seq = (this._userSeq || 0) + 1
    this._userSeq = seq
    this.setData({ usersLoadingMore: false })
    requestPage({ url, data: { pageNum: 1, pageSize: PAGE_SIZE } }).then(page => {
      if (this._userSeq !== seq) return
      if (type === 'coach') {
        this.setData({ coaches: page.list, coachPage: page.pageNum, coachHasMore: !!page.hasMore })
      } else {
        this.setData({ students: page.list, studentPage: page.pageNum, studentHasMore: !!page.hasMore })
      }
    }).catch(() => {})
  },

  loadMoreUsers() {
    if (this.data.usersLoadingMore) return
    const type = this.data.userType === 'student' ? 'student' : 'coach'
    const hasMore = type === 'coach' ? this.data.coachHasMore : this.data.studentHasMore
    if (!hasMore) return
    const seq = this._userSeq
    const nextPage = (type === 'coach' ? (this.data.coachPage || 1) : (this.data.studentPage || 1)) + 1
    this.setData({ usersLoadingMore: true })
    requestPage({ url: USER_PAGE_URLS[type], data: { pageNum: nextPage, pageSize: PAGE_SIZE } }).then(page => {
      if (this._userSeq !== seq) return
      if (type === 'coach') {
        this.setData({
          coaches: this.data.coaches.concat(page.list),
          coachPage: page.pageNum,
          coachHasMore: !!page.hasMore,
          usersLoadingMore: false
        })
      } else {
        this.setData({
          students: this.data.students.concat(page.list),
          studentPage: page.pageNum,
          studentHasMore: !!page.hasMore,
          usersLoadingMore: false
        })
      }
    }).catch(() => {
      if (this._userSeq === seq) this.setData({ usersLoadingMore: false })
    })
  },

  toggleUserForm() {
    const defaultType = this.data.userType === 'student' ? 'student' : 'coach'
    this.setData({
      showUserForm: !this.data.showUserForm,
      addUserForm: { username: '', password: '', nickname: '', phone: '', userType: defaultType }
    })
  },

  onUserField(e) {
    const field = e.currentTarget.dataset.field
    this.setData({ [`addUserForm.${field}`]: e.detail.value })
  },

  onUserTypePick(e) {
    const types = ['coach', 'student', 'admin']
    this.setData({ 'addUserForm.userType': types[e.detail.value] || 'coach' })
  },

  submitUser() {
    if (this.data.loading) return
    const form = this.data.addUserForm || {}
    const username = String(form.username || '').trim()
    const password = String(form.password || '')
    const nickname = String(form.nickname || '').trim()
    const phone = String(form.phone || '').trim()
    const userType = ['coach', 'student', 'admin'].includes(form.userType) ? form.userType : 'coach'
    if (!username || !password) {
      wx.showToast({ title: '用户名和密码必填', icon: 'none' })
      return
    }
    if (username.length < 3 || username.length > 50) {
      wx.showToast({ title: '用户名长度需为 3-50 位', icon: 'none' })
      return
    }
    if (password.length < 6 || password.length > 32) {
      wx.showToast({ title: '密码长度需为 6-32 位', icon: 'none' })
      return
    }
    if (nickname.length > 50) {
      wx.showToast({ title: '昵称不能超过 50 个字', icon: 'none' })
      return
    }
    if (phone && !/^1\d{10}$/.test(phone)) {
      wx.showToast({ title: '请输入正确的 11 位手机号', icon: 'none' })
      return
    }
    this.setData({ loading: true })
    // 字段与后端 AdminUserDTO 一致：username/password/nickname/phone/userType；密码由后端哈希，前端不传 MD5
    request({
      url: '/admin/user',
      method: 'POST',
      data: { username, password, nickname, phone, userType }
    }).then(() => {
      wx.showToast({ title: '添加成功', icon: 'success' })
      this.setData({
        showUserForm: false,
        loading: false,
        addUserForm: { username: '', password: '', nickname: '', phone: '', userType }
      })
      this.loadUsers()
    }).catch(() => { this.setData({ loading: false }) })
  },

  // 充值
  showRechargeModal(e) {
    this.setData({
      showRecharge: true,
      rechargeStudentId: parseInt(e.currentTarget.dataset.id, 10) || 0,
      rechargeHours: ''
    })
  },

  hideRecharge() {
    this.setData({ showRecharge: false, rechargeStudentId: 0, rechargeHours: '' })
  },

  onRechargeHours(e) { this.setData({ rechargeHours: e.detail.value }) },

  submitRecharge() {
    if (this.data.loading) return
    const raw = String(this.data.rechargeHours || '').trim()
    if (!/^\d+$/.test(raw)) {
      wx.showToast({ title: '请输入正整数课时', icon: 'none' })
      return
    }
    const hours = parseInt(raw, 10)
    if (hours < 1 || hours > MAX_RECHARGE_HOURS) {
      wx.showToast({ title: `课时数需为 1-${MAX_RECHARGE_HOURS} 的整数`, icon: 'none' })
      return
    }
    const { rechargeStudentId } = this.data
    if (!rechargeStudentId) {
      wx.showToast({ title: '请选择要充值的学生', icon: 'none' })
      return
    }
    this.setData({ loading: true })
    request({
      url: '/admin/recharge',
      method: 'POST',
      data: { userId: rechargeStudentId, hours }
    }).then(() => {
      wx.showToast({ title: '充值成功', icon: 'success' })
      this.hideRecharge()
      this.setData({ loading: false })
      this.loadUsers()
    }).catch(() => { this.setData({ loading: false }) })
  },

  // ====== 统计 ======
  switchStatsType(e) {
    const t = e.currentTarget.dataset.type
    if (!STATS_URLS[t]) return
    this.setData({ statsType: t })
    this.loadStats()
  },

  onStatsStart(e) {
    this.setData({ 'statsDateRange.startDate': e.detail.value }, () => this.loadStats())
  },

  onStatsEnd(e) {
    this.setData({ 'statsDateRange.endDate': e.detail.value }, () => this.loadStats())
  },

  loadStats() {
    const { statsType, statsDateRange } = this.data
    const url = STATS_URLS[statsType]
    if (!url) return
    const startDate = statsDateRange.startDate
    const endDate = statsDateRange.endDate
    if (startDate && endDate && startDate > endDate) {
      wx.showToast({ title: '开始日期不能晚于结束日期', icon: 'none' })
      return
    }
    // 后端接收 startDate / endDate（此前误传 start / end 导致过滤失效）
    const data = {}
    if (startDate) data.startDate = startDate
    if (endDate) data.endDate = endDate

    const seq = (this._statsSeq || 0) + 1
    this._statsSeq = seq
    this.setData({ loading: true })

    request({ url, data }).then(list => {
      if (this._statsSeq !== seq) return
      const rawList = Array.isArray(list) ? list : []
      const countKey = statsType === 'venue' ? 'usageCount' : 'classCount'
      const max = Math.max.apply(null, rawList.map(i => Number(i[countKey]) || 0).concat([1]))
      const enriched = rawList.map(i => Object.assign({}, i, {
        percent: Math.min(100, Math.round(((Number(i[countKey]) || 0) / max) * 100))
      }))
      const key = `${statsType}Stats`
      this.setData({ [key]: enriched, loading: false })
    }).catch(() => {
      if (this._statsSeq === seq) this.setData({ loading: false })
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

  // WebSocket：管理员频道 /topic/admin/{userId} 的 BOOKING_NEW / LEAVE_NEW / LEAVE_AUTO_APPROVED 到达后刷新
  onWebSocketMessage(msg) {
    const type = msg && msg.type
    if (type === 'BOOKING_NEW' || type === 'LEAVE_NEW' || type === 'LEAVE_AUTO_APPROVED') {
      if (this.data.activeTab === 'dashboard') this.loadDashboard()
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
    if (this.data.activeTab !== 'notification') this.checkUnread()
    wx.stopPullDownRefresh()
  },

  // 充值弹窗内层 catchtap，阻止点击内容区冒泡关闭弹窗
  noop() {}
})
