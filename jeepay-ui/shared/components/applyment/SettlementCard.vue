<template>
  <a-row :gutter="16">
    <a-col :xs="24" :md="12"><a-form-item label="结算账户类型"><a-select :value="card.card_type" :options="types" @update:value="value => change('card_type', value)" /></a-form-item></a-col>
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
import { structuredDefinition } from '../../utils/huifupayStructured'
import AreaSelect from './AreaSelect.vue'
import BranchSelect from './BranchSelect.vue'
import { selectArea } from '../../utils/huifupayAreas'
import { selectBranch, type BranchOption } from '../../utils/huifupayBranches'
import { computed } from 'vue'
const props = defineProps<{ definition?: any; modelValue?: string; individual?: boolean; requiredOnly?: boolean; applicationId?: number; uploadMaterial?: Function; loadMaterial?: Function; ensureApplication?: () => Promise<number> }>()
const emit = defineEmits(['update:modelValue', 'error'])
const card = computed(() => { try { return JSON.parse(props.modelValue || '{}') } catch { return {} } })
const types = computed(() => props.definition?.fields?.find((field: any) => field.name === 'card_type')?.options?.filter((option: any) => !props.individual || option.value === '1') || (props.individual ? [{ value: '1', label: '本人结算账户' }] : [{ value: '0', label: '对公账户' }, { value: '1', label: '对私法人账户' }, { value: '2', label: '对私非法人账户' }]))
const legacyFields = [{ name: 'card_name', label: '开户名称' }, { name: 'card_no', label: '结算账号' }, { name: 'branch_code', label: '支行联行号' }, { name: 'prov_id', label: '银行所在省编码' }, { name: 'area_id', label: '银行所在市编码' }]
const fields = computed(() => props.definition?.fields?.filter((field: any) => ['card_name','card_no','branch_code','prov_id','area_id'].includes(field.name)) || legacyFields)
const displayFields = computed(() => props.requiredOnly ? fields.value.filter(field => field.name !== 'branch_code' || (!props.individual && !['1', '2'].includes(card.value.card_type))) : fields.value)
const extraDefinition = computed(() => ({ label: '补充结算资料（证件与预留手机号）', type: 'object', fields: (props.requiredOnly ? requiredStructuredFields((props.definition || structuredDefinition('card_info', props.individual))?.fields || [], { ...card.value, card_type: props.individual ? '1' : card.value.card_type }, props.individual) : (props.definition || structuredDefinition('card_info', props.individual))?.fields || []).filter(item => !['card_type', 'card_name', 'card_no', 'bank_code', 'branch_code', 'branch_name', 'prov_id', 'area_id'].includes(item.name)) }))
function chooseBranch(value?: string, option?: BranchOption) { emit('update:modelValue', JSON.stringify(selectBranch(card.value, value, option))) }
function change(name: string, value: string) { emit('update:modelValue', JSON.stringify({ ...card.value, [name]: value })) }
</script>
