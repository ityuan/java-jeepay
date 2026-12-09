import industries from '../data/huifupay-mcc.json'
import channelIndustries from '../data/huifupay-at-mcc.json'

/** 汇付 ATmcc：支付宝/微信业务配置使用，不能替代开户的汇付 MCC 字典。 */
export const huifupayAtMccOptions = channelIndustries.map(industry => {
  const value = industry['MCC码'].trim()
  const name = industry['经营类目三级'].trim()
  return {
    value,
    label: `${name}（${value}）`,
    searchText: `${value} ${name} ${industry['经营类目一级']} ${industry['经营类目二级']} ${industry['类目Code']}`.toLowerCase(),
  }
})

/** 汇付官方 MCC 字典快照；编码保留字符串，不能丢失 0742 等前导零。 */
export const huifupayMccOptions = industries.map(industry => {
  const value = industry['HFMCC code'].trim()
  const name = industry['HFMCC名称'].trim()
  return {
    value,
    label: `${name}（${value}）`,
    searchText: `${value} ${name} ${industry['HFMCC大类名称']} ${industry['HFMCC小类名称']}`.toLowerCase(),
  }
})

/** 同时支持行业名称、编码及行业分类搜索。 */
export function filterHuifupayMcc(input: string, option?: { searchText?: string; label?: unknown; value?: unknown }) {
  const query = input.trim().toLowerCase()
  return (option?.searchText || `${option?.label ?? ''} ${option?.value ?? ''}`.toLowerCase()).includes(query)
}
