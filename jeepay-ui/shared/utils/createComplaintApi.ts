/** 宿主传入各自请求实例，商户端与运营端不共享登录态。 */
export function createComplaintApi(request: any, base: string) {
  const call = (path: string, method = 'GET', data?: any) => request.request({ url: base + path, method, ...(method === 'GET' ? { params: data } : { data }) }, true, true, false)
  return {
    list: (params: any) => call('', 'GET', params), options: () => call('/options'),
    detail: (id: number) => call(`/${id}`), task: (id: number) => call(`/tasks/${id}`),
    sync: (data: any) => call('/sync', 'POST', data),
    action: (id: number, action: string, data: any) => call(`/${id}/${action}`, 'POST', data),
    assignees: () => call('/assignees'),
    upload: (id: number, file: File, requestKey: string) => {
      const form = new FormData(); form.append('file', file); form.append('requestKey', requestKey)
      return call(`/${id}/attachments`, 'POST', form)
    },
    attachment: async (id: number, file: number) => {
      const response = await request.request({ url: `${base}/${id}/attachments/${file}`, method: 'GET', responseType: 'blob' }, false, false, false)
      if (!(response.data instanceof Blob) || !response.data.type.startsWith('image/')) throw new Error('图片预览失败或无权访问')
      return response.data
    },
  }
}
