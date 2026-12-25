const { requestPage, PAGE_SIZE } = require('../../utils/request')
const session = require('../../utils/session')
const { parseTimeToMinutes, splitScheduleDate } = require('../../utils/util')

/** 预计算日期徽标的日/月，避免在 WXML 中调用 split（glass-easel 下不可靠） */
function decorateRecord(record) {
  const item = record || {}
  const dm = splitScheduleDate(item.scheduleDate)
  return Object.assign({}, item, { dateDay: dm.dateDay, dateMonth: dm.dateMonth })
}

Page({
  data: {
    records: [],
    loading: false,
    loadingMore: false,
    pageNum: 1,
    hasMore: false,
    stats: { total: 0, coaches: 0, hours: '0.0' }
  },

  onLoad() {
    if (!session.checkRole('student')) {
      this._blocked = true
    }
  },

  onShow() {
    if (this._blocked) return
    this.loadHistory()
  },

  onReachBottom() {
    if (this._blocked) return
    this.loadMore()
  },

  loadHistory() {
    const seq = (this._historySeq || 0) + 1
    this._historySeq = seq
    this.setData({ loading: true, loadingMore: false })
    requestPage({
      url: '/student/history',
      data: { pageNum: 1, pageSize: PAGE_SIZE }
    }).then(page => {
      if (this._historySeq !== seq) return
      const records = page.list.map(decorateRecord)
      this.setData({
        records,
        loading: false,
        pageNum: page.pageNum,
        hasMore: !!page.hasMore
      })
      // 统计基于全部已加载记录
      this.computeStats(records)
    }).catch(() => {
      if (this._historySeq !== seq) return
      this.setData({ loading: false, loadingMore: false })
    })
  },

  loadMore() {
    if (this.data.loading || this.data.loadingMore || !this.data.hasMore) return
    const seq = this._historySeq
    const nextPage = (this.data.pageNum || 1) + 1
    this.setData({ loadingMore: true })
    requestPage({
      url: '/student/history',
      data: { pageNum: nextPage, pageSize: PAGE_SIZE }
    }).then(page => {
      if (this._historySeq !== seq) return
      const records = this.data.records.concat(page.list.map(decorateRecord))
      this.setData({
        records,
        pageNum: page.pageNum,
        hasMore: !!page.hasMore,
        loadingMore: false
      })
      this.computeStats(records)
    }).catch(() => {
      if (this._historySeq !== seq) return
      this.setData({ loadingMore: false })
    })
  },

  computeStats(records) {
    const list = Array.isArray(records) ? records : []
    const coachSet = {}
    let totalMinutes = 0
    list.forEach(r => {
      if (!r || typeof r !== 'object') return
      const coachName = r.coachName || '未知教练'
      coachSet[coachName] = true
      // 老数据 startTime/endTime 可能为 null 或格式异常：跳过该条时长，不让统计抛错
      const start = parseTimeToMinutes(r.startTime)
      const end = parseTimeToMinutes(r.endTime)
      if (start !== null && end !== null && end > start) {
        totalMinutes += (end - start)
      }
    })
    this.setData({
      stats: {
        total: list.length,
        coaches: Object.keys(coachSet).length,
        hours: (totalMinutes / 60).toFixed(1)
      }
    })
  },

  onPullDownRefresh() {
    this.loadHistory()
    wx.stopPullDownRefresh()
  }
})
