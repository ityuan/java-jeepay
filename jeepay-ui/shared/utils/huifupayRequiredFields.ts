/** 精简开户资料：保留必填、条件必填及其控制字段，隐藏值仍留在原表单中。 */
export function requiredApplymentFields(fields: any[], model: Record<string, any>, individual = false) {
  const type = cardType(model.card_info)
  return fields.filter(field => {
    const name = field.name
    if (!(field.required || field.condition || name === 'legal_cert_validity_type')) return false
    if (name === 'license_end_date' && model.license_validity_type === '1') return false
    if (name === 'legal_cert_end_date' && model.legal_cert_validity_type === '1') return false
    if (name === 'reg_capital' && ['1', '5', '9'].includes(String(model.ent_type))) return false
    if (['detail_addr', 'store_header_pic', 'store_indoor_pic', 'store_cashier_desk_pic'].includes(name) && model.scene_type === 'ONLINE') return false
    if (name === 'reg_acct_pic' && type && type !== '0') return false
    if (['settle_card_front_pic', 'settle_cert_back_pic', 'settle_cert_front_pic'].includes(name) && type === '0') return false
    if (name === 'auth_entrust_pic' && type && type !== '2') return false
    if (name === 'material_card_info' && (type === '0' || model.ent_type === '5' || individual)) return false
    if (name === 'mer_icp' && !model.mer_url) return false
    return true
  }).map(field => field.name === 'reg_capital' && !individual
    ? { ...field, required: true }
    : field)
}
/** 提交前校验当前可见必填项；保存草稿仍可缺项。 */
export function validateBasicApplyment(fields: any[], model: Record<string, any>, individual = false) {
  for (const field of requiredApplymentFields(fields, model, individual)) {
    const value = model[field.name]
    if (field.required && (value === undefined || value === null || String(value).trim() === '')) {
      throw new Error(`请填写：${field.label}`)
    }
  }
}
function cardType(value: unknown) {
  try { return typeof value === 'string' ? JSON.parse(value)?.card_type : (value as any)?.card_type } catch { return undefined }
}
export function requiredStructuredFields(fields: any[], model: Record<string, any>, individual = false) {
  return fields.filter(field => {
    // 有效期类型决定截止日期是否必传；省份用于省市联动与官方 2022 版必填要求。
    if (!(field.required || field.condition || ['cert_validity_type', 'prov_id'].includes(field.name) || (individual && field.name === 'mp'))) return false
    if (field.name === 'cert_end_date' && model.cert_validity_type === '1') return false
    if (['cert_type', 'cert_no', 'cert_validity_type', 'cert_begin_date', 'cert_end_date'].includes(field.name) && model.card_type === '0') return false
    if (field.name === 'branch_code' && (individual || ['1', '2'].includes(model.card_type))) return false
    return true
  })
}
