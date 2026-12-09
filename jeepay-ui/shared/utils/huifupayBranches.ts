import dictionaryUrl from '../data/huifupay-bank-branches.json?url'
export type BranchOption = { value: string; label: string; branchName: string; bankCode?: string; searchText: string }
export function createBranchIndex(rows: string[][]) {
  const entries = new Map<string, { option: BranchOption; banks: Set<string> }>()
  for (const [code, name, bankCode, bankName] of rows) {
    // 原始字典中三个字母开头的占位编码保留在 JSON 中，但不能作为联行号提交。
    if (!/^\d{12}$/.test(code)) continue
    const entry = entries.get(code)
    if (entry) { entry.banks.add(bankCode); entry.option.searchText += ` ${name} ${bankName} ${bankCode}` }
    else entries.set(code, { option: { value: code, label: `${name}（${code}）`, branchName: name, searchText: `${code} ${name} ${bankCode} ${bankName}` }, banks: new Set([bankCode]) })
  }
  const index = new Map<string, BranchOption>()
  for (const [code, entry] of entries) {
    if (entry.banks.size === 1) entry.option.bankCode = [...entry.banks][0]
    index.set(code, entry.option)
  }
  return index
}
let pending: Promise<Map<string, BranchOption>> | undefined
/** 大字典仅在支行控件首次使用时从本站加载，多实例共享缓存；失败可重试。 */
export function loadBranches() {
  if (!pending) pending = fetch(dictionaryUrl).then(async response => {
    if (!response.ok) throw new Error('支行字典加载失败')
    return createBranchIndex(await response.json())
  }).catch(error => { pending = undefined; throw error })
  return pending
}
export function searchBranches(index: Map<string, BranchOption>, query: string, selected?: string) {
  const tokens = query.trim().split(/\s+/).filter(Boolean)
  const exact = index.get(query.trim())
  const options = exact ? [exact] : []
  if (!exact) for (const item of index.values()) {
    if (tokens.every(token => item.searchText.includes(token))) options.push(item)
    if (options.length >= 100) break
  }
  if (selected && !options.some(item => item.value === selected)) options.push(index.get(selected) || { value: selected, label: `原联行号（${selected}）`, branchName: '', searchText: selected })
  return options
}
export function selectBranch(card: Record<string, any>, value?: string, option?: BranchOption) {
  const next: Record<string, any> = { ...card, branch_code: value, branch_name: option?.branchName || undefined }
  if (option) next.bank_code = option.bankCode // 多个总行编码存在歧义时清空，避免保留不匹配的旧值。
  return next
}
