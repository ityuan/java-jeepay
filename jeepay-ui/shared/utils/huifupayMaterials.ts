/** 材料分类由字段及业务场景决定，页面不提供手工修改渠道编码的输入框。 */
export function resolveMaterialFileType(field: any, model: Record<string, any>): string {
  if (field.fileTypeByField) return model[field.fileTypeByField.name] ? field.fileTypeByField.whenPresent : field.fileTypeByField.otherwise
  if (field.fileType) return field.fileType
  if (field.fileTypeBySigner) return field.fileTypeBySigner[model.type] || ''
  if (field.name === 'file_id') return model.file_type || ''
  if (field.name === 'auth_entrust_pic') {
    try {
      const account = typeof model.elec_acct_config === 'string' ? JSON.parse(model.elec_acct_config) : model.elec_acct_config
      if (account?.switch_state === '1') return 'F520'
    } catch { /* 资料格式由原有表单校验处理，常规授权材料仍使用字段定义。 */ }
  }
  const description = field.description || ''
  const explicit = description.match(/(?:文件类型|涉及文件类型)[：:]?\s*(F\d{2,4})/)
  if (explicit) return explicit[1]
  const codes = [...new Set<string>(description.match(/\bF\d{2,4}\b/g) || [])]
  return codes.length === 1 ? codes[0] : ''
}
