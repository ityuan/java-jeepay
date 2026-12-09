export const realNameStateLabel = (state?: string) => ({
  NOT_CHECKED: '待查询渠道实名状态', NOT_APPLIED: '渠道确认未申请', AUTO_PENDING: '业务开通已选择自动实名，待查询', SUBMITTING: '提交中', SUBMITTED: '已提交，待查询',
  UNKNOWN: '结果待核验', EDITING: '资料编辑中', AUDITING: '审核中', CONTACT_CONFIRM: '待联系人确认',
  LEGAL_CONFIRM: '待法人确认', PASSED: '实名审核通过', REJECTED: '审核驳回', FAILED: '申请失败', FROZEN: '已冻结', CANCELED: '已撤销',
} as Record<string, string>)[state || ''] || state || '尚未查询'

export const realNameAuthLabel = (state?: string) => ({
  '1': '已授权', '0': '未授权', AUTHORIZED: '已授权', UNAUTHORIZED: '未授权', CLOSED: '已销户', SMID_NOT_EXIST: '子商户号不存在',
} as Record<string, string>)[state || ''] || state || '尚未确认'

export function realNameHint(record: any) {
  if (!record.supported) return '当前场景尚未能按汇付独立实名文档支持，请向汇付核实办理方式。'
  if (record.pendingTaskId) return record.pendingAction === 'APPLY' ? '实名申请正在处理，请勿重复提交。' : '实名查询正在处理，请稍后刷新。'
  if (record.state === 'NOT_CHECKED') return '请先查询实名认证结果，确认是否已在汇付后台申请；渠道确认未申请后可核对资料并提交。'
  if (record.state === 'PASSED') return ['1', 'AUTHORIZED'].includes(record.authorizeState) ? '实名审核及授权均已确认。' : '实名审核已通过，请按渠道提示扫码完成授权；审核通过不等于授权完成。'
  if (record.state === 'FROZEN') return '当前申请已冻结，可能已有实名记录；请按返回说明扫码授权或联系汇付核验。'
  if (record.state === 'EDITING') return '渠道资料处于编辑中，需核对原实名流水后补正；请先查询或联系汇付，避免创建重复申请。'
  if (record.canApply) return record.autoApply === 'Y' ? '自动实名已明确失败或撤销，可核对并补正资料后重新提交。' : '支付业务已开通，可核对资料后提交实名认证。'
  return record.autoApply === 'Y' ? '业务开通时已选择自动实名，请先查询现有结果；未确认失败前不重复申请。' : '请查询实名状态；审核或确认中不重复提交。'
}

export function realNameSceneLabel(channel: string, scene: string) {
  const wx: Record<string, string> = { '01': '标准费率线上', '02': '标准费率线下', '03': '非盈利行业', '04': '缴费行业', '05': '保险行业', '06': '行业活动', '07': '校园餐饮', '08': 'K12', '09': '非在线教培' }
  return channel === 'WX' ? wx[scene] || `业务类型 ${scene}` : scene === '1' ? '线下扫码' : `业务场景 ${scene}`
}
export function realNameReason(value: unknown): string {
  if (value === undefined || value === null || value === '') return ''
  if (typeof value === 'string') {
    try { if (/^[\[{]/.test(value.trim())) return realNameReason(JSON.parse(value)) } catch { /* 以文本展示，不执行返回内容 */ }
    return value
  }
  if (Array.isArray(value)) return value.map(realNameReason).filter(Boolean).join('；')
  if (typeof value === 'object') {
    const item = value as Record<string, unknown>
    return [item.fail_param, item.fail_reason || item.reject_reason].filter(Boolean).map(String).join('：') || JSON.stringify(value)
  }
  return String(value)
}
