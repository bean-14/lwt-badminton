const { request } = require('../../utils/request')
const ws = require('../../utils/websocket')

Page({
  data: {
    activeTab: 'dashboard',
    loading: false,
    userInfo: {},
    notificationList: [],
    hasUnread: false,

    // 看板
    dashboard: null,
    venueStatsList: [],
    coachStatsList: [],
    venueCount: 0,
    coachCount: 0,

    // 场地
    venues: [],
    showVenueForm: false,
    venueName: '',
    venueLocation: '',
    editingVenue: null,

    // 用户
    coaches: [],
    students: [],
    userType: 'coach',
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
    statsDateRange: { start: '', end: '' }
  },

  onLoad() {
    wx.hideHomeButton()
    const now = new Date()
    const y = now.getFullYear()
    const m = String(now.getMonth()+1).padStart(2,'0')
    const d = String(now.getDate()).padStart(2,'0')
    const first = `${y}-${m}-01`
    this.setData({
      'statsDateRange.start': first,
      'statsDateRange.end': `${y}-${m}-${d}`
    })
    this.loadDashboard()
    this.loadVenues()
  },

  onShow() {
    this.checkUnread()
  },

  // ====== Tab切换 ======
  switchTab(e) {
    const tab = e.currentTarget.dataset.tab
    this.setData({ activeTab: tab })
    if (tab === 'dashboard') { this.loadDashboard(); this.checkUnread() }
    if (tab === 'venues') { this.loadVenues(); this.checkUnread() }
    if (tab === 'users') { this.loadUsers(); this.checkUnread() }
    if (tab === 'stats') { this.loadStats(); this.checkUnread() }
    if (tab === 'profile') { this.loadProfile(); this.checkUnread() }
    if (tab === 'notification') this.loadNotifications()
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
      this.setData({ hasUnread: list.some(n => !n.isRead) })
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
            this.loadNotifications()
          }).catch(() => {})
        }
      }
    })
  },

  loadProfile() {
    request({ url: '/auth/info' }).then(userInfo => {
      this.setData({ userInfo })
    }).catch(() => {})
  },

  // ====== 看板 ======
  loadDashboard() {
    this.setData({ loading: true })
    request({ url: '/admin/dashboard' }).then(data => {
      const venueStatsList = Object.entries(data.venueStats || {}).map(([name, count]) => ({ name, count }))
      const coachStatsList = Object.entries(data.coachStats || {}).map(([name, count]) => ({ name, count }))
      this.setData({
        dashboard: data, venueStatsList, coachStatsList,
        venueCount: Object.keys(data.venueStats || {}).length,
        coachCount: Object.keys(data.coachStats || {}).length,
        loading: false
      })
    }).catch(() => { this.setData({ loading: false }) })
  },

  // ====== 场地管理 ======
  loadVenues() {
    request({ url: '/admin/venues' }).then(venues => {
      this.setData({ venues })
    }).catch(() => {})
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
    const venue = this.data.venues.find(v => v.id === parseInt(e.currentTarget.dataset.id))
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
    const { venueName, venueLocation, editingVenue } = this.data
    if (!venueName) { wx.showToast({ title: '请输入场地名称', icon: 'none' }); return }
    this.setData({ loading: true })
    const url = '/admin/venue'
    const method = editingVenue ? 'PUT' : 'POST'
    const data = editingVenue ? { id: editingVenue.id, name: venueName, location: venueLocation, status: editingVenue.status } : { name: venueName, location: venueLocation }

    request({ url, method, data }).then(() => {
      wx.showToast({ title: '保存成功', icon: 'success' })
      this.setData({ showVenueForm: false, editingVenue: null, loading: false })
      this.loadVenues()
    }).catch(() => { this.setData({ loading: false }) })
  },

  deleteVenue(e) {
    const id = parseInt(e.currentTarget.dataset.id)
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
          })
        }
      }
    })
  },

  // ====== 用户管理 ======
  switchUserType(e) {
    const t = e.currentTarget.dataset.type
    this.setData({ userType: t })
    if (t === 'coach') {
      request({ url: '/admin/coaches' }).then(coaches => this.setData({ coaches }))
    } else {
      request({ url: '/admin/students' }).then(students => this.setData({ students }))
    }
  },

  loadUsers() {
    request({ url: '/admin/coaches' }).then(coaches => this.setData({ coaches }))
    request({ url: '/admin/students' }).then(students => this.setData({ students }))
  },

  toggleUserForm() {
    this.setData({
      showUserForm: !this.data.showUserForm,
      addUserForm: { username: '', password: '', nickname: '', phone: '', userType: 'coach' }
    })
  },

  onUserField(e) {
    const field = e.currentTarget.dataset.field
    this.setData({ [`addUserForm.${field}`]: e.detail.value })
  },

  onUserTypePick(e) {
    const types = ['coach', 'student', 'admin']
    this.setData({ 'addUserForm.userType': types[e.detail.value] })
  },

  submitUser() {
    const { addUserForm } = this.data
    if (!addUserForm.username || !addUserForm.password) {
      wx.showToast({ title: '用户名和密码必填', icon: 'none' }); return
    }
    this.setData({ loading: true })
    request({ url: '/admin/user', method: 'POST', data: addUserForm }).then(() => {
      wx.showToast({ title: '添加成功', icon: 'success' })
      this.setData({ showUserForm: false, loading: false })
      this.loadUsers()
    }).catch(() => { this.setData({ loading: false }) })
  },

  // 充值
  showRechargeModal(e) {
    this.setData({
      showRecharge: true,
      rechargeStudentId: parseInt(e.currentTarget.dataset.id),
      rechargeHours: ''
    })
  },

  hideRecharge() {
    this.setData({ showRecharge: false, rechargeStudentId: 0, rechargeHours: '' })
  },

  onRechargeHours(e) { this.setData({ rechargeHours: e.detail.value }) },

  submitRecharge() {
    const { rechargeStudentId, rechargeHours } = this.data
    if (!rechargeHours || parseInt(rechargeHours) <= 0) {
      wx.showToast({ title: '请输入有效课时数', icon: 'none' }); return
    }
    this.setData({ loading: true })
    request({
      url: '/admin/recharge',
      method: 'POST',
      data: { userId: rechargeStudentId, hours: parseInt(rechargeHours) }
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
    this.setData({ statsType: t })
    this.loadStats()
  },

  onStatsStart(e) { this.setData({ 'statsDateRange.start': e.detail.value }) },
  onStatsEnd(e) { this.setData({ 'statsDateRange.end': e.detail.value }) },

  loadStats() {
    const { statsType, statsDateRange } = this.data
    this.setData({ loading: true })

    const loadMap = {
      venue: () => request({ url: '/admin/stats/venue', data: statsDateRange }),
      coach: () => request({ url: '/admin/stats/coach', data: statsDateRange }),
      student: () => request({ url: '/admin/stats/student', data: statsDateRange })
    }

    loadMap[statsType]().then(data => {
      const key = `${statsType}Stats`
      this.setData({ [key]: data, loading: false })
    }).catch(() => { this.setData({ loading: false }) })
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

  onPullDownRefresh() {
    if (this.data.activeTab === 'dashboard') this.loadDashboard()
    else if (this.data.activeTab === 'venues') this.loadVenues()
    else if (this.data.activeTab === 'users') this.loadUsers()
    else if (this.data.activeTab === 'stats') this.loadStats()
    else if (this.data.activeTab === 'profile') this.loadProfile()
    wx.stopPullDownRefresh()
  }
})
