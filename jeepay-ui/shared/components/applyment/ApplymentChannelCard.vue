<template>
  <div class="jeepay-card-content" style="height: 300px">
    <div class="jeepay-card-content-header" :style="{ backgroundColor: channel.bgColor, height: '150px' }">
      <img v-if="channel.icon" :src="channel.icon" :alt="channel.ifName" style="height: 60px" />
    </div>
    <div class="jeepay-card-content-body" style="height: 100px">
      <div class="title">{{ channel.ifName }}</div>
      <a-tooltip :title="channel.reason || channel.applymentDesc">
        <a-badge :status="selected ? 'processing' : channel.available ? 'success' : channel.canReuse ? 'success' : channel.existingId || channel.sourceId ? 'warning' : 'error'" :text="selected ? '已选择' : channel.available ? (channel.canReuse ? '可新建或复用' : '可申请') : channel.canReuse ? '可复用账户' : channel.existingId ? '当前应用已有记录' : channel.sourceId ? '来源待确认' : '不可申请'" />
      </a-tooltip>
    </div>
    <div class="jeepay-card-ops">
      <a v-if="channel.existingId && canView" href="#" :title="`继续原申请 ${channel.existingNo}`" @click.prevent="emit('resume', channel.existingId)">继续原申请 <RightOutlined style="font-size: 13px" /></a>
      <template v-else>
        <a v-if="channel.available" href="#" :aria-current="selected ? 'true' : undefined" @click.prevent="emit('select', channel)">{{ selected ? '已选择新建' : '新建进件' }} <RightOutlined style="font-size: 13px" /></a>
        <a v-if="channel.canReuse && canReuse" href="#" @click.prevent="emit('reuse', channel)">复用至当前应用 <RightOutlined style="font-size: 13px" /></a>
        <a v-else-if="channel.sourceId && canView" href="#" :title="`来源应用 ${channel.sourceAppId} · ${channel.sourceNo}`" @click.prevent="emit('resume', channel.sourceId)">查看来源进件 <RightOutlined style="font-size: 13px" /></a>
        <a-tooltip v-if="!channel.available && !channel.canReuse && !channel.sourceId" :title="channel.reason"><span>暂不可申请</span></a-tooltip>
      </template>
    </div>
  </div>
</template>
<script setup lang="ts">
import { RightOutlined } from '@ant-design/icons-vue'
defineProps<{ channel: any; selected?: boolean; canView?: boolean; canReuse?: boolean }>()
const emit = defineEmits(['select', 'resume', 'reuse'])
</script>
<style lang="less" scoped>
@import "@shared/styles/pay-interface-card.less";
</style>
