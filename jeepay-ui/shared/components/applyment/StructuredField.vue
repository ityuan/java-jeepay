<template>
  <a-collapse>
    <a-collapse-panel key="fields" :header="definition.label + '（按渠道要求填写）'">
      <template v-if="invalid">
        <a-alert type="error" show-icon message="已保存资料格式异常，请核对原资料后再编辑；当前资料未被改写。" />
      </template>
      <template v-else-if="definition.type === 'array'">
        <a-typography-paragraph v-if="!entries.length" type="secondary">尚未添加，按实际业务需要填写。</a-typography-paragraph>
        <div v-for="(entry, index) in keyedEntries" :key="entry.key">
          <a-divider orientation="left">第 {{ index + 1 }} 项</a-divider>
          <ApplymentFields :fields="displayFields(entry.value)" :model-value="entry.value" nested :required-only="requiredOnly" :individual="individual" :application-id="applicationId" :upload-material="uploadMaterial" :load-material="loadMaterial" :ensure-application="ensureApplication" @update:model-value="value => changeEntry(entry.key, value)" @error="value => emit('error', value)" />
          <a-button v-if="!readOnly" type="link" danger @click="remove(index)">删除此项</a-button>
        </div>
        <a-button v-if="!readOnly" @click="add">新增一项</a-button>
      </template>
      <ApplymentFields v-else :fields="displayFields(object)" :model-value="object" nested :required-only="requiredOnly" :individual="individual" :application-id="applicationId" :upload-material="uploadMaterial" :load-material="loadMaterial" :ensure-application="ensureApplication" @update:model-value="update" @error="value => emit('error', value)" />
    </a-collapse-panel>
  </a-collapse>
</template>
<script setup lang="ts">
import { computed, inject, ref, shallowRef, watch } from 'vue'
import { requiredStructuredFields } from '../../utils/huifupayRequiredFields'
import ApplymentFields from './ApplymentFields.vue'
import { parseStructured, serializeStructured, type StructuredDefinition } from '../../utils/huifupayStructured'
const props = defineProps<{ definition: StructuredDefinition; modelValue?: any; individual?: boolean; requiredOnly?: boolean; applicationId?: number; uploadMaterial: Function; loadMaterial?: Function; ensureApplication?: () => Promise<number> }>()
const readOnly = inject('jeepayApplymentReadOnly', false)
const emit = defineEmits(['update:modelValue', 'error'])
const current = shallowRef<any>(props.definition.type === 'array' ? [] : {})
const invalid = ref(false)
const object = computed(() => current.value), entries = computed<any[]>(() => props.definition.type === 'array' ? current.value : [])
const entryKeys = ref<number[]>([])
const keyedEntries = computed(() => entries.value.map((value, index) => ({ key: entryKeys.value[index], value })))
let sequence = 0, lastEmitted: string | undefined, initialized = false
watch(() => [props.modelValue, props.definition.type], () => {
  if (!initialized || props.modelValue !== lastEmitted) {
    try { current.value = parseStructured(props.modelValue, props.definition.type); invalid.value = false }
    catch { current.value = props.definition.type === 'array' ? [] : {}; invalid.value = true }
    entryKeys.value = entries.value.map(() => ++sequence)
    initialized = true
  }
}, { immediate: true })
function displayFields(value: Record<string, any>) { return props.requiredOnly ? requiredStructuredFields(props.definition.fields, value, props.individual) : props.definition.fields }
function update(value: any) {
  if (invalid.value) return
  current.value = value
  lastEmitted = serializeStructured(value)
  emit('update:modelValue', lastEmitted)
}
function add() { entryKeys.value.push(++sequence); update([...entries.value, {}]) }
function remove(index: number) { entryKeys.value.splice(index, 1); update(entries.value.filter((_, i) => i !== index)) }
function changeEntry(key: number, value: any) { const index = entryKeys.value.indexOf(key); if (index >= 0) update(entries.value.map((entry, i) => i === index ? value : entry)) }
</script>
