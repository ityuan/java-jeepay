<template>
  <a-select
    :value="value || undefined"
    :options="displayOptions"
    :disabled="disabled"
    :loading="loading"
    :status="error ? 'error' : undefined"
    :title="error || undefined"
    :placeholder="placeholder || (kind === 'merchant' ? '搜索商户名称／商户号' : '搜索应用名称／AppID')"
    :filter-option="false"
    show-search
    allow-clear
    option-label-prop="label"
    @search="search"
    @dropdown-visible-change="open"
    @popup-scroll="scroll"
    @change="change"
  >
    <template #notFoundContent><a-spin v-if="loading" size="small" /><a-space v-else-if="error" direction="vertical"><a-typography-text type="danger">{{ error }}</a-typography-text><a-button type="link" size="small" @click="reload">重试</a-button></a-space><span v-else>暂无匹配结果</span></template>
  </a-select>
</template>
<script setup lang="ts">
import { computed, inject, onBeforeUnmount, ref, watch } from 'vue'
import { identityLookupKey } from '../../utils/createIdentityLookup'
const props = withDefaults(defineProps<{ value?: string | null; kind: 'merchant' | 'application'; mchNo?: string; activeOnly?: boolean; disabled?: boolean; placeholder?: string }>(), { activeOnly: false, disabled: false })
const emit = defineEmits(['update:value', 'change', 'selected'])
const lookup = inject<any>(identityLookupKey, null)
const options = ref<any[]>([]), selectedOption = ref<any>(), loading = ref(false), error = ref(''), hasMore = ref(false), loaded = ref(false)
let keyword = '', page = 1, generation = 0, hydration = 0, timer: ReturnType<typeof setTimeout> | undefined, alive = true
const displayOptions = computed(() => {
  const rows = options.value.map(row => ({ ...row, disabled: props.activeOnly && row.state === 0 }))
  if (props.value && !rows.some(row => row.value === props.value)) rows.unshift(selectedOption.value?.value === props.value ? selectedOption.value : { value: props.value, label: props.value })
  return rows
})
async function load(append = false) {
  if (props.disabled || (append && (loading.value || !hasMore.value))) return
  const token = append ? generation : ++generation, next = append ? page + 1 : 1
  loading.value = true; error.value = ''
  if (!append) { loaded.value = false; hasMore.value = false; options.value = [] }
  try {
    if (!lookup) throw new Error('选择器查询服务未初始化')
    const result = await lookup({ kind: props.kind, search: keyword, mchNo: props.mchNo || undefined, activeOnly: props.activeOnly, pageNumber: next })
    if (!alive || token !== generation) return
    options.value = [...new Map([...(append ? options.value : []), ...(result.records || [])].map(row => [row.value, row])).values()]
    hasMore.value = Boolean(result.hasMore); page = next; loaded.value = true
  } catch (e: any) { if (alive && token === generation) error.value = e.msg || e.message || '加载失败，请重试' }
  finally { if (alive && token === generation) loading.value = false }
}
function search(value: string) { keyword = value; generation++; loading.value = false; error.value = ''; options.value = []; hasMore.value = false; clearTimeout(timer); timer = setTimeout(() => void load(), 250) }
function open(visible: boolean) { if (visible && !loaded.value && !loading.value) void load() }
function reload() { clearTimeout(timer); void load() }
function scroll(event: Event) { const el = event.target as HTMLElement; if (el.scrollHeight - el.scrollTop - el.clientHeight < 32) void load(true) }
function change(value?: string) {
  const row = options.value.find(row => row.value === value) || selectedOption.value
  selectedOption.value = value ? row : undefined
  emit('update:value', value); emit('change', value); emit('selected', value ? row : undefined)
}
async function hydrate(value?: string | null) {
  const token = ++hydration; selectedOption.value = undefined
  if (!value || !lookup) return
  try { const result = await lookup({ kind: props.kind, exact: value, mchNo: props.mchNo || undefined, activeOnly: false, pageNumber: 1 }); if (alive && token === hydration && props.value === value) selectedOption.value = result.records?.find(row => row.value === value) }
  catch { /* Preserve an existing identifier if it was removed or the lookup is temporarily unavailable. */ }
}
watch(() => props.value, hydrate, { immediate: true })
watch(() => [props.mchNo, props.kind, props.activeOnly], () => {
  generation++; hydration++; clearTimeout(timer); options.value = []; loaded.value = false; hasMore.value = false; loading.value = false; keyword = ''; selectedOption.value = undefined
  if (!props.disabled && props.value) { emit('update:value', undefined); emit('change', undefined) }
  else void hydrate(props.value)
})
onBeforeUnmount(() => { alive = false; generation++; hydration++; clearTimeout(timer) })
</script>
