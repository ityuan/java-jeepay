<template>
  <ApplymentPage ref="page" :api="api" :can-access="$access" :manager="false" :initial-app-id="initialAppId" @open-config="appId => configPanel?.show(appId)" />
  <MchPayIfConfigList ref="configPanel" />
</template>

<script setup lang="ts">
import { computed, getCurrentInstance, ref } from 'vue'
import { useRoute, onBeforeRouteLeave } from 'vue-router'
import request from '@/http/request'
import MchPayIfConfigList from '../mchApp/MchPayIfConfigList.vue'
import ApplymentPage from '@shared/components/applyment/ApplymentPage.vue'
import { createApplymentApi } from '@shared/utils/createApplymentApi'
const { $access } = getCurrentInstance()!.appContext.config.globalProperties
const route = useRoute()
const page = ref<any>()
const configPanel = ref<any>()
onBeforeRouteLeave(() => page.value?.confirmLeave() ?? true)
const initialAppId = computed(() => typeof route.query.appId === 'string' ? route.query.appId : '')
const api = createApplymentApi(request, '/api/mch/applyments')
</script>
