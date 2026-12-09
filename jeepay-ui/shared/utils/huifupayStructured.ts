import legacyDefinitions from '../data/history/huifupay-structured-fields-20261208.json'
import { huifupayAtMccOptions } from './huifupayOptions'
export type StructuredDefinition = { label: string; type: string; fields: any[] }
export function structuredDefinition(name: string, individual = false, schema?: Record<string, any>): StructuredDefinition | undefined {
  const configured = schema ? [...(schema.BUSINESS || []), ...(schema[individual ? 'INDV' : 'ENT'] || [])].find(field => field.name === name)?.definition : undefined
  const legacy = !schema || (!schema.REALNAME && !schema.WX_MERCHANT)
  const definition = configured || (legacy ? (legacyDefinitions.BUSINESS as Record<string, StructuredDefinition>)[name] || (legacyDefinitions[individual ? 'INDV' : 'ENT'] as Record<string, StructuredDefinition>)[name] : undefined)
  if (definition && ['ali_conf_list', 'wx_conf_list'].includes(name)) {
    return { ...definition, fields: definition.fields.map(field => field.name === 'mcc'
      ? { ...field, options: huifupayAtMccOptions }
      : field) }
  }
  return definition
}
/** 严格解析容器，损坏的历史资料应提示处理，不能在编辑单个字段时静默覆盖。 */
export function parseStructured(value: unknown, type: string) {
  if (value === undefined || value === null || value === '') return type === 'array' ? [] : {}
  const parsed = typeof value === 'string' ? JSON.parse(value) : value
  if (type === 'array' ? !Array.isArray(parsed) || parsed.some(item => !item || typeof item !== 'object' || Array.isArray(item)) : !parsed || typeof parsed !== 'object' || Array.isArray(parsed)) throw new Error('资料格式异常')
  return parsed
}
export function serializeStructured(value: any) {
  // 未填写的可选分组不构造空对象/空数组，零值等实际输入继续保留。
  return (Array.isArray(value) ? value.length : Object.values(value).some(v => v !== undefined && v !== null && v !== '')) ? JSON.stringify(value) : undefined
}
