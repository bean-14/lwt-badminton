const { request } = require('../../utils/request')
const session = require('../../utils/session')

function shortTime(value) {
  return value ? String(value).slice(0, 5) : ''
}

function formatDateTime(value) {
  if (!value) return '-'
  return String(value).replace('T', ' ').slice(5, 16)
}

function parseDateTime(value) {
  if (!value) return null
  const d = new Date(String(value).replace('T', ' ').replace(/-/g, '/'))
  return isNaN(d.getTime()) ? null : d
}

function deadlineRemain(deadline) {
  const d = parseDateTime(deadline)
  if (!d) return ''
  const remain = d.getTime() - Date.now()
  if (remain <= 0) return '已截止'
  const hours = Math.floor(remain / 3600000)
  if (hours >= 48) return Math.floor(hours / 24) + ' 天后截止'
  if (hours >= 1) return hours + ' 小时后截止'
  return '不足 1 小时截止'
}

function signupStatusLabel(item) {
  switch (item.status) {
    case 'REGISTERED':
      return item.classId ? '已成班，待分配教练' : '已报名，待结算'
    case 'CONVERTED':
      return '已成课'
    case 'EXCLUDED':
      return '待补录'
    case 'VOIDED':
      return '未成班 / 已作废'
    case 'CANCELLED':
      return '已取消'
    default:
      return item.status || '-'
  }
}

function signupHint(item) {
  switch (item.status) {
    case 'REGISTERED':
      return item.classId
        ? '已按组别成班，等待管理员分配教练；分配前可取消报名，分配时才会扣课时'
        : '报名成功；截止后系统按组别自动成班，管理员分配教练后才扣 1 课时'
    case 'CONVERTED':
      return '已生成正式预约并扣除 1 课时，可到“我的预约”中查看'
    case 'EXCLUDED':
      return '暂未入班：' + (item.excludedReason || '课时不足或时间冲突') + '。请充值/处理后联系管理员补录或重新分配'
    case 'VOIDED':
      return '未达到最低开班人数或班级已解散，报名已作废，不扣课时'
    case 'CANCELLED':
      return '已取消报名'
    default:
      return ''
  }
}

Page({
  data: {
    activeTab: 'open',
    loading: false,
    profile: { grouped: false, groupId: null, groupName: '' },
    slots: [],
    signups: [],
    activeSignupCount: 0,
    submittingId: 0,
    cancellingId: 0
  },

  onLoad() {
    if (!session.checkRole('student')) {
      this._blocked = true
      return
    }
    wx.hideHomeButton()
  },

  onShow() {
    if (this._blocked) return
    this.loadAll()
  },

  onPullDownRefresh() {
    if (this._blocked) {
      wx.stopPullDownRefresh()
      return
    }
    this.loadAll().then(() => wx.stopPullDownRefresh()).catch(() => wx.stopPullDownRefresh())
  },

  switchTab(e) {
    const tab = e.currentTarget.dataset.tab
    if (!tab || tab === this.data.activeTab) return
    this.setData({ activeTab: tab })
  },

  onWebSocketMessage(msg) {
    if (this._blocked) return
    const type = msg && msg.type
    if (['SLOT_CLASS_FORMED', 'SLOT_VOIDED', 'SLOT_CANCELLED', 'CLASS_CONFIRMED', 'CLASS_CREDIT_SHORT'].indexOf(type) >= 0) {
      this.loadAll()
    }
  },

  loadAll() {
    this.setData({ loading: true })
    const profileP = request({ url: '/student/slotclass/profile', showError: false }).catch(() => null)
    const slotsP = request({ url: '/student/time-slots', showError: false }).catch(() => [])
    const signupsP = request({ url: '/student/signups', data: { pageNum: 1, pageSize: 100 }, showError: false }).catch(() => [])
    return Promise.all([profileP, slotsP, signupsP]).then(([profile, slots, signups]) => {
      const profileData = profile || { grouped: false, groupId: null, groupName: '' }
      const slotList = Array.isArray(slots) ? slots : []
      const signupList = Array.isArray(signups) ? signups : []
      const signedSlotIds = {}
      signupList.forEach(item => {
        if (item.status === 'REGISTERED') signedSlotIds[item.timeSlotId] = true
      })
      const slotRows = slotList.map(item => ({
        id: item.id,
        title: item.title,
        scheduleDate: item.scheduleDate,
        timeText: shortTime(item.startTime) + ' - ' + shortTime(item.endTime),
        venueName: item.venueName || '-',
        deadlineText: formatDateTime(item.signupDeadline),
        remainText: deadlineRemain(item.signupDeadline),
        signupCount: item.signupCount || 0,
        groupSignupCount: item.groupSignupCount || 0,
        minGroupSize: item.minGroupSize || 1,
        signed: !!signedSlotIds[item.id]
      }))
      const signupRows = signupList.map(item => ({
        id: item.id,
        timeSlotId: item.timeSlotId,
        timeSlotTitle: item.timeSlotTitle || '时段班课',
        scheduleDate: item.scheduleDate,
        timeText: shortTime(item.startTime) + ' - ' + shortTime(item.endTime),
        venueName: item.venueName || '-',
        status: item.status,
        statusLabel: signupStatusLabel(item),
        hint: signupHint(item),
        excludedReason: item.excludedReason || '',
        version: item.version,
        cancellable: item.status === 'REGISTERED',
        canViewBooking: !!item.coachScheduleId
      }))
      this.setData({
        profile: profileData,
        slots: slotRows,
        signups: signupRows,
        activeSignupCount: signupList.filter(x => ['REGISTERED', 'CONVERTED', 'EXCLUDED'].indexOf(x.status) >= 0).length,
        loading: false
      })
    }).catch(() => {
      this.setData({ loading: false })
      wx.showToast({ title: '加载失败，请下拉刷新重试', icon: 'none' })
    })
  },

  handleSignup(e) {
    const { id, title } = e.currentTarget.dataset
    if (!this.data.profile.grouped) {
      wx.showModal({
        title: '暂无法报名',
        content: '您尚未分组，请联系管理员在“学员分组”中设置组别后再报名。',
        showCancel: false
      })
      return
    }
    wx.showModal({
      title: '确认报名',
      content: '报名是对“' + title + '”这个时段的意向登记，不占名额、不扣课时。报名截止后系统按你的组别成班，管理员分配教练并成课时才扣 1 课时。',
      confirmText: '报名',
      success: result => {
        if (result.confirm) this.submitSignup(id)
      }
    })
  },

  submitSignup(timeSlotId) {
    if (this.data.submittingId) return
    this.setData({ submittingId: timeSlotId })
    request({
      url: `/student/time-slots/${timeSlotId}/signup`,
      method: 'POST'
    }).then(() => {
      this.setData({ submittingId: 0, activeTab: 'mine' })
      wx.showToast({ title: '报名成功', icon: 'success' })
      this.loadAll()
    }).catch(() => {
      this.setData({ submittingId: 0 })
      this.loadAll()
    })
  },

  handleCancel(e) {
    const { id, version } = e.currentTarget.dataset
    wx.showModal({
      title: '取消报名',
      content: '取消后名额释放；若已成班，班级人数会同步减少，人数归零时班级自动解散。分配教练成课后不能在这里取消，请到“我的预约”按预约规则处理。',
      confirmText: '取消报名',
      success: result => {
        if (result.confirm) this.submitCancel(id, version)
      }
    })
  },

  submitCancel(signupId, version) {
    if (this.data.cancellingId) return
    this.setData({ cancellingId: signupId })
    request({
      url: `/student/signups/${signupId}/cancel`,
      method: 'POST',
      data: { version: Number(version) }
    }).then(() => {
      this.setData({ cancellingId: 0 })
      wx.showToast({ title: '已取消报名', icon: 'success' })
      this.loadAll()
    }).catch(() => {
      this.setData({ cancellingId: 0 })
      this.loadAll()
    })
  },

  goMyBookings() {
    wx.reLaunch({ url: '/pages/index/index?tab=my-bookings' })
  }
})
