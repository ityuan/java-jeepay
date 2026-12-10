<template>
  <a-select :value="value" :options="options" show-search :filter-option="filterArea" :placeholder="placeholder || '输入名称或地区编码搜索'" allow-clear @update:value="next => emit('update:value', next)" />
</template>
<script setup lang="ts">
import { computed } from 'vue'
import { areaOptions, filterArea, type AreaKind } from '../../utils/huifupayAreas'
const props = defineProps<{ value?: string; kind: AreaKind; province?: string; city?: string; placeholder?: string }>()
const emit = defineEmits(['update:value'])
const options = computed(() => {
  const result = areaOptions[props.kind].filter(item =>
    (props.kind === 'province' || !props.province || item.province === props.province) &&
    (props.kind !== 'district' || !props.city || item.city === props.city))
  // 渠道编码不在当前字典或父级范围时仍显示原值，不擅自覆盖。
  if (props.value && !result.some(item => item.value === props.value)) {
    const saved = areaOptions[props.kind].find(item => item.value === props.value)
    return [...result, saved || { value: props.value, label: `原编码（${props.value}）`, searchText: props.value }]
  }
  return result
})
</script>
