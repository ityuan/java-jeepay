const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const vm = require('node:vm')
const path = require('node:path')
const read = file => fs.readFileSync(path.join(__dirname, '../src', file), 'utf8')
function authStore(config, wayCode) {
  const items = new Map()
  const scope = { config, wayCode, module: { exports: {} }, sessionStorage: { getItem: key => items.get(key), setItem: (key, value) => items.set(key, value), removeItem: key => items.delete(key) } }
  vm.runInNewContext(read('utils/channelUserId.js').replace(/^import .*$/gm, '').replace('export default', 'module.exports ='), scope)
  return scope.module.exports
}
test('授权按订单和支付方式隔离，返回原订单可恢复，空授权不落库', () => {
  const config = { cacheToken: 'order1' }; let way = 'WX_JSAPI'
  const auth = authStore(config, { getPayWay: () => ({ wayCode: way }) })
  auth.setChannelUserId({ channelUserId: 'openid1', authToken: 'proof1' })
  assert.equal(auth.getAuthToken(), 'proof1')
  config.cacheToken = 'order2'; assert.equal(auth.getChannelUserId(), '')
  auth.setChannelUserId({ channelUserId: 'openid2', authToken: 'proof2' })
  config.cacheToken = 'order1'; assert.equal(auth.getChannelUserId(), 'openid1')
  way = 'ALI_JSAPI'; assert.equal(auth.getAuthToken(), '')
  assert.throws(() => auth.setChannelUserId({ channelUserId: null }))
  way = 'WX_JSAPI'; auth.clear(); assert.equal(auth.getAuthToken(), '')
})
test('兼容微信回调在 hash 内外的参数，只读取授权字段', () => {
  const scope = { URLSearchParams, module: { exports: {} } }
  vm.runInNewContext(read('utils/oauthCallback.js').replaceAll('export function', 'function').replaceAll('export async function', 'async function') + '\nmodule.exports = oauthCallbackParams', scope)
  const parse = scope.module.exports
  assert.equal(parse({}, '?code=outer&state=nonce').code, 'outer')
  assert.equal(parse({ code: 'inner', state: 'nonce' }, '').code, 'inner')
  assert.equal(parse({ code: ['multiple'], token: 'injected' }, '?code=outer').code, undefined)
  assert.equal(parse({ token: 'injected' }, '').token, undefined)
})
test('授权回调不能覆盖订单 token 或支付方式，下单携带服务端授权凭据', () => {
  const calls = []
  const scope = { module: { exports: {} }, config: { cacheToken: 'original-order' }, wayCode: { getPayWay: () => ({ wayCode: 'WX_JSAPI' }) }, channelUserIdUtil: { getAuthToken: () => 'server-proof' }, request: { request: value => calls.push(value) } }
  vm.runInNewContext(read('api/api.js').replace(/^import .*$/gm, '').replaceAll('export function', 'function') + '\nmodule.exports = { getChannelUserId, getPayPackage }', scope)
  scope.module.exports.getChannelUserId({ token: 'injected-order', wayCode: 'ALI_JSAPI', code: 'code', state: 'state' })
  assert.equal(calls[0].data.token, 'original-order'); assert.equal(calls[0].data.wayCode, 'WX_JSAPI')
  scope.module.exports.getPayPackage(1)
  assert.equal(calls[1].data.authToken, 'server-proof'); assert.equal(calls[1].data.channelUserId, undefined)
})

test('无 hash 的 OAuth 回调在应用启动前恢复路由，并清理外层参数', async () => {
  const scope = { URLSearchParams, module: { exports: {} } }
  vm.runInNewContext(read('utils/oauthCallback.js').replaceAll('export function', 'function').replaceAll('export async function', 'async function') + '\nmodule.exports = restoreOauthCallback', scope)
  const restore = scope.module.exports
  const config = { urlTokenName: 'jeepayToken', cacheToken: '' }
  const location = { search: '?jeepayToken=ORDER1&oauthCallback=1&code=CODE&state=NONCE', pathname: '/index.html', hash: '' }
  let target, cleaned
  const router = { replace: async value => {
    assert.equal(config.cacheToken, 'ORDER1')
    target = value
    location.hash = '#/oauth2Callback/ORDER1?code=CODE&state=NONCE'
  } }
  const history = { state: {}, replaceState: (_state, _title, url) => { cleaned = url } }
  assert.equal(await restore(router, config, location, history), true)
  assert.equal(target.name, 'Oauth2Callback'); assert.equal(target.params.jeepayToken, 'ORDER1')
  assert.equal(target.query.code, 'CODE'); assert.equal(target.query.state, 'NONCE')
  assert.equal(cleaned, '/index.html#/oauth2Callback/ORDER1?code=CODE&state=NONCE')
  target = null
  assert.equal(await restore(router, config, { search: '?code=code', pathname: '/index.html', hash: '' }, history), false)
  assert.equal(target, null)
})

test('真实 hash 路由完成回调后导航，不再携带外层旧 code/state', async () => {
  const { createRouter, createWebHashHistory } = require('vue-router')
  const prior = Object.fromEntries(['window', 'document', 'location', 'history'].map(key => [key, global[key]]))
  const location = new URL('https://cashier.example/pay/index.html?jeepayToken=ORDER1&oauthCallback=1&code=CODE&state=NONCE')
  const history = {
    state: null, length: 1,
    replaceState(state, _title, url) { this.state = state; if (url) location.href = new URL(url, location.href).href },
    pushState(state, _title, url) { this.state = state; location.href = new URL(url, location.href).href }, go() {}
  }
  global.location = location; global.history = history
  global.window = { location, history, addEventListener() {}, removeEventListener() {}, scrollX: 0, scrollY: 0 }
  global.document = { querySelector: () => null, addEventListener() {}, removeEventListener() {}, documentElement: { style: {} } }
  let hashHistory
  try {
    hashHistory = createWebHashHistory(location.pathname)
    const router = createRouter({ history: hashHistory, routes: [
      { path: '/oauth2Callback/:jeepayToken', name: 'Oauth2Callback', component: {} },
      { path: '/cashier/wxpay', name: 'CashierWxpay', component: {} }
    ] })
    const scope = { URLSearchParams, module: { exports: {} } }
    vm.runInNewContext(read('utils/oauthCallback.js').replaceAll('export function', 'function').replaceAll('export async function', 'async function') + '\nmodule.exports = restoreOauthCallback', scope)
    const config = { urlTokenName: 'jeepayToken', cacheToken: '' }
    await scope.module.exports(router, config, location, history)
    assert.equal(router.currentRoute.value.query.code, 'CODE')
    assert.equal(location.search, '')
    await router.replace({ name: 'CashierWxpay', query: { jeepayToken: config.cacheToken } })
    assert.equal(location.search, '')
    assert.equal(router.currentRoute.value.query.code, undefined)
    assert.equal(location.href.includes('state=NONCE'), false)
    assert.equal(hashHistory.base, '/pay/index.html#')
  } finally {
    hashHistory?.destroy()
    for (const [key, value] of Object.entries(prior)) if (value === undefined) delete global[key]; else global[key] = value
  }
})
