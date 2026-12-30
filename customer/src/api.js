// 所有业务数据来自后端，客户端不计算订单应付金额或模拟交易结果。
let base = import.meta.env.VITE_API_BASE_URL || ''
// Absolute origin prevents uni-app's /shop/ router base from rewriting /api or /uploads.
// #ifdef H5
if (!base) base = window.location.origin
// #endif
// #ifdef MP-WEIXIN
if (!base) base = 'http://127.0.0.1:8088'
// #endif
base = base.replace(/\/$/, '')
export const imageURL = url => !url ? '' : /^https?:|^data:/.test(url) ? url : base + url
export const sessionKey = 'xiaofu.customer.session'
export const session = () => uni.getStorageSync(sessionKey) || null
let unauthorized = () => {}
export function onUnauthorized(callback) { unauthorized = callback }
export function clearSession() { uni.removeStorageSync(sessionKey) }
export function saveSession(data) {
  if (data?.user?.role !== 'USER') throw new Error('请使用家长用户账号登录')
  uni.setStorageSync(sessionKey, data)
  return data
}
export function request(path, method = 'GET', data) {
  const token = session()?.token
  return new Promise((resolve, reject) => {
    uni.request({
      url: base + '/api' + path, method, data, timeout: 15000,
      header: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
      success(response) {
        if (response.statusCode === 401) {
          clearSession(); unauthorized()
          reject(new Error('登录已失效，请重新登录')); return
        }
        if (response.statusCode === 403) { reject(new Error('此账号没有访问权限')); return }
        if (response.statusCode < 200 || response.statusCode >= 300 || response.data?.code !== 1) {
          reject(new Error(response.data?.msg || '服务暂时不可用，请稍后重试')); return
        }
        resolve(response.data.data)
      },
      fail() { reject(new Error('连接失败，请检查网络与后端服务后重试')) }
    })
  })
}
export const get = (path, params = {}) => {
  const query = Object.entries(params).filter(([, value]) => value !== '' && value != null)
    .map(([key, value]) => encodeURIComponent(key) + '=' + encodeURIComponent(value)).join('&')
  return request(path + (query ? '?' + query : ''))
}
export const post = (path, data = {}) => request(path, 'POST', data)
export const put = (path, data) => request(path, 'PUT', data)
export const remove = path => request(path, 'DELETE')
export const upload = filePath => {
  const token = session()?.token
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: base + '/api/user/uploads', filePath, name: 'file',
      header: { ...(token ? { Authorization: 'Bearer ' + token } : {}) },
      success(response) {
        try {
          const data = JSON.parse(response.data)
          if (response.statusCode < 200 || response.statusCode >= 300 || data?.code !== 1) { reject(new Error(data?.msg || '上传失败，请重试')); return }
          resolve(data.data)
        } catch (_) { reject(new Error('上传失败，请重试')) }
      },
      fail() { reject(new Error('上传失败，请检查网络')) }
    })
  })
}
