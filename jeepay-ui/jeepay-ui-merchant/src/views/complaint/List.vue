<template><ComplaintPage :api="api" :can-access="$access" :manager="false" /></template>
<script setup lang="ts">
import { getCurrentInstance } from 'vue'
import request from '@/http/request'
import ComplaintPage from '@shared/components/complaint/ComplaintPage.vue'
import { createComplaintApi } from '@shared/utils/createComplaintApi'
const { $access } = getCurrentInstance()!.appContext.config.globalProperties
const api = createComplaintApi(request, '/api/mch/complaints')
</script>
