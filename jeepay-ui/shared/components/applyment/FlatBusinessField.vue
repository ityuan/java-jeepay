<template>
  <a-alert v-if="invalid" type="error" show-icon message="已保存的业务资料格式异常，请核对后再编辑，原资料未被覆盖。" />
  <template v-else>
    <a-form-item v-if="isChannel" label="支付场景" required>
      <a-checkbox-group :value="selectedScenes" :options="sceneOptions" @update:value="selectScenes" />
      <a-typography-paragraph type="secondary">可选择多个场景，每个场景分别填写费率和相关配置。</a-typography-paragraph>
    </a-form-item>
    <template v-for="(entry, index) in entries" :key="entryKey(entry, index)">
      <a-divider v-if="isChannel" orientation="left">{{ sceneLabel(entry.pay_scene) }}</a-divider>
      <a-divider v-else-if="entries.length > 1" orientation="left">已保存配置 {{ index + 1 }}</a-divider>
      <ApplymentFields v-bind="$attrs" :fields="visibleFields(entry)" :model-value="entry" :individual="individual" nested business-flat :basic="basic" @update:model-value="value => change(entryKey(entry, index), value)" />
    </template>
  </template>
</template>
<script setup lang="ts">
import { computed } from 'vue'
import ApplymentFields from './ApplymentFields.vue'
import { parseStructured, type StructuredDefinition } from '../../utils/huifupayStructured'
import { businessFields, selectBusinessScenes, supportedBusinessScenes } from '../../utils/huifupayBusiness'
const props = defineProps<{ name: string; definition: StructuredDefinition; modelValue?: any; basic: Record<string, any>; individual?: boolean }>()
const emit = defineEmits(['update:modelValue'])
const parsed = computed(() => { try { return { value: parseStructured(props.modelValue, props.definition.type), invalid: false } } catch { return { value: null, invalid: true } } })
const invalid = computed(() => parsed.value.invalid)
const isChannel = computed(() => ['ali_conf_list', 'wx_conf_list'].includes(props.name))
const sceneDrafts = new Map<string, Record<string, any>[]>()
const selectedScenes = computed(() => [...new Set(entries.value.filter(entry => entry.pay_scene).map(entry => String(entry.pay_scene)))])
const sceneOptions = computed(() => {
  const options = (props.definition.fields.find(field => field.name === 'pay_scene')?.options || []).filter((option: any) => supportedBusinessScenes(props.name).includes(option.value))
  return [...options, ...selectedScenes.value.filter(value => !options.some((option: any) => option.value === value)).map(value => ({ value, label: `历史场景（${value}，当前不支持，请取消）` }))]
})
function sceneLabel(scene?: string) { return sceneOptions.value.find((option: any) => option.value === String(scene))?.label || '历史配置（请核对支付场景）' }
function visibleFields(entry: any) { return businessFields(props.definition.fields, props.name, entry, props.basic, props.individual).filter(field => !(isChannel.value && entry.pay_scene && field.name === 'pay_scene')) }
function selectScenes(scenes: any[]) {
  if (invalid.value) return
  const current = entries.value
  for (const scene of selectedScenes.value) sceneDrafts.set(scene, current.filter(entry => String(entry.pay_scene) === scene))
  const selected = selectBusinessScenes(current, scenes.map(String), sceneDrafts)
  emit('update:modelValue', JSON.stringify(selected.length ? selected : [{ is_check_real_name: 'N' }]))
}
const entries = computed<any[]>(() => {
  if (invalid.value) return []
  const values = props.definition.type === 'array' ? parsed.value.value : [parsed.value.value]
  const displayed = isChannel.value ? values.filter((entry: any) => entry.pay_scene || Object.keys(entry).some(key => key !== 'is_check_real_name')) : (values.length ? values : [{}])
  return displayed.map((value: any) => {
    if (['al_real_name_info', 'wx_real_name_info'].includes(props.name)) return { finance_institution_flag: 'false', ...(props.name === 'wx_real_name_info' ? { contact_type: 'LEGAL' } : {}), ...value }
    return value
  })
})
function entryKey(entry: any, index: number) {
  if (!isChannel.value || !entry.pay_scene) return `entry:${index}`
  const occurrence = entries.value.slice(0, index).filter(item => item.pay_scene === entry.pay_scene && item.pay_channel_id === entry.pay_channel_id).length
  return JSON.stringify([entry.pay_scene, entry.pay_channel_id || '', occurrence])
}
function change(key: string, value: any) {
  if (invalid.value) return
  const index = entries.value.findIndex((entry, i) => entryKey(entry, i) === key)
  if (index < 0) return
  emit('update:modelValue', JSON.stringify(props.definition.type === 'array' ? entries.value.map((entry, i) => i === index ? value : entry) : value))
}
</script>
<script lang="ts">
export default { inheritAttrs: false }
</script>
