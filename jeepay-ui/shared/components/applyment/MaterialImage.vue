<template>
  <a-space direction="vertical" style="margin-top: 8px">
    <a-spin v-if="loading" size="small" />
    <a-image v-if="url" :src="url" :width="104" :height="80" :alt="label" style="object-fit: contain" @error="imageError" />
    <a-space v-if="error" wrap>
      <a-typography-text type="danger">{{ error }}</a-typography-text>
      <a-button type="link" size="small" @click="load">重试预览</a-button>
    </a-space>
  </a-space>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
const props = defineProps<{ applicationId: number; reference: string; label: string; loadMaterial: Function }>()
const url = ref(''), error = ref(''), loading = ref(false)
let generation = 0
function clear() { if (url.value) URL.revokeObjectURL(url.value); url.value = '' }
async function load() {
  const current = ++generation
  clear(); error.value = ''; loading.value = false
  const match = /^material:([1-9]\d*)$/.exec(props.reference || '')
  if (!match || !props.applicationId) return
  loading.value = true
  try {
    const blob = await props.loadMaterial(props.applicationId, Number(match[1]))
    if (current !== generation) return
    if (!(blob instanceof Blob) || !blob.type.startsWith('image/')) throw new Error()
    url.value = URL.createObjectURL(blob)
  } catch {
    if (current === generation) error.value = '图片预览失败，请重试'
  } finally { if (current === generation) loading.value = false }
}
function imageError() { clear(); error.value = '图片无法显示，请重试' }
watch(() => [props.applicationId, props.reference, props.loadMaterial], load, { immediate: true })
onBeforeUnmount(() => { generation++; clear() })
</script>
