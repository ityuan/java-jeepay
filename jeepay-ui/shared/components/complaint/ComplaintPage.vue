<template>
  <page-header-wrapper>
    <a-card>
      <a-tabs v-model:active-key="source" :tab-bar-style="{ margin: 0, padding: '0 30px' }" @change="tabChanged">
        <a-tab-pane v-for="item in complaintSources" :key="item.key" :tab="item.tab" />
      </a-tabs>
      <div class="table-page-search-wrapper">
        <a-form layout="inline" class="table-head-ground" :model="filters">
          <div class="table-layer">
            <IdentitySelect v-if="manager" v-model:value="filters.mchNo" kind="merchant" class="table-head-layout" placeholder="商户" @change="filters.appId = undefined" />
            <IdentitySelect v-model:value="filters.appId" kind="application" :mch-no="filters.mchNo" class="table-head-layout" placeholder="应用 AppID" />
            <jeepay-text-up v-model:value="filters.complaintNo" placeholder="本系统／渠道客诉单号" @press-enter="load(1)" />
            <a-select v-model:value="filters.localState" :options="localStates" placeholder="本地办理状态" allow-clear class="table-head-layout" />
            <span class="table-head-layout"><a-space><a-button type="primary" :loading="loading" @click="load(1)">查询</a-button><a-button @click="reset">重置</a-button></a-space></span>
          </div>
        </a-form>
      </div>
      <JeepayTable
        :key="source"
        ref="infoTable"
        :init-data="false"
        :req-table-data-func="reqTableDataFunc"
        :table-columns="columns"
        :search-data="filters"
        :page-size="20"
        :show-size-changer="false"
        row-key="id"
      >
        <template #opRow>
          <a-space wrap>
            <a-button v-if="can('SYNC')" type="primary" :disabled="!enabled || busy" @click="openSync">同步渠道客诉</a-button>
            <a-typography-text v-if="activeTask" type="secondary">{{ complaintLabel(activeTask.action) }} · {{ complaintLabel(activeTask.state) }} · 任务 {{ activeTask.id }}</a-typography-text>
          </a-space>
        </template>
        <template #data-view>
          <a-alert v-if="error" type="error" :message="error" class="mg-b-30" show-icon closable @close="error = ''" />
        </template>
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'number'"><a-button type="link" :disabled="!can('VIEW')" @click="show(record.id)">{{ record.channelComplaintNo }}</a-button><div><a-typography-text type="secondary">{{ record.complaintNo }}</a-typography-text></div></template>
          <template v-else-if="column.key === 'merchant'"><div>{{ record.mchName || record.mchNo }}</div><a-typography-text type="secondary">{{ record.mchNo }}</a-typography-text></template>
          <template v-else-if="column.key === 'app'"><span>{{ record.appId || '待匹配订单应用' }}</span></template>
          <template v-else-if="column.key === 'channel'"><a-tag>{{ channelLabel(source, record.channelState) }}</a-tag></template>
          <template v-else-if="column.key === 'local'"><a-tag :color="record.localState === 'COMPLETED' ? 'green' : 'blue'">{{ complaintLabel(record.localState) }}</a-tag></template>
          <template v-else-if="column.key === 'time'">{{ complaintTime(record.complaintTime) }}</template>
          <template v-else-if="column.key === 'operation'"><a-button type="link" :disabled="!can('VIEW')" @click="show(record.id)">详情／处理</a-button></template>
        </template>
      </JeepayTable>
    </a-card>

    <a-modal v-model:open="syncOpen" title="同步汇付斗拱客诉" :confirm-loading="busy" :ok-button-props="{ disabled: !syncForm.appId || !syncForm.dates?.length }" @ok="sync">
      <a-form layout="vertical" :model="syncForm">
        <a-form-item label="商户" v-if="manager"><IdentitySelect v-model:value="syncForm.mchNo" kind="merchant" @change="syncForm.appId = undefined" /></a-form-item>
        <a-form-item label="应用" required><IdentitySelect v-model:value="syncForm.appId" kind="application" :mch-no="syncForm.mchNo" /></a-form-item>
        <a-form-item label="投诉日期" required><a-range-picker v-model:value="syncForm.dates" value-format="YYYY-MM-DD" /></a-form-item>
        <a-form-item label="渠道客诉单号（选填）"><a-input v-model:value="syncForm.complaintNo" :maxlength="64" /></a-form-item>
        <a-alert type="info" show-icon message="按所选应用的汇付商户账户查询并接续分页。共用该汇付账户的应用不会重复生成客诉单；应用归属由实际支付订单确认。" />
      </a-form>
    </a-modal>

    <a-drawer v-model:open="detailOpen" title="客诉详情" width="min(1100px, 100vw)" @close="closeDetail">
      <a-spin :spinning="detailLoading">
        <template v-if="detail.id">
          <a-descriptions bordered :column="{ xs: 1, sm: 2 }" class="mg-b-30">
            <a-descriptions-item label="渠道客诉单号">{{ detail.channelComplaintNo }}</a-descriptions-item>
            <a-descriptions-item label="来源">{{ complaintSources.find(s => s.key === detail.sourceType)?.tab }} · 汇付斗拱</a-descriptions-item>
            <a-descriptions-item label="商户号">{{ detail.mchNo }}</a-descriptions-item>
            <a-descriptions-item label="应用 AppID">{{ detail.appId || '暂未匹配，归属商户不受影响' }}</a-descriptions-item>
            <a-descriptions-item label="渠道状态">{{ channelLabel(detail.sourceType, detail.channelState) }}</a-descriptions-item>
            <a-descriptions-item label="本地办理状态">{{ complaintLabel(detail.localState) }}</a-descriptions-item>
            <a-descriptions-item label="投诉时间">{{ complaintTime(detail.complaintTime) }}</a-descriptions-item>
            <a-descriptions-item label="最近同步">{{ complaintTime(detail.syncedAt) }}</a-descriptions-item>
            <a-descriptions-item label="处理人">{{ detail.assignedUid || '未分派' }}</a-descriptions-item>
            <a-descriptions-item label="汇付商户号">{{ detail.channelMchNo }}</a-descriptions-item>
            <a-descriptions-item label="渠道交易号">{{ detail.payload?.transaction_id || detail.payload?.transaction_no || '—' }}</a-descriptions-item>
            <a-descriptions-item :label="detail.sourceType === 'HOTLINE_400' ? '订单金额（渠道原值）' : '订单金额（分）'">{{ detail.payload?.amount || detail.payload?.transaction_amount || '—' }}</a-descriptions-item>
            <template v-if="detail.sourceType === 'HOTLINE_400'">
              <a-descriptions-item label="投诉联系方式">{{ detail.payload?.user_phone_number || '—' }}</a-descriptions-item>
              <a-descriptions-item label="优先级">{{ ({ '2': '低', '5': '一般', '8': '紧急', '10': '非常紧急' })[detail.payload?.priority] || '—' }}</a-descriptions-item>
              <a-descriptions-item label="渠道自动退款">{{ detail.payload?.auto_refund_flag === '1' ? '是' : '否' }} · {{ detail.payload?.refund_result === 'S' ? '成功' : detail.payload?.refund_result === 'F' ? '失败' : '暂无结果' }}</a-descriptions-item>
              <a-descriptions-item label="自动退款备注">{{ detail.payload?.fail_reason || '—' }}</a-descriptions-item>
            </template>
            <template v-else>
              <a-descriptions-item label="申请退款金额（分）">{{ detail.payload?.apply_refund_amount || '—' }}</a-descriptions-item>
              <a-descriptions-item label="待回复留言">{{ detail.payload?.incoming_user_response === '1' ? '有' : '无' }}</a-descriptions-item>
              <a-descriptions-item label="全额退款">{{ detail.payload?.complaint_full_refunded === '1' ? '是' : '否／尚未确认' }}</a-descriptions-item>
              <a-descriptions-item label="渠道联系方式">{{ detail.payload?.payer_phone ? '渠道返回加密联系方式，请在渠道后台查看' : '未提供' }}</a-descriptions-item>
            </template>
            <a-descriptions-item label="投诉内容" :span="2">{{ detail.payload?.complaint_detail || detail.payload?.content || '—' }}</a-descriptions-item>
            <a-descriptions-item label="问题描述" :span="2">{{ detail.payload?.problem_description || detail.payload?.remark || '—' }}</a-descriptions-item>
          </a-descriptions>
          <a-alert v-if="detail.lastErrorCode" class="mg-b-30" type="warning" show-icon :message="detail.lastErrorCode" :description="detail.lastErrorDesc" />
          <a-alert v-if="detail.pendingTaskId" class="mg-b-30" type="warning" show-icon message="存在执行中或结果待核验的渠道处理请求。请查询渠道与协商记录，核验前不会重复提交。" />
          <a-space wrap class="mg-b-30">
            <a-button v-if="can('VIEW')" :disabled="busy || !detail.channelEnabled" @click="channelAction('query')">查询渠道结果</a-button>
            <a-button v-if="detail.sourceType === 'WECHAT' && can('VIEW')" :disabled="busy || !detail.channelEnabled" @click="channelAction('history', { page: historyPage })">查询协商历史（第 {{ historyPage }} 页）</a-button>
            <a-button v-if="canHandle && detail.sourceType !== 'ALIPAY'" type="primary" :disabled="blocked" @click="openAction('reply')">回复用户</a-button>
            <a-button v-if="canHandle && detail.sourceType === 'WECHAT'" :disabled="blocked" @click="openAction('refundFeedback')">反馈退款审批</a-button>
            <a-popconfirm v-if="canHandle && detail.sourceType === 'WECHAT'" title="向微信反馈处理完成？最终状态仍以渠道查询为准。" @confirm="channelAction('complete')"><a-button :disabled="blocked">反馈处理完成</a-button></a-popconfirm>
            <a-button v-if="can('HANDLE')" :disabled="busy" @click="openAction('local')">记录本地办理</a-button>
            <a-button v-if="manager && can('ASSIGN')" :disabled="busy" @click="openAssign">分派处理人</a-button>
            <a-button v-if="can('HANDLE') && detail.tasks?.some(t => t.id === detail.pendingTaskId && t.state === 'UNKNOWN')" :disabled="busy" @click="openAction('resolveUnknown')">核验原请求</a-button>
          </a-space>
          <a-divider orientation="left">关联支付订单</a-divider>
          <a-list :data-source="detail.orders || []" :locale="{ emptyText: '尚未匹配支付订单，不自动归入默认应用' }"><template #renderItem="{ item }"><a-list-item><a-descriptions :column="1"><a-descriptions-item label="Jeepay 订单号">{{ item.payOrderId }}</a-descriptions-item><a-descriptions-item label="商户订单号">{{ item.mchOrderNo }}</a-descriptions-item><a-descriptions-item label="应用">{{ item.appId }}</a-descriptions-item></a-descriptions></a-list-item></template></a-list>
          <a-divider orientation="left">投诉凭证</a-divider>
          <a-space wrap><a-button v-for="(url, i) in complaintMedia(detail.payload)" :key="url" :disabled="busy" @click="previewChannel(url)">查看凭证 {{ i + 1 }}</a-button><a-typography-text v-if="!complaintMedia(detail.payload).length" type="secondary">暂无投诉凭证</a-typography-text></a-space>
          <a-divider orientation="left">渠道操作任务</a-divider>
          <a-list :data-source="detail.tasks || []"><template #renderItem="{ item }"><a-list-item><a-list-item-meta :title="`${complaintLabel(item.action)} · ${complaintLabel(item.state)}`" :description="`${complaintTime(item.createdAt)} ${item.errorDesc || ''}`" /><a-button type="link" :disabled="busy" @click="resumeTask(item.id)">查看执行结果</a-button></a-list-item></template></a-list>
          <a-divider orientation="left">协商与办理记录</a-divider>
          <a-pagination v-if="detail.sourceType === 'WECHAT'" v-model:current="historyPage" simple :page-size="50" :total="historyTotal" @change="channelAction('history', { page: historyPage })" />
          <a-list :data-source="detail.records || []"><template #renderItem="{ item }"><a-list-item><div><a-typography-text strong>{{ item.summary }}</a-typography-text><div>{{ complaintTime(item.payload?.operate_time || item.createdAt) }} · {{ item.payload?.operator || item.operatorSysType }}</div><a-typography-paragraph>{{ item.payload?.operate_details || item.payload?.content || item.payload?.description || item.payload?.channelState || '' }}</a-typography-paragraph><a-typography-paragraph v-if="item.payload?.decision">审批意见：{{ item.payload.decision === 'APPROVE' ? '同意退款' : '拒绝退款' }}；{{ item.payload.decision === 'APPROVE' ? `预计 ${item.payload.refundDays} 个工作日内发起退款` : item.payload.rejectReason }}</a-typography-paragraph><a-space wrap><a-button v-for="(url, i) in complaintMedia(item.payload)" :key="url" type="link" :disabled="busy" @click="previewChannel(url)">协商凭证 {{ i + 1 }}</a-button></a-space></div></a-list-item></template></a-list>
        </template>
      </a-spin>
    </a-drawer>

    <a-modal v-model:open="actionOpen" :title="actionTitle" :confirm-loading="busy" :ok-button-props="{ disabled: busy }" @ok="submitAction">
      <a-form layout="vertical" :model="actionForm">
        <template v-if="actionName === 'refundFeedback'"><a-alert class="mg-b-30" type="info" show-icon message="此操作仅向微信反馈审批意见，不会发起退款。实际退款请使用系统原退款流程。" /><a-form-item label="审批意见" required><a-radio-group v-model:value="actionForm.decision"><a-radio value="APPROVE">同意退款</a-radio><a-radio value="REJECT">拒绝退款</a-radio></a-radio-group></a-form-item><a-form-item v-if="actionForm.decision === 'APPROVE'" label="预计多少个工作日内发起退款（0 为当天）" required><a-input-number v-model:value="actionForm.refundDays" :min="0" :max="9999" :precision="0" /></a-form-item><a-form-item v-else label="拒绝原因" required><a-textarea v-model:value="actionForm.rejectReason" :maxlength="200" show-count /></a-form-item></template>
        <a-form-item v-if="actionName === 'local'" label="本地办理状态" required><a-select v-model:value="actionForm.localState" :options="localStates" /></a-form-item>
        <a-form-item v-if="actionName === 'assign'" label="处理人"><a-select v-model:value="actionForm.assignedUid" :options="assignees" show-search option-filter-prop="label" allow-clear placeholder="选择运营人员，清空则取消分派" /></a-form-item>
        <template v-else>
          <a-form-item :label="actionName === 'refundFeedback' ? '备注（选填）' : '处理说明／回复内容'" :required="actionName !== 'refundFeedback'"><a-textarea v-model:value="actionForm.content" :maxlength="contentLimit" :rows="4" show-count /></a-form-item>
          <template v-if="actionName === 'reply' || (actionName === 'refundFeedback' && actionForm.decision === 'REJECT')">
            <template v-if="detail.sourceType === 'WECHAT'">
              <a-form-item label="举证图片（最多四张，每张 2MB）"><a-form-item-rest><a-upload :before-upload="uploadEvidence" :show-upload-list="false" accept="image/jpeg,image/png,image/bmp" :disabled="busy"><a-button :disabled="busy">上传举证图片</a-button></a-upload></a-form-item-rest></a-form-item>
              <a-checkbox-group v-model:value="actionForm.attachmentIds"><a-space direction="vertical"><div v-for="a in detail.attachments?.filter(a => a.state === 'SUCCESS')" :key="a.id"><a-checkbox :value="a.id">举证图片 {{ a.id }}</a-checkbox><a-button type="link" @click="previewLocal(a.id)">预览</a-button></div></a-space></a-checkbox-group>
              <template v-if="actionName === 'reply'"><a-form-item label="跳转链接（选填，仅 HTTPS）"><a-input v-model:value="actionForm.jumpUrl" :maxlength="512" /></a-form-item><a-form-item v-if="actionForm.jumpUrl" label="链接文案" required><a-input v-model:value="actionForm.jumpUrlText" :maxlength="20" /></a-form-item></template>
            </template>
            <a-form-item v-else label="附件图片 HTTPS 地址（选填，每行一条，最多五条）"><a-textarea v-model:value="actionForm.urlText" :rows="3" /><a-typography-text type="secondary">400 接口接收可公开访问的图片地址，与微信 F246 材料接口不同。</a-typography-text></a-form-item>
          </template>
          <a-checkbox v-if="actionName === 'resolveUnknown'" v-model:checked="actionForm.confirmed">已核对渠道后台及协商记录，确认原请求结果，解除待核验限制</a-checkbox>
        </template>
      </a-form>
    </a-modal>
    <a-modal v-model:open="imageOpen" title="客诉图片" :footer="null"><a-image :src="imageUrl" :preview="false" :width="'100%'" /></a-modal>
  </page-header-wrapper>
</template>

<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, reactive, ref, nextTick } from 'vue'
import { message } from 'ant-design-vue'
import IdentitySelect from '../IdentitySelect/IdentitySelect.vue'
import JeepayTable from '../JeepayTable/JeepayTable.vue'
import { complaintSources, complaintLabel, channelLabel, complaintTime, complaintMedia, localStates, pictureData } from '../../utils/complaint'
const props = defineProps<{ api: any; canAccess: (key: string) => boolean; manager?: boolean }>()
const can = (action: string) => props.canAccess(`ENT_COMPLAINT_${action}`)
const source = ref('WECHAT'), enabled = ref(false), rows = ref<any[]>([]), total = ref(0), page = ref(1), loading = ref(false), error = ref(''), busy = ref(false)
const infoTable = ref<any>()
const filters = reactive<any>({}), syncForm = reactive<any>({}), syncOpen = ref(false), activeTask = ref<any>()
const detail = ref<any>({}), detailOpen = ref(false), detailLoading = ref(false), historyPage = ref(1), historyTotal = ref(0)
const actionOpen = ref(false), actionName = ref(''), actionForm = reactive<any>({}), assignees = ref<any[]>([])
const imageOpen = ref(false), imageUrl = ref('')
const canHandle = computed(() => can('HANDLE') && detail.value.channelEnabled)
const blocked = computed(() => busy.value || !!detail.value.pendingTaskId || ['COMPLETED', 'WITHDRAWN'].includes(detail.value.normalizedState))
const contentLimit = computed(() => actionName.value === 'reply' && detail.value.sourceType === 'WECHAT' || actionName.value === 'refundFeedback' ? 200 : 3000)
const actionTitle = computed(() => ({ reply: '回复用户', refundFeedback: '反馈退款审批', local: '记录本地办理', assign: '分派处理人', resolveUnknown: '核验原渠道请求' } as Record<string, string>)[actionName.value])
const columns = reactive([
  { title: '客诉单号', key: 'number' }, { title: '商户', key: 'merchant' }, { title: '应用', key: 'app' },
  { title: '渠道状态', key: 'channel' }, { title: '本地状态', key: 'local' }, { title: '投诉时间', key: 'time' }, { title: '操作', key: 'operation', width: 120 },
])
let alive = true, listGeneration = 0, detailGeneration = 0
const waiters = new Map<ReturnType<typeof setTimeout>, () => void>()
const pause = () => new Promise<void>(resolve => { const timer = setTimeout(() => { waiters.delete(timer); resolve() }, 2000); waiters.set(timer, resolve) })
const key = () => { const bytes = new Uint8Array(16); crypto.getRandomValues(bytes); return Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('') }
function fail(e: any) { if (alive) { error.value = e.msg || e.message || '操作失败，请重试'; message.error(error.value) } }
async function loadOptions() { const o = await props.api.options(); if (alive) { enabled.value = Boolean(o.enabled) } }
async function reqTableDataFunc(params: any) {
  const generation = ++listGeneration; loading.value = true
  try {
    const result = await props.api.list({ ...params, sourceType: source.value })
    if (alive && generation === listGeneration) { rows.value = result.records || []; total.value = result.total || 0; page.value = params.pageNumber || 1; return result }
    return { records: rows.value, total: total.value }
  } catch (e) { if (generation === listGeneration) fail(e); throw e }
  finally { if (generation === listGeneration) loading.value = false }
}
async function load(p = page.value) {
  if (infoTable.value) return infoTable.value.refTable(p === 1)
  try { await reqTableDataFunc({ ...filters, pageNumber: p }) } catch { /* The request handler already displays the error. */ }
}
function tabChanged() { listGeneration++; error.value = ''; rows.value = []; total.value = 0; page.value = 1; void nextTick(() => load(1)) }

function reset() { Object.keys(filters).forEach(k => delete filters[k]); void load(1) }
async function show(id: number) { const generation = ++detailGeneration; detailLoading.value = true; detailOpen.value = true; detail.value = {}; historyPage.value = 1; historyTotal.value = 0; try { const result = await props.api.detail(id); if (alive && generation === detailGeneration) detail.value = result } catch (e) { fail(e) } finally { if (generation === detailGeneration) detailLoading.value = false } }
function closeDetail() { detailGeneration++; actionOpen.value = false }
async function refreshDetail(id: number) { const generation = detailGeneration; const result = await props.api.detail(id); if (alive && generation === detailGeneration && detailOpen.value && detail.value.id === id) detail.value = result }
function dateString(offset: number) { const date = new Date(); date.setUTCDate(date.getUTCDate() + offset); return new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(date) }
function openSync() { Object.assign(syncForm, { mchNo: filters.mchNo, appId: filters.appId, complaintNo: '', dates: [dateString(-7), dateString(0)], requestKey: key() }); syncOpen.value = true }
async function follow(task: any): Promise<any> {
  while (alive) {
    activeTask.value = task
    if (task.state === 'SUCCESS') {
      if (task.result?.nextTaskId) { task = await props.api.task(task.result.nextTaskId); continue }
      return task
    }
    if (['FAILED', 'UNKNOWN', 'RESOLVED'].includes(task.state)) throw new Error(`${complaintLabel(task.state)}：${task.errorDesc || task.errorCode || '请核对渠道结果'}`)
    await pause(); if (alive) task = await props.api.task(task.id)
  }
  throw new Error('页面已关闭')
}
async function sync() {
  if (busy.value || !syncForm.appId || !syncForm.dates?.length) return
  busy.value = true; error.value = ''
  try { const task = await props.api.sync({ appId: syncForm.appId, complaintNo: syncForm.complaintNo, sourceType: source.value, beginDate: syncForm.dates[0], endDate: syncForm.dates[1], requestKey: syncForm.requestKey }); syncOpen.value = false; await follow(task); if (alive) { message.success('同步完成'); await load(1); await loadOptions() } }
  catch (e) { fail(e); if (alive) await loadOptions().catch(() => {}) } finally { busy.value = false }
}
async function channelAction(action: string, data: any = {}) {
  if (busy.value || !detail.value.id) return
  const id = detail.value.id; busy.value = true; error.value = ''
  try { const task = await props.api.action(id, action, { ...data, requestKey: key() }); const result = await follow(task); if (alive) { if (action === 'history') historyTotal.value = Number(result.result?.total_count || 0); await refreshDetail(id); await load(); message.success('操作执行成功，当前状态以渠道查询为准') } return result }
  catch (e) { fail(e); if (alive) await refreshDetail(id).catch(() => {}) } finally { busy.value = false }
}
async function resumeTask(id: number) { if (busy.value) return; busy.value = true; const record = detail.value.id; try { const t = await follow(await props.api.task(id)); if (t.action === 'PICTURE' && t.result?.media_data) displayImage(pictureData(t.result.media_data)); if (record) await refreshDetail(record); await load(); await loadOptions() } catch (e) { fail(e) } finally { busy.value = false } }
function openAction(action: string) { actionName.value = action; Object.keys(actionForm).forEach(k => delete actionForm[k]); Object.assign(actionForm, { content: '', decision: 'APPROVE', refundDays: 0, localState: detail.value.localState, assignedUid: detail.value.assignedUid, attachmentIds: [], requestKey: key(), confirmed: false }); actionOpen.value = true }
async function openAssign() { try { assignees.value = await props.api.assignees(); openAction('assign') } catch (e) { fail(e) } }
async function submitAction() {
  if (busy.value) return
  const id = detail.value.id, action = actionName.value, payload = { ...actionForm, refundDays: String(actionForm.refundDays ?? ''), urls: (actionForm.urlText || '').split(/\r?\n/).map(s => s.trim()).filter(Boolean) }
  if (action !== 'assign' && action !== 'refundFeedback' && !payload.content?.trim()) { message.error('请填写处理说明／回复内容'); return }
  if (payload.attachmentIds.length > 4 || payload.urls.length > 5) { message.error('举证图片数量超过限制'); return }
  busy.value = true; error.value = ''
  try { const response = await props.api.action(id, action, payload); if (response.state) { actionOpen.value = false; await follow(response) } else actionOpen.value = false; if (alive) { await refreshDetail(id); await load(); message.success('操作已保存') } }
  catch (e) { fail(e); if (alive) await refreshDetail(id).catch(() => {}) } finally { busy.value = false }
}
async function uploadEvidence(file: File) {
  if (busy.value) return false
  if (file.size > 2 * 1024 * 1024 || !['image/jpeg', 'image/png', 'image/bmp'].includes(file.type)) { message.error('请选择 2MB 以内的 JPG、PNG 或 BMP 图片'); return false }
  busy.value = true; const id = detail.value.id
  try { const task = await props.api.upload(id, file, key()); await follow(task); if (alive) await refreshDetail(id) } catch (e) { fail(e) } finally { busy.value = false }
  return false
}
function displayImage(url: string) { if (imageUrl.value.startsWith('blob:')) URL.revokeObjectURL(imageUrl.value); imageUrl.value = url; imageOpen.value = true }
async function previewLocal(file: number) { try { displayImage(URL.createObjectURL(await props.api.attachment(detail.value.id, file))) } catch (e) { fail(e) } }
async function previewChannel(url: string) {
  if (detail.value.sourceType === 'WECHAT') { const t = await channelAction('picture', { mediaUrl: url }); if (t?.result?.media_data) { try { displayImage(pictureData(t.result.media_data)) } catch (e) { fail(e) } } }
  else if (/^https:\/\//i.test(url)) window.open(url, '_blank', 'noopener,noreferrer')
}
onMounted(async () => { try { await loadOptions() } catch (e) { fail(e) }; await load(1) })
onBeforeUnmount(() => { alive = false; listGeneration++; detailGeneration++; for (const [timer, resolve] of waiters) { clearTimeout(timer); resolve() }; waiters.clear(); if (imageUrl.value.startsWith('blob:')) URL.revokeObjectURL(imageUrl.value) })
</script>
