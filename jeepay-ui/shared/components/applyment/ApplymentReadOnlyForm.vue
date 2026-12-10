<template>
  <a-form layout="vertical" :model="data" :disabled="true">
    <GroupedApplymentForm :fields="fields" :business-fields="includeBusiness ? schema.BUSINESS : undefined" :model-value="data.basic || {}" :individual="individual" :required-only="true" :application-id="applicationId" :upload-material="uploadMaterial" :load-material="loadMaterial">
      <template #business>
        <BusinessApplymentForm :schema="schema" :basic="data.basic || {}" :individual="individual" :merchant="merchant" :model-value="data.business || {}" :wx-merchant-config="data.wxMerchantConfig || {}" :application-id="applicationId" :upload-material="uploadMaterial" :load-material="loadMaterial" />
      </template>
    </GroupedApplymentForm>
  </a-form>
</template>
<script setup lang="ts">
import { computed, provide } from 'vue'
import GroupedApplymentForm from './GroupedApplymentForm.vue'
import BusinessApplymentForm from './BusinessApplymentForm.vue'
import { requiredApplymentFields } from '../../utils/huifupayRequiredFields'
const props = withDefaults(defineProps<{ schema: Record<string, any>; data: Record<string, any>; individual?: boolean; merchant?: boolean; applicationId: number; includeBusiness?: boolean; uploadMaterial: Function; loadMaterial?: Function }>(), { includeBusiness: true })
provide('jeepayApplymentReadOnly', true)
const fields = computed(() => requiredApplymentFields(props.schema[props.individual ? 'INDV' : 'ENT'] || [], props.data.basic || {}, props.individual))
</script>
