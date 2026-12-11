<template>
  <a-descriptions :column="{ xs: 1, sm: 2 }">
    <a-descriptions-item label="渠道申请单审核">{{ auditLabel(detail.channelAuditState) }}</a-descriptions-item>
    <a-descriptions-item v-for="channel in channels" :key="channel.code" :label="`${channel.name}业务开通`">
      <a-badge :status="productBadge(detail.products?.[channel.code])" :text="productLabel(detail.products?.[channel.code])" />
    </a-descriptions-item>
    <template v-for="channel in channels" :key="`${channel.code}-reason`">
      <a-descriptions-item v-if="detail.realNameReasons?.[channel.code]?.length" :label="`${channel.name}实名说明`" :span="2">
        <div v-for="reason in detail.realNameReasons[channel.code]" :key="reason">{{ reason }}</div>
      </a-descriptions-item>
    </template>
  </a-descriptions>
  <template v-if="showAgreements">
    <a-divider orientation="left">汇付协议签署</a-divider>
    <a-list :data-source="detail.agreements || []" size="small" class="mg-b-30">
      <template #renderItem="{ item }">
        <a-list-item>
          <a-space wrap>
            <span>{{ item.name || '渠道协议' }}</span>
            <a-tag>{{ agreementLabel(item.state) }}</a-tag>
            <a v-if="item.link && ['PENDING', 'PROCESSING'].includes(item.state)" :href="item.link" target="_blank" rel="noopener noreferrer">前往签署</a>
          </a-space>
        </a-list-item>
      </template>
      <template #emptyText>尚未查询到协议信息，请查询渠道结果</template>
    </a-list>
    <a-typography-paragraph type="secondary">微信商户授权与汇付电子协议签署分别办理；微信业务开通成功不代表汇付协议已签署或应用已具备收款条件。</a-typography-paragraph>
  </template>
</template>

<script setup lang="ts">
defineProps<{ detail: Record<string, any>; showAgreements?: boolean }>()
const channels = [{ code: 'WX', name: '微信' }, { code: 'ALI', name: '支付宝' }]
const productLabel = (state?: string) => ({ OPENED: '已开通', PENDING: '办理中', FAILED: '开通失败', NOT_CONFIRMED: '渠道未返回开通结果' }[state || ''] || '尚未查询到结果')
const productBadge = (state?: string) => state === 'OPENED' ? 'success' : state === 'FAILED' ? 'error' : state === 'PENDING' ? 'processing' : 'default'
const auditLabel = (state?: string) => ({ APPROVED: '审核通过', REVIEWING: '审核中', REJECTED: '审核未通过', UNKNOWN: '结果待核验' }[state || ''] || '尚未查询到结果')
const agreementLabel = (state?: string) => ({ SIGNED: '已签署', PENDING: '待签署', PROCESSING: '签署中', FAILED: '签署失败或已失效', NOT_REQUIRED: '无需电子签署', UNKNOWN: '结果待核验' }[state || ''] || '结果待核验')
</script>
