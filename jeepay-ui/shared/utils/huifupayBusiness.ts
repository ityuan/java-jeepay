import { needsWechatFeeRule, wechatFeeRuleOptions, validateWechatFeeRules } from './huifupayWechatFeeRules'
import { parseStructured, structuredDefinition } from './huifupayStructured'

export function signerTypes(basic: Record<string, any>, individual = false) {
  let card: any = {}
  try { card = parseStructured(basic.card_info, 'object') } catch { /* 原结算表单提示损坏资料 */ }
  if (individual || card.card_type === '1') return ['LEGAL']
  if (card.card_type === '2') return ['OTHER']
  return ['LEGAL', 'CONTACT']
}
/** 当前进件只使用电子协议。 */
export function prepareBusiness(model: Record<string, any>, basic: Record<string, any>, individual = false) {
  parseStructured(model.agreement_info, 'object')
  const agreement = { agreement_type: '0' }
  const signer = { ...parseStructured(model.sign_user_info, 'object') }
  const types = signerTypes(basic, individual)
  if (!types.includes(signer.type)) signer.type = types[0]
  return { ...model, ...(model.short_name || !basic.short_name ? {} : { short_name: basic.short_name }), agreement_info: JSON.stringify(agreement), sign_user_info: JSON.stringify(signer) }
}
export function businessFields(fields: any[], name: string, value: Record<string, any>, basic: Record<string, any>, individual = false) {
  const keep = new Set<string>()
  if (name === 'sign_user_info') {
    keep.add('type')
    if (value.type === 'OTHER') keep.add('name')
    if (['OTHER', 'CONTACT'].includes(value.type)) keep.add('cert_no')
    if (['LEGAL', 'OTHER'].includes(value.type)) keep.add('mobile_no')
  } else if (['ali_conf_list', 'wx_conf_list'].includes(name)) {
    for (const key of ['pay_scene', 'fee_rate', 'is_check_real_name']) keep.add(key)
    if (name === 'wx_conf_list') {
      if (!needsWechatFeeRule(basic, individual)) keep.add('mcc')
      if (needsWechatFeeRule(basic, individual) || value.fee_rule_id) keep.add('fee_rule_id')
    }
    if (value.is_check_real_name === 'Y') keep.add(name === 'wx_conf_list' ? 'wx_real_name_info' : 'al_real_name_info')
  } else if (['al_real_name_info', 'wx_real_name_info'].includes(name)) {
    keep.add(individual ? 'micro_biz_type' : 'cert_type')
    keep.add('finance_institution_flag')
    if (String(value.finance_institution_flag) === 'true') keep.add('finance_type')
    if (name === 'wx_real_name_info' && !individual) keep.add('contact_type')
    if (name === 'wx_real_name_info' && !individual && value.contact_type === 'SUPER') {
      for (const key of ['name', 'mobile', 'contact_id_doc_type', 'id_card_number', 'contact_period_begin', 'contact_period_end']) keep.add(key)
    }
    // 特殊行业与自定义联系人资料可继续核对，不因精简覆盖原数据。
    for (const key of ['special_category_id', 'contact_person_info', 'legal_person_info']) if (value[key]) keep.add(key)
  } else for (const field of fields) if (field.required) keep.add(field.name)
  return fields.filter(field => keep.has(field.name)).map(field => {
    const cleaned = { ...field, label: field.label.replace(/\*/g, '').replace(/jsonObject字符串.*/, '').split(/联系人类型|签约人类型/)[0], required: !['is_check_real_name', 'finance_institution_flag', 'contact_type'].includes(field.name) }


    if (field.name === 'type' && name === 'sign_user_info') {
      const labels: any = { LEGAL: individual ? '本人' : '法人', CONTACT: '联系人（经办人）', OTHER: '结算人' }
      cleaned.options = signerTypes(basic, individual).map(value => ({ value, label: labels[value] }))
    }
    if (field.name === 'fee_rule_id' && name === 'wx_conf_list') {
      cleaned.required = needsWechatFeeRule(basic, individual)
      cleaned.options = wechatFeeRuleOptions(basic, Boolean(individual), value.pay_scene)
      cleaned.description = '按主体类型及支付场景选择适用行业，可搜索规则号、行业及细分行业；由运营审核确认。'
    }
    if (field.name === 'finance_institution_flag') cleaned.options = [{ value: 'false', label: '否' }, { value: 'true', label: '是' }]
    return cleaned
  })
}

export function validateBusinessForm(model: Record<string, any>, basic: Record<string, any>, individual = false, schema?: Record<string, any>) {
  const prepared = prepareBusiness(model, basic, individual)
  if (!individual && (!prepared.short_name || Array.from(String(prepared.short_name)).reduce((size, char) => size + (char.charCodeAt(0) < 128 ? 1 : 2), 0) > 20)) throw new Error('支付业务及协议配置：请填写商户简称，最多 10 个汉字或 20 个英文字符')
  const validate = (name: string, value: Record<string, any>, fields: any[], prefix: string) => {
    for (const field of businessFields(fields, name, value, basic, individual)) {
      if (field.required && (value[field.name] === undefined || value[field.name] === null || String(value[field.name]).trim() === '')) throw new Error(`${prefix}：请填写${field.label}`)
      if (field.definition && value[field.name]) validate(field.name, parseStructured(value[field.name], 'object'), field.definition.fields, prefix)
    }
  }
  const signer = parseStructured(prepared.sign_user_info, 'object')
  validate('sign_user_info', signer, structuredDefinition('sign_user_info', individual, schema)!.fields, '签约人')
  let enabled = 0
  for (const name of ['ali_conf_list', 'wx_conf_list']) {
    if (!prepared[name]) continue
    const entries = parseStructured(prepared[name], 'array')
    if (!entries.length) throw new Error('支付业务及协议配置：请填写已选支付渠道的配置')
    enabled++
    for (const entry of entries) if (entry.pay_scene && !supportedBusinessScenes(name).includes(String(entry.pay_scene))) throw new Error(name === 'wx_conf_list' ? '微信配置对象：仅支持线上/线下公众号、小程序场景' : '支付宝配置对象：仅支持线上/线下扫码场景')
    for (const entry of entries) validate(name, entry, structuredDefinition(name, individual, schema)!.fields, name === 'ali_conf_list' ? '支付宝配置对象' : '微信配置对象')
  }
  const confirmed = Boolean(structuredDefinition('wx_conf_list', individual, schema)?.fields.some(field => field.name === 'fee_rule_id'))
  validateWechatFeeRules(prepared, basic, individual, confirmed)
  if (!enabled) throw new Error('支付业务及协议配置：请至少选择支付宝或微信支付')
  return prepared
}

/** 每个场景仍是独立配置对象；保留原顺序，防止改变渠道默认场景。 */
export function selectBusinessScenes(entries: Record<string, any>[], scenes: string[], drafts: Map<string, Record<string, any>[]> = new Map()) {
  const selected = new Set(scenes.map(String))
  const retained = entries.filter(entry => entry.pay_scene && selected.has(String(entry.pay_scene)))
  const result = [...retained]
  for (const scene of selected) {
    if (!result.some(entry => String(entry.pay_scene) === scene)) {
      result.push(...(drafts.get(scene) || [{ pay_scene: scene, is_check_real_name: 'N' }]))
    }
  }
  return result
}


export function supportedBusinessScenes(name: string) { return name === 'wx_conf_list' ? ['2','3','4','5'] : ['1','2'] }
export function wechatMerchantFields(business: Record<string, any>, schema?: Record<string, any>) {
  const scenes = business.wx_conf_list ? parseStructured(business.wx_conf_list, 'array').map((entry: any) => String(entry.pay_scene)) : []
  if (!Array.isArray(schema?.WX_MERCHANT)) throw new Error('进件表单缺少微信商户配置定义，请核对支付接口配置')
  return schema.WX_MERCHANT.filter((field: any) => field.scenes?.some((scene: string) => scenes.includes(scene)))
}
export function validateWechatMerchantConfig(config: Record<string, any>, business: Record<string, any>, schema?: Record<string, any>) {
  for (const field of wechatMerchantFields(business, schema)) {
    const value = String(config[field.name] || '').trim()
    if (field.required && !value) throw new Error(`微信商户配置：请填写${field.label}`)
    if (value && field.name.endsWith('app_id') && !/^wx[a-zA-Z0-9]{16}$/.test(value)) throw new Error('微信商户配置：请填写有效的微信 AppID')
    if (field.name === 'wx_woa_path' && value) {
      let valid = false
      try { const url = new URL(value); valid = ['http:','https:'].includes(url.protocol) && Boolean(url.hostname) && !url.username && !url.password && !url.search && !url.hash && value.endsWith('/') } catch { /* 提示用户修正 */ }
      if (!valid) throw new Error('微信商户配置：授权目录须为以 / 结尾的 HTTP(S) 地址，不含查询参数')
    }
  }
}
