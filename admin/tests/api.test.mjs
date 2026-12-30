import test from 'node:test'
import assert from 'node:assert/strict'
import { api, getSession, setSession, query } from '../src/api.js'

const entries = new Map()
globalThis.localStorage = { getItem: key => entries.get(key) ?? null, setItem: (key, value) => entries.set(key, value), removeItem: key => entries.delete(key) }
globalThis.window = new EventTarget()

test('contract queries and bearer credentials are sent without inventing data', async () => {
  setSession({ token: 'test-admin-token', user: { role: 'ADMIN' } })
  let observed
  globalThis.fetch = async (url, options) => { observed = { url, options }; return Response.json({ code: 1, data: [] }) }
  assert.deepEqual(await api.get('/admin/products', { schoolId: 's01', keyword: '上衣', unused: '' }), [])
  assert.equal(observed.options.headers.Authorization, 'Bearer test-admin-token')
  assert.equal(new URL(observed.url, 'http://localhost').searchParams.get('keyword'), '上衣')
  assert.equal(new URLSearchParams(query({ enabled: false }).slice(1)).get('enabled'), 'false')
})
test('protected 401 clears credentials and triggers login', async () => {
  setSession({ token: 'expired' }); let expired = false
  window.addEventListener('admin:unauthorized', () => { expired = true }, { once: true })
  globalThis.fetch = async () => Response.json({ code: 0, msg: 'expired' }, { status: 401 })
  await assert.rejects(api.get('/admin/orders'), /重新登录/)
  assert.equal(getSession(), null); assert.equal(expired, true)
})
test('invalid login displays the server error without a false session-expiry event', async () => {
  let expired = false; const listener = () => { expired = true }
  window.addEventListener('admin:unauthorized', listener)
  globalThis.fetch = async () => Response.json({ code: 0, msg: '用户名或密码错误' }, { status: 401 })
  await assert.rejects(api.post('/admin/auth/login', { username: 'admin', password: 'incorrect' }), /用户名或密码错误/)
  assert.equal(expired, false); window.removeEventListener('admin:unauthorized', listener)
})
test('multipart upload leaves the boundary to fetch and uses the contracted file field', async () => {
  let observed
  globalThis.fetch = async (url, options) => { observed = { url, options }; return Response.json({ code: 1, data: { url: '/uploads/test.jpg' } }) }
  const result = await api.upload(new File(['image'], 'test.jpg', { type: 'image/jpeg' }))
  assert.equal(result.url, '/uploads/test.jpg'); assert.equal(observed.url, '/api/admin/uploads')
  assert.equal(observed.options.headers['Content-Type'], undefined); assert.equal(observed.options.body.get('file').name, 'test.jpg')
})
test('business errors, invalid responses and offline requests fail explicitly', async () => {
  globalThis.fetch = async () => Response.json({ code: 0, msg: '学校已停用' })
  await assert.rejects(api.post('/admin/products', {}), /学校已停用/)
  globalThis.fetch = async () => new Response('upstream unavailable', { status: 502 })
  await assert.rejects(api.get('/admin/statistics/summary'), /502/)
  globalThis.fetch = async () => { throw new TypeError('offline') }
  await assert.rejects(api.get('/admin/statistics/trend'), /无法连接服务/)
})
