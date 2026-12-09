<template>
  <a-alert v-if="invalid" type="error" show-icon message="已保存的协议或签约人资料格式异常，请先核对原资料。" />
  <template v-else>
    <a-descriptions :column="1" size="small" class="mg-b-30"><a-descriptions-item label="协议类型">电子协议</a-descriptions-item></a-descriptions>
    <a-alert v-if="legacyAgreement" type="info" show-icon message="本次编辑保存将改用电子协议，请核对签约人信息。" class="mg-b-30" />
    <ApplymentFields v-bind="$attrs" v-if="!individual" :fields="shortNameFields" :model-value="value" section="business" @update:model-value="update" @error="error => emit('error', error)" />
    <a-divider orientation="left">签约人信息</a-divider>
    <div data-applyment-field="sign_user_info"><FlatBusinessField v-bind="$attrs" name="sign_user_info" :definition="structuredDefinition('sign_user_info', individual, schema)!" :model-value="value.sign_user_info" :basic="basic" :individual="individual" @update:model-value="data => update({ ...value, sign_user_info: data })" @error="error => emit('error', error)" /></div>
    <template v-for="channel in channels" :key="channel.name">
      <a-divider orientation="left">{{ channel.label }}</a-divider>
      <a-checkbox :checked="Boolean(value[channel.name])" @update:checked="checked => toggle(channel.name, checked)">申请开通{{ channel.label }}</a-checkbox>
      <div :data-applyment-field="channel.name"><FlatBusinessField v-if="value[channel.name]" v-bind="$attrs" :name="channel.name" :definition="structuredDefinition(channel.name, individual, schema)!" :model-value="value[channel.name]" :basic="basic" :individual="individual" @update:model-value="data => update({ ...value, [channel.name]: data })" @error="error => emit('error', error)" /></div>
    </template>
    <template v-if="value.wx_conf_list && wxFields.length">
      <a-divider orientation="left">微信商户配置</a-divider>
      <a-alert type="info" show-icon message="业务开通确认成功后，系统按所选线上/线下场景自动配置。微信侧核验成功后同步 AppID 到当前应用；此接口是新增配置，成功后微信侧不支持修改或删除。请核对 AppID 主体。" class="mg-b-30" />
      <div data-applyment-field="wxMerchantConfig"><ApplymentFields v-bind="$attrs" :fields="wxFields" :model-value="wxMerchantConfig || {}" section="wxMerchantConfig" @update:model-value="data => emit('update:wxMerchantConfig', data)" @error="error => emit('error', error)" /></div>
    </template>
  </template>
</template>
<script setup lang="ts">
import { computed } from 'vue'
import ApplymentFields from './ApplymentFields.vue'
import FlatBusinessField from './FlatBusinessField.vue'
import { structuredDefinition, parseStructured } from '../../utils/huifupayStructured'
import { prepareBusiness, wechatMerchantFields } from '../../utils/huifupayBusiness'
const props = defineProps<{ modelValue: Record<string, any>; basic: Record<string, any>; individual?: boolean; schema?: Record<string, any>; wxMerchantConfig?: Record<string, any> }>()
const emit = defineEmits(['update:modelValue', 'update:wxMerchantConfig', 'error'])
const prepared = computed(() => { try { return { value: prepareBusiness(props.modelValue, props.basic, props.individual), invalid: false } } catch { return { value: props.modelValue, invalid: true } } })
const value = computed(() => prepared.value.value), invalid = computed(() => prepared.value.invalid)
const legacyAgreement = computed(() => !invalid.value && props.modelValue.agreement_info && parseStructured(props.modelValue.agreement_info, 'object').agreement_type !== '0')
const shortNameFields = computed(() => { const field = props.schema?.BUSINESS?.find((field: any) => field.name === 'short_name'); return [{ ...(field || { name: 'short_name', label: '微信／支付宝商户简称', kind: 'text', maxLength: 20 }), required: true }] })
const wxFields = computed(() => { try { return wechatMerchantFields(value.value, props.schema) } catch { return [] } })
const channels = [{ name: 'ali_conf_list', label: '支付宝' }, { name: 'wx_conf_list', label: '微信支付' }]
function update(data: any) { emit('update:modelValue', data) }
function toggle(name: string, enabled: boolean) {
  const next = { ...value.value }
  if (enabled) next[name] = JSON.stringify([{ is_check_real_name: 'N' }])
  else delete next[name]
  update(next)
}
</script>
<script lang="ts">
export default { inheritAttrs: false }
</script>
