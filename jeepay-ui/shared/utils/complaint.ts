export const complaintSources = [
  { key: 'WECHAT', tab: '微信客诉' }, { key: 'ALIPAY', tab: '支付宝客诉' }, { key: 'HOTLINE_400', tab: '400客诉' },
]
const labels: Record<string, string> = {
  PENDING: '待处理', PROCESSING: '处理中', WAITING_CHANNEL: '等待渠道确认', COMPLETED: '已办结', WITHDRAWN: '用户撤诉', UNKNOWN: '结果待核验',
  QUEUED: '等待执行', RUNNING: '执行中', SUCCESS: '执行成功', FAILED: '执行失败', RESOLVED: '已人工核验',
  SYNC: '同步客诉', QUERY: '查询渠道结果', HISTORY: '查询协商历史', PICTURE: '下载投诉图片', UPLOAD: '上传举证图片',
  REPLY: '回复用户', REFUND_FEEDBACK: '反馈退款审批', COMPLETE: '反馈处理完成',
  'A-WAIT_PROCESS': '待处理', 'A-OVERDUE': '超时未处理', 'A-DROP_COMPLAIN': '用户撤诉', 'A-PROCESSED': '处理完成',
  'A-OVERDUE_PROCESSED': '超时处理完成', 'A-DROP_OVERDUE_COMPLAIN': '超时后用户撤诉', 'A-DROP_PROCESSED': '处理完成后撤诉', 'A-DROP_OVERDUE_PROCESSED': '超时处理完成后撤诉', PROCESSED: '处理完成',
}
export const complaintLabel = (key?: string) => key ? labels[key] || key : '—'
export const localStates = ['PENDING', 'PROCESSING', 'WAITING_CHANNEL', 'COMPLETED'].map(value => ({ value, label: complaintLabel(value) }))
export function channelLabel(source: string, state?: string) {
  return source === 'HOTLINE_400' ? ({ '1': '创建', '2': '催单', '3': '退回', '4': '完结', '6': '已回复' } as Record<string, string>)[state || ''] || state || '—' : complaintLabel(state)
}
export function parseComplaintArray(value: any): any[] { if (Array.isArray(value)) return value; if (typeof value === 'string') { try { const a = JSON.parse(value); return Array.isArray(a) ? a : [] } catch { return [] } } return [] }
export function complaintMedia(payload: any): string[] {
  const media = parseComplaintArray(payload?.complaint_media_list).flatMap(m => parseComplaintArray(m.media_url))
  return [...new Set([...media, ...parseComplaintArray(payload?.image_list), ...parseComplaintArray(payload?.attachment_list)])].filter(v => typeof v === 'string' && /^https:\/\//i.test(v))
}
export function complaintTime(value: any) {
  if (value == null || value === '') return '—'
  const date = new Date(typeof value === 'string' && /^\d{13}$/.test(value) ? Number(value) : value)
  if (Number.isNaN(date.getTime())) return String(value)
  return new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false }).format(date)
}
export function pictureData(value: string) {
  if (!value || value.length > 12 * 1024 * 1024 || !/^[A-Za-z0-9+/=\r\n]+$/.test(value)) throw new Error('渠道图片格式异常')
  const type = value.startsWith('/9j/') ? 'jpeg' : value.startsWith('iVBOR') ? 'png' : value.startsWith('Qk') ? 'bmp' : ''
  if (!type) throw new Error('渠道返回了不支持的图片格式')
  return `data:image/${type};base64,${value}`
}
