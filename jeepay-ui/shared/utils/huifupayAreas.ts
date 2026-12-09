import source from '../data/huifupay-area.json'
export type AreaKind = 'province' | 'city' | 'district'
export type AreaOption = { value: string; label: string; searchText: string; province: string; city?: string }
export const areaOptions: Record<AreaKind, AreaOption[]> = { province: [], city: [], district: [] }
function option(value: string, names: string[], province: string, city?: string): AreaOption {
  return { value, label: `${names.join(' / ')}（${value}）`, searchText: `${names.join(' ')} ${value}`, province, city }
}
for (const [provinceName, province] of Object.entries(source)) {
  areaOptions.province.push(option(province.val, [provinceName], province.val))
  for (const [cityName, city] of Object.entries(province.items)) {
    // 官方字典中的嘉峪关市直接给出城市编码，没有区县子级。
    const code = typeof city === 'string' ? city : city.val
    areaOptions.city.push(option(code, [provinceName, cityName], province.val, code))
    if (typeof city === 'string') { areaOptions.district.push(option(code, [provinceName, cityName], province.val, code)); continue }
    for (const [districtName, district] of Object.entries(city.items)) {
      areaOptions.district.push(option(district, [provinceName, cityName, districtName], province.val, code))
    }
  }
}
export function filterArea(input: string, item?: { searchText?: string; label?: unknown }) {
  return String(item?.searchText || item?.label || '').includes(input.trim())
}
export function areaKind(name: string): AreaKind | undefined {
  return ({ prov_id: 'province', area_id: 'city', district_id: 'district', reg_prov_id: 'province', reg_area_id: 'city', reg_district_id: 'district' } as Record<string, AreaKind>)[name]
}
export function selectArea(model: Record<string, any>, name: string, value?: string) {
  const next = { ...model, [name]: value }
  const prefix = name.startsWith('reg_') ? 'reg_' : ''
  const kind = areaKind(name)
  const item = kind && areaOptions[kind].find(item => item.value === value)
  if (kind === 'province') { next[prefix + 'area_id'] = undefined; if (prefix + 'district_id' in model) next[prefix + 'district_id'] = undefined }
  if (kind === 'city') {
    if (item) next[prefix + 'prov_id'] = item.province
    if (prefix + 'district_id' in model) next[prefix + 'district_id'] = undefined
  }
  if (kind === 'district' && item) { next[prefix + 'prov_id'] = item.province; next[prefix + 'area_id'] = item.city }
  return next
}
