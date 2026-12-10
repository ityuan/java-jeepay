import commonCodes from '../data/huifupay-common-codes.json'
export type EnumOption = { value: string; label: string }
/** 嵌套参数的字段专属定义优先，避免将同名参数误套为另一通道的编码。 */
export function getFieldEnumOptions(field: any, saved?: any, fallback?: EnumOption[]) {
  const shared: Record<string, EnumOption[]> = {
    legal_cert_type: commonCodes.naturalPersonCertificates,
    license_type: commonCodes.institutionLicenses,
  }
  const source: EnumOption[] | undefined = field.options || shared[field.name] || fallback
  if (!source?.length) return undefined
  // 提交原始编码，不改写当前未识别的渠道编码，不默认选中第一项。
  const options = source.map(item => ({ ...item }))
  if (saved !== undefined && saved !== null && saved !== '' && !options.some(item => item.value === saved)) options.push({ value: saved, label: `原编码（${saved}）` })
  return options
}
export function filterEnumOption(input: string, option?: { label?: unknown; value?: unknown; searchText?: string }) {
  const text = `${option?.searchText ?? ''} ${option?.label ?? ''} ${option?.value ?? ''}`.toLowerCase()
  return input.trim().toLowerCase().split(/\s+/).every(token => text.includes(token))
}
