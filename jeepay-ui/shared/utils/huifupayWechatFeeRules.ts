import dictionary from '../data/huifupay-wechat-fee-rules.json'
import { parseStructured } from './huifupayStructured'
export function wechatSubject(basic: Record<string, any>, individual = false) {
  if (individual) return '小微'
  return ({ '1': '政府机关', '2': '企业', '3': '企业', '4': '企业', '5': '个体户', '6': '社会组织', '7': '事业单位', '9': '社会组织' } as Record<string, string>)[String(basic.ent_type)]
}
export function needsWechatFeeRule(basic: Record<string, any>, individual = false) { return !individual && String(basic.ent_type) !== '5' }
export function wechatFeeRuleOptions(basic: Record<string, any>, individual: boolean, scene: unknown) {
  const subject = wechatSubject(basic, individual)
  return dictionary.rules.filter(rule => rule.subject === subject && rule.scenes.includes(String(scene))).map(rule => ({
    value: rule.value, label: `${rule.value} · ${rule.industry}（${rule.subject}）`, searchText: `${rule.value} ${rule.subject} ${rule.industry} ${rule.details.join(' ')}`,
  }))
}
export function validateWechatFeeRules(business: Record<string, any>, basic: Record<string, any>, individual = false, confirmed = true) {
  if (!business.wx_conf_list) return
  for (const [index, entry] of parseStructured(business.wx_conf_list, 'array').entries()) {
    const prefix = `微信配置对象第 ${index + 1} 项`
    if (!needsWechatFeeRule(basic, individual) && !String(entry.mcc || '').trim()) throw new Error(`${prefix}：请填写经营类目（MCC）`)
    if (!entry.fee_rule_id) {
      if (confirmed && needsWechatFeeRule(basic, individual)) throw new Error(`${prefix}：请选择微信费率规则号`)
    } else if (!wechatFeeRuleOptions(basic, individual, entry.pay_scene).some(rule => rule.value === String(entry.fee_rule_id))) {
      throw new Error(`${prefix}：微信费率规则号不适用于当前主体或支付场景，请重新选择`)
    }
  }
}
