<template>
  <a-row :gutter="16">
    <a-col v-if="!individual" :xs="24" :md="12"><a-form-item label="结算账户类型"><a-select :value="card.card_type" :options="types" @update:value="value => change('card_type', value)" /></a-form-item></a-col>
    <a-col v-for="item in displayFields" :key="item.name" :xs="24" :md="12"><a-form-item :label="item.label"><AreaSelect v-if="item.name === 'prov_id' || item.name === 'area_id'" :kind="item.name === 'prov_id' ? 'province' : 'city'" :value="card[item.name]" :province="card.prov_id" @update:value="value => emit('update:modelValue', JSON.stringify(selectArea(card, item.name, value)))" />
      <BranchSelect v-else-if="item.name === 'branch_code'" :value="card.branch_code" @select="chooseBranch" />
      <a-input v-else :value="card[item.name]" :maxlength="128" autocomplete="off" @update:value="value => change(item.name, value)" /></a-form-item></a-col>
  </a-row>
  <a-form-item-rest>
    <StructuredField v-if="extraDefinition.fields.length" :required-only="requiredOnly" :definition="extraDefinition" :model-value="modelValue" :individual="individual" :application-id="applicationId" :upload-material="uploadMaterial || (() => Promise.reject(new Error('无法上传材料')))" :load-material="loadMaterial" :ensure-application="ensureApplication" @update:model-value="value => emit('update:modelValue', value)" @error="value => emit('error', value)" />
  </a-form-item-rest>
</template>

<script setup lang="ts">
import { requiredStructuredFields } from '../../utils/huifupayRequiredFields'
import StructuredField from './StructuredField.vue'
import AreaSelect from './AreaSelect.vue'
import BranchSelect from './BranchSelect.vue'
import { selectArea } from '../../utils/huifupayAreas'
import { selectBranch, type BranchOption } from '../../utils/huifupayBranches'
import { computed } from 'vue'
const props = defineProps<{ definition: any; modelValue?: string; individual?: boolean; requiredOnly?: boolean; applicationId?: number; uploadMaterial?: Function; loadMaterial?: Function; ensureApplication?: () => Promise<number> }>()
const emit = defineEmits(['update:modelValue', 'error'])
const card = computed(() => { try { return JSON.parse(props.modelValue || '{}') } catch { return {} } })
const types = computed(() => props.individual ? [] : props.definition.fields.find((field: any) => field.name === 'card_type').options)
const fields = computed(() => props.definition.fields.filter((field: any) => ['card_name','card_no','branch_code','prov_id','area_id'].includes(field.name)))
const displayFields = computed(() => props.requiredOnly ? fields.value.filter(field => field.name !== 'branch_code' || (!props.individual && !['1', '2'].includes(card.value.card_type))) : fields.value)
const extraDefinition = computed(() => ({ label: '补充结算资料（证件与预留手机号）', type: 'object', fields: (props.requiredOnly ? requiredStructuredFields(props.definition.fields, { ...card.value, card_type: props.individual ? '1' : card.value.card_type }, props.individual) : props.definition.fields).filter(item => !['card_type', 'card_name', 'card_no', 'bank_code', 'branch_code', 'branch_name', 'prov_id', 'area_id'].includes(item.name)) }))
function chooseBranch(value?: string, option?: BranchOption) { emit('update:modelValue', JSON.stringify(selectBranch(card.value, value, option))) }
function change(name: string, value: string) { emit('update:modelValue', JSON.stringify({ ...card.value, [name]: value })) }
</script>
