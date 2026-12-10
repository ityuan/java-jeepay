/** 由宿主注入请求实例，公共页面不直接依赖任一端的登录态或 store。 */
export function createApplymentApi(request: any, base: string) {
  const call = (url: string, method = 'GET', data?: any) => request.request({ url: base + url, method, ...(method === 'GET' ? { params: data } : { data }) }, true, true, false)
  return {
    list: (params: any) => call('', 'GET', params),
    schema: (ifCode = 'huifupay', id?: number) => call('/schema', 'GET', { ifCode, id }),
    definitions: () => call('/definitions'),
    channels: (appId: string) => call('/availableChannels', 'GET', { appId }),
    apps: (search: string) => call('/availableApps', 'GET', { search }),
    messages: (id: number) => call(`/${id}/channelMessages`),
    realNames: (id: number) => call(`/${id}/realNames/load`, 'POST'),
    realNameForm: (id: number, record: number) => call(`/${id}/realNames/${record}/form`),
    realNameAction: (id: number, record: number, action: string, data: any) => call(`/${id}/realNames/${record}/${action}`, 'POST', data),
    reviewAccess: () => call('/reviewAccess'),
    review: (id: number, data: any) => call(`/${id}/review`, 'POST', data),
    detail: (id: number) => call(`/${id}`),
    form: (id: number) => call(`/${id}/form`),
    create: (data: any) => call('', 'POST', data),
    update: (id: number, data: any) => call(`/${id}`, 'PUT', data),
    action: (id: number, action: string, data: any) => call(`/${id}/${action}`, 'POST', data),
    reusePreview: (id: number, appId: string) => call(`/${id}/reusePreview`, 'GET', { appId }),
    reuse: (id: number, data: any) => call(`/${id}/reuse`, 'POST', data),
    preview: (id: number) => call(`/${id}/configPreview`),
    upload: (id: number, type: string, file: File) => {
      const data = new FormData(); data.append('fileType', type); data.append('file', file)
      return call(`/${id}/materials`, 'POST', data)
    },
    material: async (id: number, material: number) => {
      const response = await request.request({ url: `${base}/${id}/materials/${material}/preview`, method: 'GET', responseType: 'blob' }, false, false, false)
      if (!(response.data instanceof Blob) || !response.data.type.startsWith('image/')) throw new Error('材料预览失败或无权访问')
      return response.data
    },
  }
}
