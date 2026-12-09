/** 路由中的应用必须属于已加载的应用列表，否则回退到第一个可选应用。 */
export function selectAppId(apps: { appId: string }[], requested: unknown): string {
  if (typeof requested === 'string' && apps.some(app => app.appId === requested)) {
    return requested
  }
  return apps[0]?.appId || ''
}
