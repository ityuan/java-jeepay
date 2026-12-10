<template>
  <a-row :gutter="16">
    <a-col v-for="field in fields" :key="field.name" :xs="24" :md="field.kind === 'json' ? 24 : 12">
      <a-form-item :data-applyment-field="field.name" :label="field.label + (field.required ? '（提交时必填）' : '')" :name="nested ? undefined : [section || 'basic', field.name]" :tooltip="field.description">
        <template v-if="field.kind === 'material'">
          <a-input v-if="!readOnly || !modelValue[field.name]" :value="modelValue[field.name]" readonly :placeholder="readOnly ? '未提供材料' : '请上传本申请的材料'" />
          <a-form-item-rest>
            <a-space style="margin-top: 8px" wrap>
              <a-upload v-if="!readOnly" :show-upload-list="false" accept="image/jpeg,image/png,image/bmp" :before-upload="file => upload(field, file)">
                <a-button :disabled="!applicationId && !ensureApplication" :loading="uploading[field.name]">{{ modelValue[field.name] ? '重新上传' : '上传材料' }}</a-button>
              </a-upload>
              <a-typography-text v-if="!readOnly && !applicationId" type="secondary">图片先保存到本系统，审核通过后上传渠道</a-typography-text>
            </a-space>
            <MaterialImage v-if="applicationId && modelValue[field.name] && loadMaterial" :application-id="applicationId" :reference="modelValue[field.name]" :label="field.label" :load-material="loadMaterial" />
            <a-typography-paragraph v-if="!readOnly && modelValue[field.name]" type="secondary">材料已保存在本系统，可提交平台审核；审核通过后按办理流程上传渠道。</a-typography-paragraph>
          </a-form-item-rest>
        </template>
        <SettlementCard v-else-if="field.name === 'card_info' && !nested" :definition="field.definition" :required-only="requiredOnly" :application-id="applicationId" :upload-material="uploadMaterial" :load-material="loadMaterial" :ensure-application="ensureApplication" @error="value => emit('error', value)" :model-value="modelValue[field.name]" :individual="individual" @update:model-value="value => change(field.name, value)" />
        <AreaSelect v-else-if="areaKind(field.name)" :kind="areaKind(field.name)!" :value="modelValue[field.name]" :province="modelValue[field.name.startsWith('reg_') ? 'reg_prov_id' : 'prov_id']" :city="modelValue[field.name.startsWith('reg_') ? 'reg_area_id' : 'area_id']" @update:value="value => emit('update:modelValue', selectArea(modelValue, field.name, value))" />
        <a-select
          v-else-if="field.name === 'mcc' && !nested"
          :value="modelValue[field.name]"
          :options="huifupayMccOptions"
          show-search
          :filter-option="filterHuifupayMcc"
          placeholder="请选择行业，支持名称或 MCC 编码搜索"
          allow-clear
          @update:value="value => change(field.name, value)"
        />
        <a-select v-else-if="enumOptions(field)" :value="modelValue[field.name]" @update:value="value => change(field.name, value)" :options="enumOptions(field)" show-search :filter-option="filterEnumOption" :placeholder="'请选择' + field.label" allow-clear />
        <a-form-item-rest v-else-if="field.kind === 'json' && field.definition">
          <FlatBusinessField v-if="businessFlat" :name="field.name" :definition="field.definition" :model-value="modelValue[field.name]" :basic="basic || {}" :individual="individual" :application-id="applicationId" :upload-material="uploadMaterial" :load-material="loadMaterial" :ensure-application="ensureApplication" @update:model-value="value => change(field.name, value)" @error="value => emit('error', value)" />
          <StructuredField v-else :required-only="requiredOnly" :definition="field.definition" :model-value="modelValue[field.name]" :individual="individual" :application-id="applicationId" :upload-material="uploadMaterial" :load-material="loadMaterial" :ensure-application="ensureApplication" @update:model-value="value => change(field.name, value)" @error="value => emit('error', value)" />
        </a-form-item-rest>
        <BranchSelect v-else-if="field.name === 'branch_code'" :value="modelValue[field.name]" @select="(value, option) => emit('update:modelValue', selectBranch(modelValue, value, option))" />
        <a-textarea v-else-if="field.kind === 'json'" :value="modelValue[field.name]" :rows="4" :maxlength="field.maxLength" :placeholder="jsonHint(field.name)" @update:value="value => change(field.name, value)" />
        <a-input-password v-else-if="field.kind === 'password'" :value="modelValue[field.name]" :maxlength="field.maxLength" autocomplete="new-password" @update:value="value => change(field.name, value)" />
        <a-date-picker v-else-if="field.kind === 'date' || field.name.endsWith('_date')" :value="modelValue[field.name] || undefined" format="YYYY-MM-DD" :value-format="field.valueFormat || 'YYYYMMDD'" :placeholder="'请选择' + field.label" style="width: 100%" allow-clear @update:value="value => change(field.name, value || undefined)" />
        <a-input v-else :value="modelValue[field.name]" :maxlength="field.maxLength" :placeholder="field.label" autocomplete="off" @update:value="value => change(field.name, value)" />
      </a-form-item>
    </a-col>
  </a-row>
</template>

<script setup lang="ts">
import { inject, reactive } from 'vue'
import { resolveMaterialFileType } from '../../utils/huifupayMaterials'
import { getFieldEnumOptions, filterEnumOption } from '../../utils/huifupayEnums'
import SettlementCard from './SettlementCard.vue'
import StructuredField from './StructuredField.vue'
import FlatBusinessField from './FlatBusinessField.vue'
import BranchSelect from './BranchSelect.vue'
import { selectBranch } from '../../utils/huifupayBranches'
import AreaSelect from './AreaSelect.vue'
import { areaKind, selectArea } from '../../utils/huifupayAreas'
import MaterialImage from './MaterialImage.vue'
import { huifupayMccOptions, filterHuifupayMcc } from '../../utils/huifupayOptions'
const props = defineProps<{ fields: any[]; modelValue: Record<string, any>; applicationId?: number; individual?: boolean; section?: string; nested?: boolean; businessFlat?: boolean; basic?: Record<string, any>; requiredOnly?: boolean; uploadMaterial: Function; loadMaterial?: Function; ensureApplication?: () => Promise<number> }>()
const readOnly = inject('jeepayApplymentReadOnly', false)
const emit = defineEmits(['update:modelValue', 'uploaded', 'error'])
const uploading = reactive<Record<string, boolean>>({})
const options: Record<string, any[]> = {
  busi_type: [{ value: '1', label: '实体' }, { value: '2', label: '虚拟' }],
  scene_type: [{ value: 'ONLINE', label: '线上经营' }, { value: 'OFFLINE', label: '线下经营' }, { value: 'ALL', label: '线上及线下' }],
  ent_type: [{ value: '1', label: '政府机构' }, { value: '2', label: '国营企业' }, { value: '3', label: '私营企业' }, { value: '4', label: '外资企业' }, { value: '5', label: '个体工商户' }, { value: '6', label: '其他组织' }, { value: '7', label: '事业单位' }, { value: '9', label: '业主委员会' }],
  license_validity_type: [{ value: '0', label: '固定期限' }, { value: '1', label: '长期有效' }],
  legal_cert_validity_type: [{ value: '0', label: '固定期限' }, { value: '1', label: '长期有效' }],
}
function enumOptions(field: any) { return getFieldEnumOptions(field, props.modelValue[field.name], options[field.name]) }
function change(name: string, value: any) { emit('update:modelValue', { ...props.modelValue, [name]: value }) }
function jsonHint(name: string) { return '按渠道字段说明填写 JSON 对象或数组，提交前会校验格式' }
async function upload(field: any, file: File) {
  if (readOnly) return false
  if ((!props.applicationId && !props.ensureApplication) || uploading[field.name]) return false
  if (!file.size) { emit('error', '请选择非空图片'); return false }
  if (!/\.(jpe?g|png|bmp)$/i.test(file.name)) { emit('error', '仅支持 JPG/PNG/BMP 图片'); return false }
  if (file.size > 2 * 1024 * 1024) { emit('error', '图片不能超过 2MB'); return false }
  uploading[field.name] = true
  try {
    const type = resolveMaterialFileType(field, props.modelValue)
    if (!/^F\d{2,4}$/.test(type)) throw new Error('该材料的上传类型尚未配置，请联系运营核对')
    const applicationId = props.applicationId || await props.ensureApplication?.()
    if (!applicationId) throw new Error('请先选择商户应用')
    const result = await props.uploadMaterial(applicationId, type, file)
    if (props.applicationId !== applicationId) return false
    const next = { ...props.modelValue, [field.name]: result.value }
    if (field.name === 'file_id' && props.fields.some(item => item.name === 'file_type')) next.file_type = type
    emit('update:modelValue', next); emit('uploaded')
  } catch (error: any) { emit('error', error.msg || error.message || '上传失败，请稍后重试') }
  finally { uploading[field.name] = false }
  return false
}
</script>

