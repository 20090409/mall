import { reactive } from 'vue'
import { get, onUnauthorized, session, clearSession } from './api'

const savedSchool = uni.getStorageSync('xiaofu.customer.school') || null
export const s = reactive({
  route: 'home', args: {}, history: [], auth: session(), school: savedSchool,
  settings: { storeName: '校服商城', notice: '', paymentMode: 'MOCK' },
  cartCount: 0, busy: false, notice: '', pending: null
})
export const money = value => Number(value || 0).toFixed(2).replace(/\.00$/, '')
export const statusName = status => ({ UNPAID: '待付款', PAID: '待发货', SHIPPED: '待收货', COMPLETED: '已完成', CANCELLED: '已取消', REQUESTED: '待处理', APPROVED: '已同意', REJECTED: '已拒绝' }[status] || status)
export function navigate(route, args = {}, reset = false) {
  if (reset) s.history = []
  else s.history.push({ route: s.route, args: s.args })
  s.route = route; s.args = args; s.notice = ''
}
export function back() {
  const prior = s.history.pop()
  if (prior) { s.route = prior.route; s.args = prior.args; s.notice = '' }
  else navigate('home', {}, true)
}
export function tab(route) {
  if (route === 'catalog') route = 'schools'
  navigate(route, {}, true)
}
export function selectSchool(school) {
  s.school = school; uni.setStorageSync('xiaofu.customer.school', school)
  navigate('catalog', {}, true)
}
export function needAuth(route, args = {}) {
  if (s.auth?.token && s.auth?.user?.role === 'USER') return true
  s.pending = { route, args }; navigate('auth'); return false
}
export function logout() { clearSession(); s.auth = null; s.cartCount = 0; navigate('mine', {}, true) }
onUnauthorized(() => { s.auth = null; s.cartCount = 0; if (s.route !== 'auth') { s.pending = { route: s.route, args: s.args }; navigate('auth') } })
export async function refreshCount() {
  if (!s.auth?.token) { s.cartCount = 0; return }
  try { const rows = await get('/user/cart'); s.cartCount = rows.reduce((sum, row) => sum + row.quantity, 0) } catch (_) {}
}
export async function initialize() {
  try { s.settings = { ...s.settings, ...await get('/public/settings') } } catch (_) {}
  await refreshCount()
}
export async function action(fn, success) {
  if (s.busy) return
  s.busy = true; s.notice = ''
  try { const result = await fn(); if (success) uni.showToast({ title: success, icon: 'none' }); return result }
  catch (error) { s.notice = error.message; uni.showToast({ title: error.message, icon: 'none', duration: 3000 }); return null }
  finally { s.busy = false }
}
export async function confirm(content, confirmText = '确定') {
  return new Promise(resolve => uni.showModal({ title: '请确认', content, confirmText, success: result => resolve(result.confirm), fail: () => resolve(false) }))
}
export function uid() { return Date.now().toString(36) + Math.random().toString(36).slice(2, 14) }
