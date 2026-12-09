<template>
  <page-header-wrapper>
    <a-card>
      <div class="table-page-search-wrapper">
        <a-form layout="inline" class="table-head-ground" :model="searchData">
          <div class="table-layer">
            <jeepay-text-up v-model:value="searchData.appId" placeholder="应用AppId" @press-enter="load(1)" />
            <jeepay-text-up v-if="manager" v-model:value="searchData.mchNo" placeholder="商户号" @press-enter="load(1)" />
            <span class="table-page-search-submitButtons" style="flex-grow: 0; flex-shrink: 0">
              <a-button type="primary" :loading="loading" @click="load(1)">查询</a-button>
              <a-button style="margin-left: 8px" @click="resetSearch">重置</a-button>
            </span>
          </div>
        </a-form>
      </div>
      <JeepayTable
        ref="infoTable"
        :init-data="true"
        :req-table-data-func="reqTableDataFunc"
        :table-columns="columns"
        :search-data="searchData"
        :page-size="20"
        row-key="id"
        @btn-load-close="loading = false"
      >
        <template #opRow>
          <a-button v-if="can('ADD')" type="primary" :disabled="!schema.version" @click="create">新建</a-button>
        </template>
        <template #data-view>
          <a-alert v-if="error" class="mg-b-30" type="error" :message="error" show-icon closable @close="error = ''" />
        </template>
        <template #bodyCell="{ column, record }">
          <a-badge v-if="['basicState', 'busiState', 'configState'].includes(column.key)" :status="badgeStatus(record[column.key])" :text="label(record[column.key])" />
          <JeepayTableColumns v-else-if="column.key === 'operation'">
            <a-button v-if="can('VIEW')" type="link" @click="show(record.id)">详情</a-button>
          </JeepayTableColumns>
        </template>
      </JeepayTable>
    </a-card>

    <a-drawer
      :open="visible"
      :title="editing ? (detail.id ? '修改进件' : '新增进件') : '进件详情'"
      width="min(100vw, max(65vw, 960px))"
      :body-style="{ paddingBottom: '80px' }"
      :mask-closable="false"
      :destroy-on-close="true"
      @close="close"
    >
      <a-spin :spinning="busy">
        <a-alert v-if="error" type="error" :message="error" show-icon class="mg-b-30" />
        <template v-if="detail.id && !editing">
          <a-descriptions :column="2">
            <a-descriptions-item label="进件单号">{{ detail.applymentNo }}</a-descriptions-item>
            <a-descriptions-item label="Jeepay 应用 ID">{{ detail.appId }}</a-descriptions-item>
            <a-descriptions-item label="商户号">{{ detail.mchNo }}</a-descriptions-item>
            <a-descriptions-item label="汇付商户号">{{ detail.channelMchNo || '尚未获取' }}</a-descriptions-item>
            <a-descriptions-item label="开户审核">{{ label(detail.basicState) }}</a-descriptions-item>
            <a-descriptions-item label="业务开通">{{ label(detail.busiState) }}</a-descriptions-item>
            <a-descriptions-item label="协议签署">{{ label(detail.signState) }}</a-descriptions-item>
            <a-descriptions-item label="参数同步">{{ label(detail.configState) }}</a-descriptions-item>
            <a-descriptions-item label="缓存通知">{{ detail.cacheState === 'SENT' ? '已广播，未代表全部实例确认' : '待广播' }}</a-descriptions-item>
            <a-descriptions-item label="最近错误">{{ detail.lastErrorCode || '无' }}</a-descriptions-item>
            <a-descriptions-item label="微信实名状态">{{ (detail.realNameStates?.WX || []).map(realNameLabel).join('；') || '尚未查询到结果' }}</a-descriptions-item>
            <a-descriptions-item label="支付宝实名状态">{{ (detail.realNameStates?.ALI || []).map(realNameLabel).join('；') || '尚未查询到结果' }}</a-descriptions-item>
          </a-descriptions>
          <a-alert type="info" show-icon class="mg-b-30" message="办理状态与收款状态分别管理">
            <template #description><div v-for="reason in detail.blockingReasons" :key="reason">{{ reason }}</div></template>
          </a-alert>
          <div class="mg-b-30">
          <a-space wrap>
            <a-button v-if="can('EDIT') && ['DRAFT','REJECTED','APPROVED'].includes(detail.basicState) && !['QUEUED','REVIEWING','UNKNOWN','OPENED'].includes(detail.busiState)" @click="edit">编辑资料</a-button>
            <a-popconfirm v-if="can('SUBMIT') && ['DRAFT','REJECTED'].includes(detail.basicState)" title="确认资料真实且准确，提交后将冻结本次资料？" @confirm="action('submit')"><a-button type="primary">提交开户</a-button></a-popconfirm>
            <a-popconfirm v-if="manager && can('OPEN') && detail.basicState === 'APPROVED' && ['NOT_STARTED','REJECTED'].includes(detail.busiState)" title="请确认支付产品、渠道费用及协议配置后提交业务开通。" @confirm="action('open')"><a-button type="primary">提交业务开通</a-button></a-popconfirm>
            <a-button v-if="can('QUERY')" @click="action('query')">查询渠道结果</a-button>
            <a-button @click="show(detail.id)">刷新本地状态</a-button>
            <a-button v-if="can('SYNC') && detail.busiState === 'OPENED' && detail.signState === 'SIGNED'" @click="previewSync">同步支付参数</a-button>
            <a-button v-if="manager && can('RECOVER') && detail.basicState === 'UNKNOWN'" @click="recoverVisible = true">核验超时申请</a-button>
            <a-popconfirm v-if="can('CLOSE') && detail.basicState === 'DRAFT'" title="关闭本地草稿？" @confirm="action('close')"><a-button danger>关闭草稿</a-button></a-popconfirm>
          </a-space>
          </div>
          <a-typography-paragraph v-if="!manager && detail.basicState === 'APPROVED'" type="secondary">支付业务开通及渠道费用配置请联系运营人员确认；签约链接以查询结果为准。</a-typography-paragraph>
          <div v-if="detail.signLinks?.length" class="mg-b-30"><a-space direction="vertical"><a v-for="link in detail.signLinks || []" :key="link" :href="link" target="_blank" rel="noopener noreferrer">前往渠道签署协议</a></a-space></div>
          <div v-if="detail.confirmLinks?.length" class="mg-b-30"><a-space direction="vertical"><a v-for="link in detail.confirmLinks || []" :key="link" :href="link" target="_blank" rel="noopener noreferrer">前往渠道完成实名确认 / 授权</a></a-space></div>
          <RealNamePanel v-if="detail.busiState === 'OPENED' && can('QUERY')" :application-id="detail.id" :api="api" :can-edit="can('EDIT')" :can-query="can('QUERY')" @updated="updateRealNameStates" />
          <a-collapse>
            <a-collapse-panel key="materials" header="进件材料">
              <a-list :data-source="detail.materials || []" size="small"><template #renderItem="{ item }"><a-list-item>{{ item.fileType }} · {{ label(item.state) }}<a-button v-if="can('MATERIAL')" type="link" @click="viewMaterial(item.id)">受控预览</a-button></a-list-item></template></a-list>
            </a-collapse-panel>
            <a-collapse-panel key="tasks" header="办理任务与失败信息">
              <a-button v-if="can('EDIT')" type="link" @click="loadMessages">查看渠道处理说明</a-button>
              <a-alert v-for="(item, index) in channelMessages" :key="index" type="info" :message="item.code" :description="item.description" class="mg-b-30" />
              <a-list :data-source="detail.tasks || []" size="small"><template #renderItem="{ item }"><a-list-item><div>{{ taskLabel(item.taskType) }} · {{ label(item.state) }} · 尝试 {{ item.attempts }} 次 {{ item.lastErrorCode || '' }}<div><a-typography-text type="secondary">创建时间：{{ formatTime(item.createdAt) }}</a-typography-text></div></div></a-list-item></template></a-list>
            </a-collapse-panel>
          </a-collapse>
          <a-divider orientation="left">办理记录</a-divider>
          <a-timeline><a-timeline-item v-for="(entry, index) in detail.logs || []" :key="index">{{ entry.summary }}<div><a-typography-text type="secondary">{{ formatTime(entry.createdAt) }}</a-typography-text></div></a-timeline-item></a-timeline>
        </template>

        <a-form v-else ref="infoForm" layout="vertical" :model="form" @finish="save">
          <a-alert type="info" show-icon message="选择商户应用后即可上传图片，首次上传会自动保存草稿。上传完成后请保存资料，开户提交前会校验完整资料。" class="mg-b-30" />
          <a-form-item label="Jeepay 商户应用" name="appId" :rules="[{ required: true, message: '请选择商户应用' }]">
            <a-select v-model:value="form.appId" :disabled="Boolean(detail.id)" show-search :filter-option="false" :options="apps.map(app => ({ value: app.appId, label: `${app.appName} · ${app.appId} · ${app.mchNo}` }))" placeholder="输入应用 ID、应用名称或商户号搜索" @search="findApps" />
          </a-form-item>
          <a-form-item label="主体类型" name="merchantType" required>
            <a-radio-group v-model:value="form.merchantType" :disabled="Boolean(detail.id)"><a-radio value="ENT">企业 / 个体工商户</a-radio><a-radio value="INDV">无营业执照个人商户</a-radio></a-radio-group>
          </a-form-item>
          <a-collapse v-model:active-key="sections">
            <a-collapse-panel key="basic" header="开户基本资料">
              <ApplymentFields :individual="form.merchantType === 'INDV'" :fields="requiredFields" required-only v-model="form.basic" :application-id="detail.id" :upload-material="api.upload" :ensure-application="ensureApplication" :load-material="can('MATERIAL') ? api.material : undefined" @error="setError" @uploaded="dirty = true" />

            </a-collapse-panel>
            <a-collapse-panel v-if="manager" key="business" header="支付业务及协议配置（运营确认）">
              <a-alert type="info" show-icon message="这里是申请上游业务的配置，不会替代 Jeepay 的商户费率。请按汇付为本服务商开通的产品和模板填写。" class="mg-b-30" />
              <ApplymentFields section="business" :fields="schema.BUSINESS || []" v-model="form.business" :application-id="detail.id" :upload-material="api.upload" :ensure-application="ensureApplication" :load-material="can('MATERIAL') ? api.material : undefined" @error="setError" />
            </a-collapse-panel>
          </a-collapse>
          <a-typography-paragraph type="secondary">地区、MCC、银行及材料编码请使用汇付字典。<a href="https://paas.huifu.com/docs/api/#/api_jksm" target="_blank" rel="noopener noreferrer">查看渠道文档</a></a-typography-paragraph>
        </a-form>
      </a-spin>
      <div class="drawer-btn-center">
        <a-button style="margin-right: 8px" @click="close">{{ editing ? '取消' : '关闭' }}</a-button>
        <a-button v-if="editing" type="primary" :loading="busy" @click="submitDraft">保存草稿</a-button>
      </div>
    </a-drawer>

    <a-modal :open="Boolean(syncPreview)" title="确认支付参数同步" :confirm-loading="busy" @cancel="syncPreview = null" @ok="sync">
      <p>只同步可信汇付商户号，保留应用 AppID、终端资料、商户费率及启用状态。</p>
      <p>现有：{{ syncPreview?.before || '未配置' }} → 渠道确认：{{ syncPreview?.after }}</p>
      <a-alert v-if="syncPreview?.conflict" type="warning" show-icon message="商户号发生变化，请运营核验账户归属后确认；商户端不能覆盖。" />
    </a-modal>
    <a-modal v-model:open="recoverVisible" title="核验原开户申请" :confirm-loading="busy" @ok="recover">
      <p>从汇付后台查找原申请，不重新开户。系统将查询并核对原外部商户号。</p>
      <a-form layout="vertical"><a-form-item label="原申请的汇付商户号"><a-input v-model:value="recovery.huifuId" /></a-form-item><a-form-item label="原申请单号"><a-input v-model:value="recovery.applyNo" /></a-form-item></a-form>
    </a-modal>
    <a-modal :open="Boolean(materialUrl)" title="私有材料预览" :footer="null" @cancel="clearMaterial"><img :src="materialUrl" alt="申请材料" style="width: 100%" /></a-modal>
  </page-header-wrapper>
</template>

<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { requiredApplymentFields } from '../../utils/huifupayRequiredFields'
import ApplymentFields from './ApplymentFields.vue'
import RealNamePanel from './RealNamePanel.vue'
import { realNameStateLabel } from '../../utils/huifupayRealName'
import JeepayTable from '../JeepayTable/JeepayTable.vue'
import JeepayTableColumns from '../JeepayTable/JeepayTableColumns.vue'
const props = defineProps<{ api: any; canAccess: Function; manager?: boolean; initialAppId?: string }>()
const channelMessages = ref<any[]>([])
const apps = ref<any[]>([]), schema = ref<any>({}), detail = ref<any>({})
const infoTable = ref<any>(), infoForm = ref<any>()
const searchData = reactive({ appId: props.initialAppId || '', mchNo: '' })
const loading = ref(false), busy = ref(false), visible = ref(false), editing = ref(false), dirty = ref(false), error = ref('')
const sections = ref(['basic']), syncPreview = ref<any>(null), materialUrl = ref(''), recoverVisible = ref(false)
let draftCreation: Promise<number> | undefined
const recovery = reactive({ huifuId: '', applyNo: '' })
const form = reactive<any>({ appId: props.initialAppId || '', merchantType: 'ENT', basic: {}, business: {} })
const can = (op: string) => props.canAccess(`ENT_MCH_APPLYMENT_${op}`)
const labels: Record<string, string> = { DRAFT: '草稿', QUEUED: '等待处理', SUBMITTING: '提交中', REVIEWING: '审核/办理中', UNKNOWN: '结果待核验', REJECTED: '被拒绝', APPROVED: '开户通过', CLOSED: '已关闭', NOT_STARTED: '尚未申请', OPENED: '已开通', PROCESSING: '处理中', SIGNED: '已签署', SUCCESS: '已完成', FAILED: '失败', CONFLICT: '需处理差异', NOT_READY: '尚未就绪', RUNNING: '处理中', NOT_CONFIRMED: '尚未确认' }
const label = (value: string) => labels[value] || value || '尚未确认'
const realNameLabels: Record<string, string> = { AUDITING: '实名审核中', CONTACT_CONFIRM: '待联系人确认', LEGAL_CONFIRM: '待法人确认', AUDIT_PASS: '实名审核通过', AUDIT_REJECT: '实名审核拒绝', AUDIT_FREEZE: '已冻结', CANCELED: '已撤销', NOT_APPLY: '尚未申请', APPLYMENT_STATE_EDITTING: '资料编辑中', APPLYMENT_STATE_WAITTING_FOR_AUDIT: '实名审核中', APPLYMENT_STATE_WAITTING_FOR_CONFIRM_CONTACT: '待确认联系信息', APPLYMENT_STATE_WAITTING_FOR_CONFIRM_LEGALPERSON: '待账户验证', APPLYMENT_STATE_PASSED: '实名审核通过，需核验授权', APPLYMENT_STATE_REJECTED: '实名审核驳回', APPLYMENT_STATE_FREEZED: '已冻结', APPLYMENT_STATE_CANCELED: '已作废', APPLYMENT_STATE_NOAPPLY: '尚未申请' }
const realNameLabel = (value: string) => realNameLabels[value] || realNameStateLabel(value)
function updateRealNameStates(records: any[]) {
  const states: any = { WX: [], ALI: [] }
  for (const record of records) if (states[record.channel] && !states[record.channel].includes(record.state)) states[record.channel].push(record.state)
  detail.value.realNameStates = states
}
const taskLabel = (type: string) => ({ SUBMIT: '开户提交', OPEN: '业务开通', QUERY: '渠道查询', RECOVER: '超时核验', MATERIAL: '材料上传', REALNAME_APPLY: '实名申请', REALNAME_QUERY: '实名查询' }[type] || type)
function formatTime(value: string | number | null | undefined) {
  if (value === null || value === undefined || value === '') return '—'
  const date = new Date(typeof value === 'string' && /^\d+$/.test(value) ? Number(value) : value)
  if (Number.isNaN(date.getTime())) return '—'
  return new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23',
  }).format(date)
}
const badgeStatus = (value: string) => ['APPROVED', 'OPENED', 'SUCCESS', 'SIGNED'].includes(value) ? 'success' : ['REJECTED', 'FAILED', 'CONFLICT'].includes(value) ? 'error' : ['QUEUED', 'SUBMITTING', 'REVIEWING', 'PROCESSING', 'RUNNING'].includes(value) ? 'processing' : value === 'UNKNOWN' ? 'warning' : 'default'
const columns = reactive([ { title: '进件单号', dataIndex: 'applymentNo', width: 250 }, { title: '应用 ID', dataIndex: 'appId', width: 220 }, { title: '商户号', dataIndex: 'mchNo', width: 180 }, { title: '开户', dataIndex: 'basicState', key: 'basicState', width: 130 }, { title: '业务', dataIndex: 'busiState', key: 'busiState', width: 130 }, { title: '参数同步', dataIndex: 'configState', key: 'configState', width: 130 }, { title: '操作', key: 'operation', width: 110, fixed: 'right', align: 'center' } ])
const requiredFields = computed(() => requiredApplymentFields(schema.value[form.merchantType] || [], form.basic, form.merchantType === 'INDV'))
function setError(value: string) { error.value = value }
async function run(action: Function) {
  if (busy.value) return
  busy.value = true; error.value = ''
  try { await action() } catch (e: any) { error.value = e.msg || e.message || '操作失败，请刷新状态后重试' } finally { busy.value = false }
}
async function reqTableDataFunc(params: any) {
  try { const result = await props.api.list(params); error.value = ''; return result }
  catch (e: any) { error.value = e.msg || '无法加载进件列表'; throw e }
}
async function load(next = 0) {
  loading.value = true
  try { await infoTable.value?.refTable(next === 1) } finally { loading.value = false }
}
function resetSearch() { searchData.appId = ''; searchData.mchNo = ''; return load(1) }
async function submitDraft() { try { await infoForm.value?.validate(); await save() } catch { /* 表单原位显示校验结果 */ } }
async function findApps(search = '') { apps.value = await props.api.apps(search) }
async function create() {
  detail.value = {}; Object.assign(form, { appId: props.initialAppId || '', merchantType: 'ENT', basic: {}, business: {} })
  error.value = ''; editing.value = true; visible.value = true; dirty.value = false
  await run(() => findApps(props.initialAppId || ''))
}
async function show(id: number) { await run(async () => { detail.value = await props.api.detail(id); channelMessages.value = []; editing.value = false; visible.value = true; dirty.value = false }) }
async function edit() {
  await run(async () => { const data = await props.api.form(detail.value.id); Object.assign(form, { ...data, business: data.business || {} }); await findApps(detail.value.appId); editing.value = true; dirty.value = false })
}
async function ensureApplication(): Promise<number> {
  if (detail.value.id) return detail.value.id
  if (draftCreation) return draftCreation
  if (!form.appId) throw new Error('请先选择 Jeepay 商户应用，再上传图片')
  if (busy.value) throw new Error('正在处理，请稍后上传图片')
  busy.value = true; error.value = ''
  const request = JSON.parse(JSON.stringify({ ...form, schemaVersion: schema.value.version }))
  draftCreation = (async () => {
    const result = await props.api.create(request)
    if (!result?.id) throw new Error('草稿保存失败，请重试上传')
    detail.value = result
    return result.id
  })()
  try { return await draftCreation }
  finally { draftCreation = undefined; busy.value = false }
}
async function save() {
  await run(async () => { const request = { ...form, schemaVersion: schema.value.version, version: detail.value.version }; detail.value = detail.value.id ? await props.api.update(detail.value.id, request) : await props.api.create(request); dirty.value = false; await load(); })
}
async function action(name: string) { await run(async () => { detail.value = await props.api.action(detail.value.id, name, { version: detail.value.version }); await load() }) }
async function loadMessages() { await run(async () => { channelMessages.value = await props.api.messages(detail.value.id) }) }
async function previewSync() { await run(async () => { syncPreview.value = await props.api.preview(detail.value.id) }) }
async function sync() { await run(async () => { detail.value = await props.api.action(detail.value.id, 'syncConfig', { expectedDigest: syncPreview.value.expectedDigest }); syncPreview.value = null; await load() }) }
async function recover() { await run(async () => { detail.value = await props.api.action(detail.value.id, 'recover', { ...recovery, version: detail.value.version }); recoverVisible.value = false }) }
async function viewMaterial(id: number) { await run(async () => { clearMaterial(); materialUrl.value = URL.createObjectURL(await props.api.material(detail.value.id, id)) }) }
function clearMaterial() { if (materialUrl.value) URL.revokeObjectURL(materialUrl.value); materialUrl.value = '' }
function confirmLeave() { return !visible.value || !editing.value || !dirty.value || window.confirm('有尚未保存的资料，确认离开？') }
function close() { if (busy.value) return; if (!confirmLeave()) return; visible.value = false; clearMaterial() }
defineExpose({ confirmLeave })
watch(form, () => { if (editing.value) dirty.value = true }, { deep: true })
function leave(event: BeforeUnloadEvent) { if (visible.value && editing.value && dirty.value) { event.preventDefault(); event.returnValue = '' } }
onMounted(async () => { window.addEventListener('beforeunload', leave); await run(async () => { schema.value = await props.api.schema() }) })
onBeforeUnmount(() => { window.removeEventListener('beforeunload', leave); clearMaterial() })
</script>

