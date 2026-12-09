<template>
  <a-collapse class="mg-b-30">
    <a-collapse-panel key="realNames" header="微信／支付宝实名认证">
      <a-alert v-if="error" type="error" :message="error" show-icon class="mg-b-30" />
      <div class="mg-b-30">
        <a-button :loading="busy" @click="load">刷新实名记录</a-button>
        <a-typography-paragraph type="secondary" style="margin-top: 8px">按支付渠道、子渠道和业务类型分别办理；本人确认与授权仍需扫码完成。</a-typography-paragraph>
      </div>
      <a-empty v-if="!busy && !records.length" description="尚无可办理的支付渠道，请先查询业务开通结果" />
      <a-card v-for="record in records" :key="record.id" class="mg-b-30" :title="`${record.channel === 'WX' ? '微信' : '支付宝'} · ${record.payChannelId || '默认子渠道'} · ${realNameSceneLabel(record.channel, record.payScene)}`">
        <a-descriptions :column="{ xs: 1, sm: 2 }" size="small">
          <a-descriptions-item label="实名申请">{{ realNameStateLabel(record.state) }}</a-descriptions-item>
          <a-descriptions-item label="实名授权">{{ realNameAuthLabel(record.authorizeState) }}</a-descriptions-item>
          <a-descriptions-item label="业务开通时自动实名">{{ record.autoApply === 'Y' ? '是' : '否' }}</a-descriptions-item>
          <a-descriptions-item label="独立实名申请号">{{ record.channelApplymentId || '尚未获取' }}</a-descriptions-item>
          <a-descriptions-item label="支付子商户号">{{ record.result?.smid || '尚未获取' }}</a-descriptions-item>
          <a-descriptions-item label="更新时间">{{ time(record.updatedAt) }}</a-descriptions-item>
          <a-descriptions-item label="最近错误">{{ record.lastErrorCode || '无' }}</a-descriptions-item>
        </a-descriptions>
        <a-alert :type="['REJECTED','FAILED'].includes(record.state) ? 'warning' : 'info'" :message="realNameHint(record)" show-icon class="mg-b-30" />
        <a-alert v-if="realNameReason(record.result?.rejectReason)" type="warning" :message="'驳回原因：' + realNameReason(record.result.rejectReason)" class="mg-b-30" />
        <a-alert v-if="record.result?.code && record.result.code !== '00000000'" type="warning" :message="record.result.code" :description="record.result.description" class="mg-b-30" />
        <a-list v-if="record.result?.authorizationResults?.length" :data-source="record.result.authorizationResults" size="small" class="mg-b-30"><template #renderItem="{ item }"><a-list-item>支付宝子商户 {{ item.bank_mer_code }} · {{ realNameAuthLabel(item.check_result) }}</a-list-item></template></a-list>
        <a-space wrap class="mg-b-30">
          <a-button v-if="canQuery" :disabled="busy || Boolean(record.pendingTaskId) || !record.supported" @click="query(record)">查询实名认证结果</a-button>
          <a-button v-if="canEdit && record.canApply" type="primary" :disabled="busy" @click="edit(record)">{{ ['FAILED','REJECTED','CANCELED'].includes(record.state) ? '补正并重新提交实名' : '提交实名认证' }}</a-button>
        </a-space>
        <div v-if="record.result?.qrImage" class="mg-b-30">
          <a-typography-paragraph>请由渠道指定的联系人或法人使用微信扫码，完成确认或授权。</a-typography-paragraph>
          <a-image :src="record.result.qrImage" :width="200" :preview="false" alt="微信实名认证确认二维码" />
        </div>
        <div v-if="record.result?.qrUrl" class="mg-b-30">
          <a-typography-paragraph>请由渠道指定的联系人或法人使用支付宝扫码，完成确认。</a-typography-paragraph>
          <a-image :src="record.result.qrUrl" :width="200" :preview="false" alt="支付宝实名认证确认二维码" />
          <a :href="record.result.qrUrl" target="_blank" rel="noopener noreferrer">打开支付宝确认页面</a>
        </div>
        <a-collapse>
          <a-collapse-panel key="history" header="实名申请与查询记录">
            <a-list :data-source="record.history || []" size="small">
              <template #renderItem="{ item }"><a-list-item><div>{{ item.taskType === 'REALNAME_APPLY' ? '实名申请' : '实名查询' }} · {{ taskState(item.state) }} · {{ item.reqSeqId }}<div><a-typography-text type="secondary">{{ time(item.createdAt) }} {{ item.lastErrorCode || '' }}</a-typography-text></div></div></a-list-item></template>
            </a-list>
          </a-collapse-panel>
        </a-collapse>
      </a-card>
      <a-modal :open="Boolean(selected)" :title="`核对${selected?.channel === 'WX' ? '微信' : '支付宝'}实名认证资料`" :width="960" :mask-closable="false" :confirm-loading="busy" ok-text="确认提交实名" cancel-text="取消" @cancel="selected = null" @ok="submit">
        <a-alert type="info" show-icon message="请核对联系人、主体及材料。此次只提交实名认证，不重复开户或业务开通。材料上传完成后再提交。" class="mg-b-30" />
        <a-alert v-if="error" type="error" :message="error" show-icon class="mg-b-30" />
        <a-form layout="vertical" :model="parameters" :disabled="busy">
          <ApplymentFields v-if="selected" :fields="schema[selected.channel] || []" :model-value="parameters" nested :application-id="applicationId" :upload-material="api.upload" :load-material="api.material" @update:model-value="value => parameters = value" @error="value => error = value" />
        </a-form>
      </a-modal>
    </a-collapse-panel>
  </a-collapse>
</template>
<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import ApplymentFields from './ApplymentFields.vue'
import { realNameStateLabel, realNameAuthLabel, realNameHint, realNameSceneLabel, realNameReason } from '../../utils/huifupayRealName'
const props = defineProps<{ applicationId: number; api: any; canEdit?: boolean; canQuery?: boolean }>()
const emit = defineEmits(['updated'])
const records = ref<any[]>([]), schema = ref<any>({}), selected = ref<any>(null), parameters = ref<any>({})
const busy = ref(false), error = ref('')
const taskState = (value: string) => ({ QUEUED: '待处理', RUNNING: '处理中', SUCCESS: '响应已记录', FAILED: '失败', UNKNOWN: '结果待核验' } as Record<string, string>)[value] || value
let generation = 0
function accept(result: any) { records.value = result.records || []; schema.value = result.schema || {}; emit('updated', records.value) }
async function load() {
  if (busy.value || !props.applicationId) return
  const id = props.applicationId, token = generation
  busy.value = true; error.value = ''
  try { const result = await props.api.realNames(id); if (token === generation && id === props.applicationId) accept(result) }
  catch (e: any) { if (token === generation) error.value = e.msg || e.message || '实名记录加载失败' }
  finally { if (token === generation) busy.value = false }
}
async function query(record: any) {
  if (busy.value || record.pendingTaskId || !record.supported) return
  const token = generation, id = props.applicationId
  busy.value = true; error.value = ''
  try { const result = await props.api.realNameAction(id, record.id, 'query', { version: record.version }); if (token === generation) accept(result) }
  catch (e: any) { if (token === generation) error.value = e.msg || e.message || '实名查询未能受理' }
  finally { if (token === generation) busy.value = false }
}
async function edit(record: any) {
  if (busy.value || !record.canApply) return
  const token = generation, id = props.applicationId
  busy.value = true; error.value = ''
  try { const result = await props.api.realNameForm(id, record.id); if (token === generation) { parameters.value = result; selected.value = record } }
  catch (e: any) { if (token === generation) error.value = e.msg || e.message || '实名资料加载失败' }
  finally { if (token === generation) busy.value = false }
}
async function submit() {
  if (busy.value || !selected.value) return
  const token = generation, id = props.applicationId, record = selected.value
  const snapshot = JSON.parse(JSON.stringify(parameters.value))
  busy.value = true; error.value = ''
  try { const result = await props.api.realNameAction(id, record.id, 'apply', { version: record.version, parameters: snapshot }); if (token === generation) { accept(result); selected.value = null } }
  catch (e: any) { if (token === generation) error.value = e.msg || e.message || '实名申请未能受理' }
  finally { if (token === generation) busy.value = false }
}
function time(value: any) {
  if (value === null || value === undefined || value === '') return '—'
  const date = new Date(typeof value === 'string' && /^\d+$/.test(value) ? Number(value) : value)
  return Number.isNaN(date.getTime()) ? '—' : new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23' }).format(date)
}
watch(() => props.applicationId, () => { generation++; busy.value = false; selected.value = null; records.value = []; void load() }, { immediate: true })
const poll = setInterval(() => { if (!selected.value && records.value.some(record => record.pendingTaskId)) void load() }, 5000)
onBeforeUnmount(() => { generation++; clearInterval(poll) })
</script>
