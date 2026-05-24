const BASE_URL = 'http://192.168.0.104:8080'

function request({ url, method = 'GET', data = {}, isAuth = true, showError = true }) {
  return new Promise((resolve, reject) => {
    const header = {}
    if (isAuth) {
      const token = wx.getStorageSync('token')
      if (token) {
        header['Authorization'] = `Bearer ${token}`
      }
    }
    wx.request({
      url: `${BASE_URL}${url}`,
      method,
      data,
      header,
      success(res) {
        if (res.data.code === 401) {
          wx.removeStorageSync('token')
          wx.removeStorageSync('userInfo')
          wx.redirectTo({ url: '/pages/login/login' })
          reject(res.data)
          return
        }
        if (res.data.code === 200) {
          resolve(res.data.data)
        } else {
          if (showError) wx.showToast({ title: res.data.msg || '请求失败', icon: 'none' })
          reject(res.data)
        }
      },
      fail(err) {
        console.error('请求失败:', err)
        wx.showToast({ title: '网络错误', icon: 'none' })
        reject(err)
      }
    })
  })
}

module.exports = { request, BASE_URL }
