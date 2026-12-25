const formatTime = date => {
  const year = date.getFullYear()
  const month = date.getMonth() + 1
  const day = date.getDate()
  const hour = date.getHours()
  const minute = date.getMinutes()
  const second = date.getSeconds()

  return `${[year, month, day].map(formatNumber).join('/')} ${[hour, minute, second].map(formatNumber).join(':')}`
}

const formatNumber = n => {
  n = n.toString()
  return n[1] ? n : `0${n}`
}

const pad2 = n => (n < 10 ? '0' + n : '' + n)

/**
 * 把后端返回的时间（ISO 字符串 / "yyyy-MM-dd HH:mm:ss" / 时间戳 / Date）格式化为
 * "yyyy-MM-dd HH:mm"，用于通知列表展示。
 */
function formatDateTime(value) {
  if (value === null || value === undefined || value === '') return ''
  if (value instanceof Date) {
    if (isNaN(value.getTime())) return ''
    return `${value.getFullYear()}-${pad2(value.getMonth() + 1)}-${pad2(value.getDate())} ${pad2(value.getHours())}:${pad2(value.getMinutes())}`
  }
  if (typeof value === 'number') {
    const d = new Date(value)
    return isNaN(d.getTime()) ? '' : formatDateTime(d)
  }
  const str = String(value).trim()
  if (!str) return ''
  // 兼容 "2026-05-07T11:23:59"、"2026-05-07 11:23:59" 及其带毫秒/时区的形式
  const m = str.match(/^(\d{4})-(\d{1,2})-(\d{1,2})[T ](\d{1,2}):(\d{2})/)
  if (m) {
    return `${m[1]}-${pad2(Number(m[2]))}-${pad2(Number(m[3]))} ${pad2(Number(m[4]))}:${m[5]}`
  }
  // 纯日期 "yyyy-MM-dd"
  const dm = str.match(/^(\d{4})-(\d{1,2})-(\d{1,2})$/)
  if (dm) {
    return `${dm[1]}-${pad2(Number(dm[2]))}-${pad2(Number(dm[3]))}`
  }
  const d = new Date(str.replace(/-/g, '/'))
  return isNaN(d.getTime()) ? str : formatDateTime(d)
}

/** 把服务端通知（createTime）补上页面使用的 time 字段，并兜底标题/内容 */
function normalizeNotification(item) {
  const n = item || {}
  return Object.assign({}, n, {
    title: n.title || '新消息',
    content: n.content || '',
    time: formatDateTime(n.createTime || n.time)
  })
}

function normalizeNotifications(list) {
  return (Array.isArray(list) ? list : []).map(normalizeNotification)
}

/** 把 "HH:mm" / "HH:mm:ss" 转为分钟数，非法返回 null */
function parseTimeToMinutes(value) {
  if (typeof value !== 'string') return null
  const m = value.trim().match(/^(\d{1,2}):(\d{2})(?::\d{2})?$/)
  if (!m) return null
  const h = Number(m[1])
  const min = Number(m[2])
  if (h > 23 || min > 59) return null
  return h * 60 + min
}

/** 日期字符串 "yyyy-MM-dd" 预计算为月/日，避免 WXML 内调用 split（glass-easel 不可靠） */
function splitScheduleDate(value) {
  const str = typeof value === 'string' ? value : ''
  const m = str.match(/^(\d{4})-(\d{1,2})-(\d{1,2})/)
  if (!m) return { dateDay: '--', dateMonth: '--' }
  return { dateDay: pad2(Number(m[3])), dateMonth: pad2(Number(m[2])) }
}

module.exports = {
  formatTime,
  formatDateTime,
  normalizeNotification,
  normalizeNotifications,
  parseTimeToMinutes,
  splitScheduleDate
}
