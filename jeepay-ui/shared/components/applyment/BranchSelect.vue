<template>
  <a-select :value="value" :options="options" show-search :filter-option="false" :loading="loading" :default-active-first-option="false" allow-clear placeholder="输入支行名称或联行号搜索" :not-found-content="loading ? '正在加载支行字典…' : failure || '未找到支行，请尝试完整名称或联行号'" @focus="load" @search="search" @change="choose" @blur="clearSearch" />
  <a-typography-text v-if="failure" type="danger">{{ failure }} <a-button type="link" size="small" @click="load">重试</a-button></a-typography-text>
  <a-typography-text v-else type="secondary">支持名称、联行号搜索；结果较多时显示前 100 项，请补充关键词。</a-typography-text>
</template>
<script setup lang="ts">
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { loadBranches, searchBranches, type BranchOption } from '../../utils/huifupayBranches'
const props = defineProps<{ value?: string }>()
const emit = defineEmits(['select'])
const index = shallowRef(new Map<string, BranchOption>()), loading = ref(false), failure = ref(''), query = ref('')
let timer: ReturnType<typeof setTimeout> | undefined, disposed = false
const options = computed(() => searchBranches(index.value, query.value, props.value))
async function load() {
  if (loading.value || index.value.size) return
  loading.value = true; failure.value = ''
  try { const result = await loadBranches(); if (!disposed) index.value = result }
  catch { if (!disposed) failure.value = '支行字典加载失败，请重试' }
  finally { if (!disposed) loading.value = false }
}
function search(value: string) { clearTimeout(timer); timer = setTimeout(() => { query.value = value }, 150) }
function clearSearch() { clearTimeout(timer); query.value = '' }
function choose(value?: string) { clearSearch(); emit('select', value, value ? index.value.get(value) : undefined) }
watch(() => props.value, value => { if (value) load() }, { immediate: true })
onBeforeUnmount(() => { disposed = true; clearTimeout(timer) })
</script>
