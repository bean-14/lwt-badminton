const { BASE_URL, PAGE_SIZE } = require('./config')
const { forceReLogin } = require('./session')

// 后端未登录 / 过期 / 失效：401、1004(TOKEN_EXPIRED)、1005(TOKEN_INVALID)
const UNAUTHORIZED_CODES = [401, 1004, 1005]

const ERROR_MESSAGES = {
  400: '请求参数有误',
  401: '登录已过期，请重新登录',
  403: '无权限访问',
  404: '请求的资源不存在',
  500: '服务器繁忙，请稍后重试',
  1001: '用户不存在',
  1002: '用户名已存在',
  1003: '密码错误',
  1004: '登录已过期，请重新登录',
  1005: '登录状态已失效，请重新登录',
  1006: '无权限执行该操作'
}

const NETWORK_ERROR_MSG = '网络错误，请检查网络连接'

function isUnauthorized(body, statusCode) {
  return statusCode === 401 || UNAUTHORIZED_CODES.includes(body && body.code)
}

/** 统一错误文案：后端中文业务提示优先；英文/缺失时按 code 映射为中文 */
function resolveErrorMessage(body, statusCode) {
  const code = body && body.code
  const msg = body && typeof body.msg === 'string' ? body.msg.trim() : ''
  if (isUnauthorized(body, statusCode)) return ERROR_MESSAGES[401]
  if (msg && /[\u4e00-\u9fa5]/.test(msg)) return msg
  if (code !== undefined && ERROR_MESSAGES[code]) return ERROR_MESSAGES[code]
  if (statusCode && statusCode >= 500) return '服务器繁忙，请稍后重试'
  if (code === 500 || /^system error$/i.test(msg)) return '服务器繁忙，请稍后重试'
  if (msg && !/^forbidden$/i.test(msg)) return msg
  if (statusCode === 403 || /^forbidden$/i.test(msg)) return '无权限访问'
  return '请求失败，请稍后重试'
}

/**
 * 发起请求并拿到原始 data（不解包）。
 * 选项：url, method, data, isAuth(默认 true), showError(默认 true),
 *       skipAuthRedirect(默认 false，登出时用), timeout(默认 15000)
 */
function requestRaw(options) {
  const opts = options || {}
  const {
    url,
    method = 'GET',
    data = {},
    isAuth = true,
    showError = true,
    skipAuthRedirect = false,
    timeout = 15000
  } = opts

  return new Promise((resolve, reject) => {
    const header = {}
    if (isAuth) {
      let token = ''
      try {
        token = wx.getStorageSync('token') || ''
      } catch (_) {}
      if (token) header['Authorization'] = `Bearer ${token}`
    }

    wx.request({
      url: `${BASE_URL}${url}`,
      method,
      data,
      header,
      timeout,
      success(res) {
        const statusCode = res.statusCode || 200
        // 空响应 / 非 JSON 响应兜底，保证 Promise 一定能 settle
        const body = (res.data && typeof res.data === 'object') ? res.data : {}

        // 登录失效：清会话 + 断 WS + 防抖跳登录页
        if (isUnauthorized(body, statusCode) && isAuth) {
          if (!skipAuthRedirect) {
            forceReLogin(ERROR_MESSAGES[401])
          }
          reject({
            code: body.code || 401,
            msg: ERROR_MESSAGES[401],
            unauthorized: true,
            statusCode
          })
          return
        }

        if (body.code === 200 || statusCode === 204 || statusCode === 205) {
          resolve(body.data)
          return
        }

        const err = {
          code: body.code !== undefined ? body.code : (statusCode >= 400 ? statusCode : -2),
          msg: resolveErrorMessage(body, statusCode),
          statusCode
        }
        if (showError) {
          wx.showToast({ title: err.msg, icon: 'none', duration: 2500 })
        }
        reject(err)
      },
      fail(err) {
        console.error('请求失败:', err)
        const e = { code: -1, msg: NETWORK_ERROR_MSG, networkError: true, raw: err }
        if (showError) {
          wx.showToast({ title: e.msg, icon: 'none', duration: 2500 })
        }
        reject(e)
      }
    })
  })
}

/** 普通请求：与旧行为一致，PageHelper 自动解包为 list */
function request(options) {
  return requestRaw(options).then(data => {
    if (data && typeof data === 'object' && !Array.isArray(data) && Array.isArray(data.list)) {
      return data.list
    }
    return data
  })
}

function toPageInfo(data) {
  const raw = data || {}
  let list = []
  if (Array.isArray(raw)) {
    list = raw
  } else if (Array.isArray(raw.list)) {
    list = raw.list
  }
  const pageNum = Number(raw.pageNum) > 0 ? Number(raw.pageNum) : 1
  const pageSize = Number(raw.pageSize) > 0 ? Number(raw.pageSize) : (list.length || PAGE_SIZE)
  const total = raw.total !== undefined && raw.total !== null ? Number(raw.total) : list.length
  let pages = raw.pages !== undefined && raw.pages !== null ? Number(raw.pages) : 0
  if (!pages && total > 0) pages = Math.ceil(total / pageSize)
  if (!pages) pages = 1
  return {
    list,
    total,
    pages,
    pageNum,
    pageSize,
    hasMore: pageNum < pages
  }
}

/**
 * 分页请求：返回 { list, total, pages, pageNum, pageSize, hasMore }。
 * 后端 PageHelper 的 total/pages 不再被丢弃；非分页数组响应也能兼容。
 */
function requestPage(options) {
  return requestRaw(options).then(toPageInfo)
}

module.exports = {
  request,
  requestPage,
  requestRaw,
  BASE_URL,
  PAGE_SIZE,
  UNAUTHORIZED_CODES
}
