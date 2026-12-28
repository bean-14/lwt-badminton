const { BASE_URL } = require('./config')
const { getToken, clearSessionStorage, forceReLogin } = require('./session')
const { formatDateTime } = require('./util')

const BASE_RECONNECT_DELAY = 5000
const MAX_RECONNECT_DELAY = 30000
const HEARTBEAT_INTERVAL = 10000
// 服务端认证失败 ERROR 帧文案（JwtChannelInterceptor 返回 "JWT authentication failed"）
const AUTH_ERROR_PATTERN = /(jwt|token|auth|unauthor|expired|invalid|1004|1005|401)/i

let socketTask = null
let reconnectTimer = null
let heartbeatTimer = null
let reconnectAttempts = 0
let stompConnected = false
// 当前这条连接上已发送的 SUBSCRIBE：destination -> subscription id
let subscribedDests = {}
let subSeq = 0
let manualClose = false
// 消息回调：destination -> callback。断线重连后据此自动恢复订阅。
const subscriptions = {}

// 通知本地缓存（仅作本地记录，页面列表以 GET /notifications 为准）
let notificationList = []
try {
  const saved = wx.getStorageSync('notifications')
  if (Array.isArray(saved)) notificationList = saved
} catch (_) {}

function saveNotifications() {
  try {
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
  const parts = String(data || '').split('\n')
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
  try {
    task.send({ data, fail: () => {} })
  } catch (_) {}
}

function clearHeartbeat() {
  if (heartbeatTimer) {
    clearInterval(heartbeatTimer)
    heartbeatTimer = null
  }
}

function clearReconnect() {
  if (reconnectTimer) {
    clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
}

/** 指数退避：5s → 10s → 20s → 30s 封顶，无限重试（重新连上后计数清零） */
function scheduleReconnect() {
  if (reconnectTimer) return
  if (manualClose || !getToken()) return
  const delay = Math.min(BASE_RECONNECT_DELAY * Math.pow(2, reconnectAttempts), MAX_RECONNECT_DELAY)
  reconnectAttempts += 1
  reconnectTimer = setTimeout(() => {
    reconnectTimer = null
    if (!manualClose && getToken()) connect()
  }, delay)
}

function connect() {
  const token = getToken()
  if (!token) return
  // 已有连接/正在连接，不重复创建
  if (socketTask) return

  manualClose = false
  clearReconnect()

  const wsUrl = BASE_URL.replace(/^http/, 'ws') + '/ws-native'
  let task = null
  try {
    task = wx.connectSocket({ url: wsUrl })
  } catch (err) {
    console.error('[WS] connectSocket failed:', err)
    scheduleReconnect()
    return
  }
  socketTask = task
  subscribedDests = {}
  let buffer = ''
  console.log('[WS] connecting:', wsUrl)

  task.onOpen(() => {
    if (socketTask !== task) return
    console.log('[WS] connected')
    // 连接建立即视为恢复，重置退避计数，避免历史失败累计导致下次长等待
    reconnectAttempts = 0
    const latestToken = getToken()
    const authHeader = latestToken ? 'Authorization:Bearer ' + latestToken : ''
    safeSend(task, stompFrame('CONNECT', 'accept-version:1.2\nhost:localhost' + (authHeader ? '\n' + authHeader : '')))
  })

  task.onMessage(res => {
    if (socketTask !== task) return
    // iOS WebSocket 会过滤掉 \0 终止符，这里补上
    buffer += res.data + '\0'
    let guard = 0
    while (buffer.includes('\0') && guard < 100) {
      guard++
      const idx = buffer.indexOf('\0')
      const frame = buffer.substring(0, idx + 1)
      buffer = buffer.substring(idx + 1)
      handleFrame(frame, task)
    }
  })

  task.onError(err => {
    if (socketTask !== task) return
    console.log('[WS] error:', (err && err.errMsg) || err)
    // 一般随后会触发 onClose；若没有，由 onClose 负责重连
  })

  task.onClose(() => {
    console.log('[WS] closed')
    // 只清理当前 task 的全局状态，避免旧连接晚到的 onClose 把新连接清掉
    if (socketTask !== task) return
    socketTask = null
    stompConnected = false
    subscribedDests = {}
    clearHeartbeat()
    if (manualClose || !getToken()) return
    scheduleReconnect()
  })
}

function doSubscribe(destination, task) {
  const t = task || socketTask
  if (!t || !stompConnected) return
  if (subscribedDests[destination]) return
  const id = 'sub-' + Date.now() + '-' + (++subSeq)
  subscribedDests[destination] = id
  safeSend(t, stompFrame('SUBSCRIBE', 'id:' + id + '\ndestination:' + destination))
}

function doUnsubscribe(destination, task) {
  const t = task || socketTask
  if (!t || !stompConnected) {
    delete subscribedDests[destination]
    return
  }
  const id = subscribedDests[destination]
  if (!id) return
  delete subscribedDests[destination]
  safeSend(t, stompFrame('UNSUBSCRIBE', 'id:' + id))
}

function handleFrame(raw, task) {
  if (socketTask !== task) return
  const frame = parseStompFrame(raw)
  if (frame.command === 'CONNECTED') {
    console.log('[WS] STOMP connected')
    stompConnected = true
    reconnectAttempts = 0
    subscribedDests = {}
    clearHeartbeat()
    heartbeatTimer = setInterval(() => {
      if (socketTask === task && stompConnected) safeSend(task, '\n')
    }, HEARTBEAT_INTERVAL)
    // 重连后恢复全部订阅
    Object.keys(subscriptions).forEach(dest => doSubscribe(dest, task))
  } else if (frame.command === 'MESSAGE') {
    const dest = frame.headers['destination'] || frame.headers['Destination']
    const cb = subscriptions[dest]
    if (typeof cb === 'function') {
      let payload = null
      try {
        payload = JSON.parse(frame.body)
      } catch (_) {
        return
      }
      console.log('[WS] msg received:', frame.body.substring(0, 100))
      try {
        cb(payload)
      } catch (err) {
        console.error('[WS] message handler error:', err)
      }
    }
  } else if (frame.command === 'ERROR') {
    handleErrorFrame(frame, task)
  }
}

function handleErrorFrame(frame, task) {
  const headers = frame.headers || {}
  const text = [headers.message, headers.error, headers['content-type'], frame.body]
    .filter(Boolean)
    .join(' ')
  console.error('[WS] ERROR frame:', text)
  if (AUTH_ERROR_PATTERN.test(text)) {
    // 认证失败：清会话 + 断开（不再重连）+ 回登录页
    clearHeartbeat()
    clearReconnect()
    if (socketTask === task) {
      socketTask = null
      stompConnected = false
      subscribedDests = {}
      try {
        task.close({ code: 1000 })
      } catch (_) {}
    }
    forceReLogin('登录已过期，请重新登录')
    return
  }
  // ERROR 文案不明确时，用 /auth/info 校验当前 token 是否仍有效（避免带失效 token 无限重连）
  try {
    const { request } = require('./request')
    request({ url: '/auth/info', showError: false, skipAuthRedirect: true }).catch(err => {
      if (err && err.unauthorized) {
        forceReLogin('登录已过期，请重新登录')
      }
    })
  } catch (_) {}
}

function subscribe(destination, callback) {
  if (!destination || typeof callback !== 'function') return
  subscriptions[destination] = callback
  // 已连接且该目的地尚未在当前连接上订阅时才发送 SUBSCRIBE；
  // 重复调用仅替换回调（登录切账号/页面重入不会重复订阅）。
  if (stompConnected && !subscribedDests[destination]) {
    doSubscribe(destination, socketTask)
  }
}

function unsubscribe(destination) {
  delete subscriptions[destination]
  doUnsubscribe(destination, socketTask)
}

/** 清空当前连接/定时器/订阅，重置退避计数；用于登出、401、切换账号 */
function disconnect() {
  manualClose = true
  clearReconnect()
  clearHeartbeat()
  const task = socketTask
  socketTask = null
  stompConnected = false
  reconnectAttempts = 0
  subscribedDests = {}
  Object.keys(subscriptions).forEach(k => delete subscriptions[k])
  try {
    safeSend(task, stompFrame('DISCONNECT'))
    if (task) task.close({ code: 1000, reason: 'client disconnect' })
  } catch (_) {}
}

/** 回前台 / 进入首页时调用：未连接且有 token 则恢复订阅并重连 */
function ensureConnected() {
  if (!getToken()) return
  if (socketTask) {
    if (!Object.keys(subscriptions).length) subscribeNotifications()
    return
  }
  subscribeNotifications()
  connect()
}

function isConnected() {
  return !!socketTask && stompConnected
}

function subscribeNotifications(callback) {
  let userId = ''
  let userType = ''
  try {
    userId = wx.getStorageSync('userId')
    userType = wx.getStorageSync('userType')
  } catch (_) {}
  if (!userId || !userType) return

  const notify = msg => {
    if (!msg) return
    const titles = {
      BOOKING_NEW: '新预约通知',
      BOOKING_CONFIRMED: '预约已确认',
      BOOKING_REJECTED: '预约被拒绝',
      LEAVE_NEW: '学生请假申请',
      LEAVE_AUTO_APPROVED: '学生提前请假',
      LEAVE_APPROVED: '请假已批准',
      LEAVE_REJECTED: '请假被拒绝'
    }
    const contents = {
      BOOKING_NEW: msg.studentName ? '学生 ' + msg.studentName + ' 预约了课程' : '',
      BOOKING_CONFIRMED: msg.coachName ? '教练 ' + msg.coachName + ' 已确认预约' : '',
      BOOKING_REJECTED: '教练拒绝了您的预约',
      LEAVE_NEW: msg.studentName ? '学生 ' + msg.studentName + ' 申请请假' : '',
      LEAVE_AUTO_APPROVED: msg.studentName ? '学生 ' + msg.studentName + ' 已提前请假，课程已取消并退还 1 课时' : '有学生提前请假，课程已取消并退还 1 课时',
      LEAVE_APPROVED: '您的请假已通过',
      LEAVE_REJECTED: '您的请假被拒绝'
    }
    const title = msg.title || titles[msg.type] || '新消息'
    const content = contents[msg.type] || msg.message || ''
    wx.showModal({ title, content, showCancel: false })

    notificationList.push({
      title,
      content,
      time: formatDateTime(new Date()),
      type: msg.type,
      bookingId: msg.bookingId
    })
    saveNotifications()

    // 自动刷新当前页面的数据 / 通知 / 未读
    try {
      const pages = getCurrentPages() || []
      const cur = pages[pages.length - 1]
      if (cur && typeof cur.onWebSocketMessage === 'function') {
        cur.onWebSocketMessage(msg)
      }
    } catch (err) {
      console.error('[WS] refresh page error:', err)
    }
    if (typeof callback === 'function') callback(msg)
  }

  let destination = ''
  if (userType === 'admin') {
    // 管理员通知：仅订阅自己的 /topic/admin/{userId}（后端校验归属）
    destination = '/topic/admin/' + userId
  } else if (userType === 'coach') {
    destination = '/topic/coach/' + userId
  } else if (userType === 'student') {
    destination = '/topic/student/' + userId
  }
  if (!destination) return

  // 同一个连接上只保留当前账号的频道回调，避免切换账号后旧订阅残留
  Object.keys(subscriptions).forEach(dest => {
    if (dest !== destination && /^\/topic\/(student|coach|admin)\//.test(dest)) {
      delete subscriptions[dest]
    }
  })
  subscribe(destination, notify)
}

function getNotifications() {
  return notificationList.slice().reverse()
}

function clearNotifications() {
  notificationList = []
  try {
    wx.setStorageSync('notifications', [])
  } catch (_) {}
}

module.exports = {
  connect,
  disconnect,
  ensureConnected,
  isConnected,
  subscribe,
  unsubscribe,
  subscribeNotifications,
  getNotifications,
  clearNotifications,
  // 供自动化测试/静态检查观察内部状态
  _getState: () => ({ socketTask, stompConnected, reconnectAttempts })
}
