const SESSION_KEY = 'xiaofu_admin_session'
export function getSession() {
  try { const session = JSON.parse(localStorage.getItem(SESSION_KEY) || 'null'); return session?.token ? session : null } catch { return null }
}
export function setSession(session) { if (session) localStorage.setItem(SESSION_KEY, JSON.stringify(session)); else localStorage.removeItem(SESSION_KEY) }
export function query(params = {}) { const p = new URLSearchParams(); Object.entries(params).forEach(([k, v]) => { if (v !== '' && v != null) p.set(k, String(v)) }); return p.size ? '?' + p.toString() : '' }
export async function request(path, { method = 'GET', body, signal } = {}) {
  const headers = { Accept: 'application/json' }, token = getSession()?.token
  if (token) headers.Authorization = 'Bearer ' + token
  if (body != null && !(body instanceof FormData)) { headers['Content-Type'] = 'application/json'; body = JSON.stringify(body) }
  let response
  try { response = await fetch('/api' + path, { method, headers, body, signal }) } catch (e) { if (e.name === 'AbortError') throw e; throw new Error('无法连接服务，请确认后台服务已启动后重试。') }
  if (response.status === 401) { if (path === '/admin/auth/login') { const failure = await response.json().catch(() => null); throw new Error(failure?.msg || '用户名或密码不正确。') } setSession(null); window.dispatchEvent(new Event('admin:unauthorized')); throw new Error('登录已失效，请重新登录。') }
  let result
  try { result = await response.json() } catch { throw new Error('服务返回异常（HTTP ' + response.status + '），请稍后重试。') }
  if (!response.ok || result.code !== 1) throw new Error(result.msg || (response.status === 403 ? '没有执行此操作的权限。' : '操作失败，请重试。'))
  return result.data
}
export const api = {
  get: (path, params) => request(path + query(params)),
  post: (path, body) => request(path, { method: 'POST', body }),
  put: (path, body) => request(path, { method: 'PUT', body }),
  delete: path => request(path, { method: 'DELETE' }),
  upload: file => { const body = new FormData(); body.append('file', file); return request('/admin/uploads', { method: 'POST', body }) }
}
export const money = value => '¥' + Number(value || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
export const dateTime = value => value ? String(value).replace('T', ' ').slice(0, 19) : '—'
export const copy = value => JSON.parse(JSON.stringify(value))
export const stockStatuses = ['库存充足', '库存紧张', '缺货']
export const saleLabels = { DRAFT: '草稿', ON_SALE: '已上架', OFF_SALE: '已下架' }
export const orderLabels = { UNPAID: '待付款', PAID: '待发货', SHIPPED: '已发货', COMPLETED: '已完成', CANCELLED: '已取消' }
export const afterLabels = { REQUESTED: '待审核', APPROVED: '已同意 · 待处理', REJECTED: '已拒绝', COMPLETED: '已完成' }
