<template>
  <a-divider orientation="left">渠道进件配置</a-divider>
  <a-form-item label="是否支持进件"><a-radio-group :value="modelValue.isSupportApplyment || 0" @change="event => toggle(event.target.value)"><a-radio :value="1">支持</a-radio><a-radio :value="0">不支持</a-radio></a-radio-group></a-form-item>
  <template v-if="modelValue.isSupportApplyment === 1">
    <a-alert type="info" show-icon message="新进件使用此处发布的 JSON，包含开户、业务、嵌套字段、实名及微信商户配置；可维护标签、分组、顺序与选项。接口字段和服务端必填约束保留在渠道适配器。修改后更新版本，历史申请使用原快照。" class="mg-b-30" />
    <a-form-item label="进件表单版本" required><a-input :value="modelValue.applymentVersion" :maxlength="64" @update:value="value => update('applymentVersion', value)" /></a-form-item>
    <a-form-item label="进件说明"><a-textarea :value="modelValue.applymentDesc" :maxlength="500" @update:value="value => update('applymentDesc', value)" /></a-form-item>
    <a-form-item label="进件表单定义 JSON" required><a-textarea :value="modelValue.applymentParams" :rows="12" @update:value="value => { update('applymentParams', value); preview = null }" /></a-form-item>
    <a-space class="mg-b-30"><a-button @click="format">格式化 JSON</a-button><a-button @click="showPreview">表单预览</a-button></a-space>
    <a-alert v-if="error" type="error" :message="error" show-icon class="mg-b-30" />
    <template v-if="preview"><a-radio-group v-model:value="subject" class="mg-b-30"><a-radio-button value="ENT">企业／个体户</a-radio-button><a-radio-button value="INDV">个人</a-radio-button><a-radio-button value="BUSINESS">业务配置</a-radio-button><a-radio-button v-if="preview.WX_MERCHANT" value="WX_MERCHANT">微信商户配置</a-radio-button><a-radio-button v-if="preview.REALNAME" value="REALNAME_WX">微信实名</a-radio-button><a-radio-button v-if="preview.REALNAME" value="REALNAME_ALI">支付宝实名</a-radio-button></a-radio-group><a-form layout="vertical" :model="sample" disabled><GroupedApplymentForm :fields="previewFields" :required-only="['ENT','INDV'].includes(subject)" v-model="sample" :upload-material="previewUpload" /></a-form><a-typography-paragraph type="secondary">预览不保存资料、不上传图片，也不会发起渠道请求。保存时还会执行服务端协议校验。</a-typography-paragraph></template>
  </template>
</template>
<script setup lang="ts">
import { ref, computed } from 'vue'
import { requiredApplymentFields } from '../../utils/huifupayRequiredFields'
import GroupedApplymentForm from './GroupedApplymentForm.vue'
const props = defineProps<{ modelValue: any; loadTemplate: () => Promise<any> }>()
const emit = defineEmits(['update:modelValue'])
const error = ref(''), preview = ref<any>(null), sample = ref<any>({}), subject = ref('ENT')
const previewFields = computed(() => subject.value.startsWith('REALNAME_') ? preview.value?.REALNAME?.[subject.value.slice(9)] || [] : ['BUSINESS','WX_MERCHANT'].includes(subject.value) ? preview.value?.[subject.value] || [] : requiredApplymentFields(preview.value?.[subject.value] || [], sample.value, subject.value === 'INDV'))
function update(key: string, value: any) { emit('update:modelValue', { ...props.modelValue, [key]: value }) }
async function toggle(value: number) {
  error.value = ''; preview.value = null
  if (value === 1 && !props.modelValue.applymentParams) {
    try { const schema = await props.loadTemplate(); emit('update:modelValue', { ...props.modelValue, isSupportApplyment: 1, applymentVersion: schema.version, applymentParams: JSON.stringify(schema, null, 2) }) }
    catch (e: any) { error.value = e.msg || e.message || '该接口尚未安装进件适配器' }
  } else update('isSupportApplyment', value)
}
function parse() { const schema = JSON.parse(props.modelValue.applymentParams); if (!schema || !['ENT','INDV','BUSINESS'].every(key => Array.isArray(schema[key]))) throw new Error('请提供包含 ENT、INDV、BUSINESS 数组的对象'); return schema }
function format() { try { error.value = ''; update('applymentParams', JSON.stringify(parse(), null, 2)) } catch (e: any) { error.value = e.message } }
function showPreview() { try { error.value = ''; preview.value = parse(); sample.value = {} } catch (e: any) { error.value = e.message } }
async function previewUpload() { throw new Error('预览不上传材料') }
</script>
