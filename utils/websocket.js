const { BASE_URL } = require('./request')

let socketTask = null
let reconnectTimer = null
let heartbeatTimer = null
let reconnectAttempts = 0
let stompConnected = false
const MAX_RECONNECT = 5

// 通知列表（内存 + 本地存储）
let notificationList = []
try {
  const saved = wx.getStorageSync('notifications')
  if (saved) notificationList = saved
} catch (_) {}

function saveNotifications() {
  try {
    // 保留最近50条
    wx.setStorageSync('notifications', notificationList.slice(-50))
  } catch (_) {}
}

function stompFrame(command, headers = '', body = '') {
  let frame = command + '\n'
  if (headers) frame += headers + '\n'
  frame += '\n'
  if (body) frame += body
  frame += '\0'
  return frame
}

function parseStompFrame(data) {
  const parts = data.split('\n')
  const command = parts[0]
  const headers = {}
  let i = 1
  for (; i < parts.length; i++) {
    if (parts[i] === '') break
    const idx = parts[i].indexOf(':')
    if (idx > 0) {
      headers[parts[i].substring(0, idx).trim()] = parts[i].substring(idx + 1).trim()
    }
  }
  const body = parts.slice(i + 1).join('\n').replace(/\0$/, '')
  return { command, headers, body }
}

function safeSend(task, data) {
  if (!task) return
  task.send({ data, fail: () => {} })
}

function connect() {
  const token = wx.getStorageSync('token')
  if (!token) return

  // 已有活跃连接，不重复创建
  if (socketTask) return

  const wsUrl = BASE_URL.replace(/^http/, 'ws') + '/ws-native'
  const task = wx.connectSocket({ url: wsUrl })
  socketTask = task
  console.log('[WS] connecting:', wsUrl)

  task.onOpen(() => {
    console.log('[WS] connected')
    const token = wx.getStorageSync('token')
    const authHeader = token ? 'Authorization:Bearer ' + token : ''
    safeSend(task, stompFrame('CONNECT', 'accept-version:1.2\nhost:localhost' + (authHeader ? '\n' + authHeader : '')))
  })

  let buffer = ''
  task.onMessage((res) => {
    // iOS WebSocket 会过滤掉 \0 终止符，这里补上
    buffer += res.data + '\0'
    while (buffer.includes('\0')) {
      const idx = buffer.indexOf('\0')
      const frame = buffer.substring(0, idx + 1)
      buffer = buffer.substring(idx + 1)
      handleFrame(frame, task)
    }
  })

  task.onError((err) => { console.log('[WS] error:', err.errMsg || err) })

  task.onClose(() => {
    console.log('[WS] closed')
    stompConnected = false
    clearInterval(heartbeatTimer)
    socketTask = null
    reconnectAttempts++
    if (reconnectAttempts <= MAX_RECONNECT) {
      reconnectTimer = setTimeout(() => {
        if (wx.getStorageSync('token')) connect()
      }, 5000)
    }
  })
}

const subscriptions = {}

function handleFrame(raw, task) {
  const frame = parseStompFrame(raw)
  if (frame.command === 'CONNECTED') {
    console.log('[WS] STOMP connected')
    stompConnected = true
    heartbeatTimer = setInterval(() => {
      safeSend(task, '\n')
    }, 10000)
    Object.keys(subscriptions).forEach(dest => {
      doSubscribe(dest, task)
    })
  } else if (frame.command === 'MESSAGE') {
    console.log('[WS] msg received:', frame.body.substring(0, 100))
    const dest = frame.headers['destination']
    const cb = subscriptions[dest]
    if (cb) {
      try {
        cb(JSON.parse(frame.body))
      } catch (_) {} // eslint-disable-line no-empty
    }
  }
}

function doSubscribe(destination, task) {
  const t = task || socketTask
  if (!t) return
  const id = 'sub-' + Date.now()
  safeSend(t, stompFrame('SUBSCRIBE', 'id:' + id + '\ndestination:' + destination))
}

function subscribe(destination, callback) {
  // 已订阅过同一目的地，不再重复订阅
  if (subscriptions[destination]) return
  subscriptions[destination] = callback
  if (stompConnected) {
    doSubscribe(destination, socketTask)
  }
}

function unsubscribe(destination) {
  delete subscriptions[destination]
}

function disconnect() {
  clearTimeout(reconnectTimer)
  clearInterval(heartbeatTimer)
  const task = socketTask
  socketTask = null
  try {
    safeSend(task, stompFrame('DISCONNECT'))
    if (task) task.close()
  } catch (_) {}
  Object.keys(subscriptions).forEach(k => delete subscriptions[k])
}

function subscribeNotifications(callback) {
  const userId = wx.getStorageSync('userId')
  const userType = wx.getStorageSync('userType')
  if (!userId) return

  const notify = (msg) => {
    const titles = {
      BOOKING_NEW: '新预约通知',
      BOOKING_CONFIRMED: '预约已确认',
      BOOKING_REJECTED: '预约被拒绝',
      LEAVE_NEW: '学生请假申请',
      LEAVE_APPROVED: '请假已批准',
      LEAVE_REJECTED: '请假被拒绝'
    }
    const contents = {
      BOOKING_NEW: (msg.studentName ? '学生 ' + msg.studentName + ' 预约了课程' : ''),
      BOOKING_CONFIRMED: (msg.coachName ? '教练 ' + msg.coachName + ' 已确认预约' : ''),
      BOOKING_REJECTED: '教练拒绝了您的预约',
      LEAVE_NEW: (msg.studentName ? '学生 ' + msg.studentName + ' 申请请假' : ''),
      LEAVE_APPROVED: '您的请假已通过',
      LEAVE_REJECTED: '您的请假被拒绝'
    }
    const title = titles[msg.type] || '新消息'
    const content = contents[msg.type] || ''
    wx.showModal({ title, content, showCancel: false })
    // 保存通知
    notificationList.push({ title, content, time: new Date().toLocaleString(), type: msg.type })
    saveNotifications()
    // 自动刷新当前页面的数据
    const pages = getCurrentPages()
    const cur = pages[pages.length - 1]
    if (cur && cur.onWebSocketMessage) {
      cur.onWebSocketMessage(msg)
    }
    if (callback) callback(msg)
  }

  if (userType === 'coach') {
    subscribe('/topic/coach/' + userId, notify)
  } else if (userType === 'student') {
    subscribe('/topic/student/' + userId, notify)
  }
}

function getNotifications() {
  return notificationList.slice().reverse()
}

function clearNotifications() {
  notificationList = []
  wx.setStorageSync('notifications', [])
}

module.exports = { connect, disconnect, subscribe, unsubscribe, subscribeNotifications, getNotifications, clearNotifications }
