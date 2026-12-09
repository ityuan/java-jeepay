/** Hosts supply the authenticated request implementation; selectors do not own login state. */
export const identityLookupKey = 'jeepay:identityLookup'
export function createIdentityLookup(request: any) {
  return (params: Record<string, any>) => request.request({ url: '/api/selectOptions', method: 'GET', params }, true, true, false)
}
