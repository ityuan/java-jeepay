// 微信回调参数可能位于 hash 路由内，也可能位于页面 URL 的查询串中。
export function oauthCallbackParams(routeQuery, search) {
  const result = {}
  const outer = new URLSearchParams(search)
  for (const key of ['code', 'auth_code', 'state']) {
    const value = routeQuery[key] ?? outer.get(key)
    if (typeof value === 'string') result[key] = value
  }
  return result
}

// 先恢复授权回调路由，再安装并挂载应用，避免被初始页面或路由守卫吞掉 code/state。
export async function restoreOauthCallback(router, config, location, history) {
  const outer = new URLSearchParams(location.search)
  const token = outer.get(config.urlTokenName)
  if (outer.get('oauthCallback') !== '1' || !token) return false
  config.cacheToken = token
  await router.replace({
    name: 'Oauth2Callback',
    params: { [config.urlTokenName]: token },
    query: oauthCallbackParams({}, location.search)
  })
  // 回调字段已转交给路由，移除外层查询串，避免刷新时再次消费同一个授权 code。
  history.replaceState(history.state, '', location.pathname + location.hash)
  return true
}
