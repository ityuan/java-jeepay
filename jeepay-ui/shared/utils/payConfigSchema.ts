/** 商户 API 已按类型筛选为 mchParams；运营 API 仍返回两类独立定义。 */
export function getMerchantParamDefinitions(record: Record<string, any>): Record<string, any>[] {
  const raw = Object.prototype.hasOwnProperty.call(record, 'mchParams')
    ? record.mchParams
    : Number(record.mchType) === 1 ? record.normalMchParams : record.isvsubMchParams
  if (raw === null || raw === undefined || raw === '') {
    throw new Error('该渠道未提供适用于当前商户类型的参数定义，请检查支付接口配置')
  }
  let definitions: unknown
  try {
    definitions = typeof raw === 'string' ? JSON.parse(raw) : raw
  } catch {
    throw new Error('该渠道的商户参数定义不是有效 JSON，请检查支付接口配置')
  }
  if (!Array.isArray(definitions) || definitions.some(item => !item || typeof item.name !== 'string' || typeof item.type !== 'string')) {
    throw new Error('该渠道的商户参数定义格式错误，应为字段定义数组')
  }
  return definitions
}
