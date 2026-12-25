// 小程序全局配置：后端地址只在这里维护，request / websocket 均引用本文件。
//
// 开发（微信开发者工具，与后端同机）：保持 http://localhost:8080
// 真机调试：改成电脑的局域网 IP（手机与电脑同一 Wi-Fi），如 http://192.168.1.10:8080，
//          并在开发者工具「详情 → 本地设置」勾选「不校验合法域名、web-view（业务域名）、TLS 版本以及 HTTPS 证书」。
// 体验版/正式版：改成已备案、已在小程序后台配置为 request 合法域名的 https 地址；
//          WebSocket 会由 BASE_URL 自动推导为 wss://，同一域名需同时配置为 socket 合法域名。
const BASE_URL = 'http://localhost:8080'

// 列表接口默认每页条数（后端 PageHelper 默认 10，前端显式调大并支持加载更多）
const PAGE_SIZE = 100

module.exports = { BASE_URL, PAGE_SIZE }
