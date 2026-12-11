<template>
  <page-header-wrapper>
    <a-card>
      <div class="table-page-search-wrapper">
        <a-form layout="inline" class="table-head-ground" :model="searchData">
          <div class="table-layer">
            <jeepay-text-up v-model:value="searchData.applymentNo" placeholder="进件单号" @press-enter="load(1)" />
            <jeepay-text-up v-if="manager" v-model:value="searchData.mchName" placeholder="商户名称" @press-enter="load(1)" />
            <jeepay-text-up v-if="manager" v-model:value="searchData.isvNo" placeholder="服务商号" @press-enter="load(1)" />
            <IdentitySelect kind="application" v-model:value="searchData.appId" :mch-no="manager ? searchData.mchNo : undefined" class="table-head-layout" placeholder="应用AppId" />
            <IdentitySelect kind="merchant" v-model:value="searchData.mchNo" class="table-head-layout" placeholder="商户号" />
            <a-select v-model:value="searchData.ifCode" placeholder="支付渠道" allow-clear :options="definitions.map(item => ({ value: item.ifCode, label: item.ifName }))" class="table-head-layout" />
            <a-select v-model:value="searchData.reviewState" placeholder="平台审核状态" allow-clear :options="reviewOptions" class="table-head-layout" />
            <a-select v-model:value="searchData.basicState" placeholder="开户状态" allow-clear :options="stateOptions(['DRAFT','QUEUED','REVIEWING','UNKNOWN','REJECTED','APPROVED','CLOSED'])" class="table-head-layout" />
            <a-select v-model:value="searchData.busiState" placeholder="业务开通状态" allow-clear :options="stateOptions(['NOT_STARTED','QUEUED','REVIEWING','UNKNOWN','REJECTED','OPENED'])" class="table-head-layout" />
            <a-select v-model:value="searchData.configState" placeholder="配置状态" allow-clear :options="stateOptions(['NOT_READY','SUCCESS','FAILED','CONFLICT'])" class="table-head-layout" />
            <a-range-picker v-model:value="searchDates" value-format="YYYY-MM-DD" :placeholder="['申请开始日期','申请结束日期']" class="table-head-layout" @change="datesChanged" />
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
          <a-button v-if="can('ADD')" type="primary" :disabled="busy" @click="create">发起进件</a-button>
        </template>
        <template #data-view>
          <a-alert v-if="error" class="mg-b-30" type="error" :message="error" show-icon closable @close="error = ''" />
        </template>
        <template #bodyCell="{ column, record }">
          <div v-if="column.key === 'merchant'"><div>{{ record.mchName || record.mchNo }}</div><a-typography-text type="secondary">{{ record.mchNo }} · {{ record.isvNo }}</a-typography-text></div>
          <div v-else-if="column.key === 'application'"><div>{{ record.appName || record.appId }}</div><a-typography-text type="secondary">{{ record.appId }}</a-typography-text></div>
          <div v-else-if="column.key === 'number'"><a @click="show(record.id)">{{ record.applymentNo }}</a><a-tag v-if="record.sourceApplymentId" color="blue">账户复用</a-tag><div><a-typography-text type="secondary">{{ formatTime(record.createdAt) }}</a-typography-text></div></div>
          <a-badge v-else-if="['reviewState', 'basicState', 'busiState', 'configState'].includes(column.key)" :status="badgeStatus(record[column.key])" :text="column.key === 'reviewState' ? (record.sourceApplymentId ? '账户复用，无需送审' : reviewLabel(record[column.key])) : label(record[column.key])" />
          <JeepayTableColumns v-else-if="column.key === 'operation'">
            <a-button v-if="can('VIEW')" type="link" @click="show(record.id)">详情</a-button>
            <a-button v-if="manager && can('REVIEW') && record.reviewState === 'PENDING'" type="link" @click="openReview(record.id)">审核</a-button>
            <a-button v-if="!detail.sourceApplymentId && !record.sourceApplymentId && can('EDIT') && record.reviewState !== 'PENDING' && ['DRAFT','REJECTED'].includes(record.basicState)" type="link" @click="editRecord(record.id)">编辑</a-button>
            <a-button v-else-if="can('QUERY') && ['QUEUED','REVIEWING','UNKNOWN'].includes(record.basicState)" type="link" @click="queryRecord(record.id)">查询</a-button>
          </JeepayTableColumns>
        </template>
      </JeepayTable>
    </a-card>

    <a-drawer
      :open="visible"
      :title="editing ? (detail.id ? '修改进件' : '新增进件') : '进件详情'"
      width="min(100vw, max(80vw, 960px))"
      :body-style="{ paddingBottom: '80px' }"
      :mask-closable="false"
      :destroy-on-close="true"
      @close="close"
    >
      <a-spin :spinning="busy">
        <a-alert v-if="error" type="error" :message="error" show-icon class="mg-b-30" />
        <template v-if="detail.id && !editing">
          <a-descriptions :column="{ xs: 1, sm: 2 }"><a-descriptions-item label="商户">{{ detail.mchName }} · {{ detail.mchNo }}</a-descriptions-item><a-descriptions-item label="所属服务商">{{ detail.isvNo }}</a-descriptions-item><a-descriptions-item label="目标应用">{{ detail.appName }} · {{ detail.appId }}</a-descriptions-item><a-descriptions-item label="支付接口">{{ detail.ifName || detail.ifCode }}</a-descriptions-item></a-descriptions>
          <a-alert v-if="detail.sourceApplymentId" type="info" show-icon class="mg-b-30" message="当前记录为应用账户复用，开户、业务、协议和实名由来源进件管理">
            <template #description>来源应用：{{ detail.sourceAppId }} · 来源进件：{{ detail.sourceApplymentNo }}。本记录的参数同步和缓存通知只作用于当前目标应用。<a-button v-if="can('VIEW')" type="link" @click="show(detail.sourceApplymentId)">查看来源进件</a-button></template>
          </a-alert>
          <a-alert v-if="detail.sourceChanged" type="warning" show-icon class="mg-b-30" message="来源账户或环境已变化，当前应用的原配置已保留，请由运营重新核验。" />
          <a-tabs v-model:active-key="detailTab">
          <a-tab-pane key="basic" tab="基本信息">
          <a-descriptions :column="2">
            <a-descriptions-item label="进件单号">{{ detail.applymentNo }}</a-descriptions-item>
            <a-descriptions-item label="Jeepay 应用 ID">{{ detail.appId }}</a-descriptions-item>
            <a-descriptions-item label="商户号">{{ detail.mchNo }}</a-descriptions-item>
            <a-descriptions-item label="汇付商户号">{{ detail.channelMchNo || '尚未获取' }}</a-descriptions-item>
            <a-descriptions-item v-if="!detail.sourceApplymentId" label="平台审核">{{ reviewLabel(detail.reviewState) }}</a-descriptions-item>
            <a-descriptions-item v-if="detail.reviewAction" label="送审事项">{{ detail.reviewAction === 'OPEN' ? '业务开通' : '开户及支付业务' }}</a-descriptions-item>
            <a-descriptions-item v-if="detail.reviewedAt" label="审核时间">{{ formatTime(detail.reviewedAt) }}</a-descriptions-item>
            <a-descriptions-item v-if="detail.reviewReason" label="审核说明">{{ detail.reviewReason }}</a-descriptions-item>
            <a-descriptions-item label="汇付开户审核">{{ label(detail.basicState) }}</a-descriptions-item>
            <a-descriptions-item label="业务开通申请">{{ label(detail.busiState) }}</a-descriptions-item><a-descriptions-item v-if="detail.wxConfigState && detail.wxConfigState !== 'NOT_REQUIRED'" label="微信商户配置">{{ label(detail.wxConfigState) }}</a-descriptions-item>
            <a-descriptions-item label="协议签署">{{ label(detail.signState) }}</a-descriptions-item>
            <a-descriptions-item label="参数同步">{{ label(detail.configState) }}</a-descriptions-item>
            <a-descriptions-item label="缓存通知">{{ detail.cacheState === 'SENT' ? '已广播，未代表全部实例确认' : '待广播' }}</a-descriptions-item>
            <a-descriptions-item label="最近错误">{{ detail.lastErrorCode || '无' }}</a-descriptions-item>
            <a-descriptions-item label="微信实名状态">{{ (detail.realNameStates?.WX || []).map(realNameLabel).join('；') || '尚未查询到结果' }}</a-descriptions-item>
            <a-descriptions-item label="支付宝实名状态">{{ (detail.realNameStates?.ALI || []).map(realNameLabel).join('；') || '尚未查询到结果' }}</a-descriptions-item>
          </a-descriptions>
          <ApplymentChannelStatus :detail="detail" />
          <a-alert type="info" show-icon class="mg-b-30" message="办理状态与收款状态分别管理">
            <template #description><div v-for="reason in detail.blockingReasons" :key="reason">{{ reason }}</div></template>
          </a-alert>
          <div class="mg-b-30">
          <a-space wrap>
            <a-button v-if="manager && can('REVIEW') && detail.reviewState === 'PENDING'" type="primary" @click="openReview(detail.id)">审核进件</a-button>
            <a-button v-if="can('EDIT') && detail.reviewState !== 'PENDING' && ['DRAFT','REJECTED','APPROVED'].includes(detail.basicState) && !['QUEUED','REVIEWING','UNKNOWN','OPENED'].includes(detail.busiState)" @click="edit">编辑资料</a-button>
            <a-popconfirm v-if="!detail.sourceApplymentId && detail.reviewState !== 'PENDING' && can('SUBMIT') && (!detail.autoOpenBusiness || canOpenBusiness) && ['DRAFT','REJECTED'].includes(detail.basicState)" :title="!manager ? '确认提交平台审核？审核通过后才向汇付办理，审核期间资料将锁定。' : detail.autoOpenBusiness ? '确认开户及支付业务配置，开户明确通过后自动提交业务开通？' : '确认资料真实且准确，提交后将冻结本次资料？'" @confirm="action('submit')"><a-button type="primary">{{ !manager ? '提交平台审核' : detail.autoOpenBusiness ? '提交进件并自动开通业务' : '提交开户' }}</a-button></a-popconfirm>
            <a-popconfirm v-if="!detail.sourceApplymentId && detail.reviewState !== 'PENDING' && canOpenBusiness && detail.basicState === 'APPROVED' && ['NOT_STARTED','REJECTED'].includes(detail.busiState)" :title="manager ? '确认按已保存的支付场景、运营费率及协议配置申请业务开通？' : '确认将业务开通资料提交平台审核？审核通过后再提交渠道。'" @confirm="action('open')"><a-button type="primary">{{ manager ? '提交业务开通' : '提交业务开通审核' }}</a-button></a-popconfirm>
            <a-button v-if="can('QUERY')" @click="action('query')">查询渠道结果</a-button>
            <a-button @click="show(detail.id)">刷新本地状态</a-button>
            <a-button v-if="can('SYNC') && !detail.sourceChanged && detail.busiState === 'OPENED' && detail.signState === 'SIGNED'" @click="previewSync">同步支付参数</a-button>
            <a-button v-if="!detail.sourceApplymentId && manager && can('RECOVER') && detail.basicState === 'UNKNOWN'" @click="recoverVisible = true">核验超时申请</a-button>
            <a-popconfirm v-if="!detail.sourceApplymentId && detail.reviewState !== 'PENDING' && can('CLOSE') && detail.basicState === 'DRAFT'" title="关闭本地草稿？" @confirm="action('close')"><a-button danger>关闭草稿</a-button></a-popconfirm>
          </a-space>
          </div>
          </a-tab-pane>
          <a-tab-pane key="materials" tab="进件资料">
            <a-alert v-if="detail.sourceApplymentId" type="info" show-icon message="复用记录不复制证件、材料或开户流水，请通过上方入口查看来源进件。" class="mg-b-30" />
            <a-button v-if="canViewForm && !detail.sourceApplymentId && !readonlyForm" class="mg-b-30" @click="loadReadonlyForm">查看受控进件资料</a-button>
            <a-alert v-if="!canViewForm" type="info" message="当前账号仅可查看材料状态，查看申请资料需编辑或平台审核权限。" class="mg-b-30" />
            <a-collapse v-if="readonlyForm" :active-key="['basic']" class="mg-b-30">
              <a-collapse-panel key="basic" header="开户及支付业务资料">
                <ApplymentReadOnlyForm :schema="readonlySchema" :data="readonlyForm" :individual="detail.merchantType === 'INDV'" :merchant="!manager" :application-id="detail.id" :upload-material="api.upload" :load-material="canViewMaterial ? api.material : undefined" />
              </a-collapse-panel>
            </a-collapse>
          <a-collapse>
            <a-collapse-panel key="materials" header="进件材料">
              <a-list :data-source="detail.materials || []" size="small"><template #renderItem="{ item }"><a-list-item>{{ item.fileType }} · {{ label(item.state) }}<a-button v-if="canViewMaterial" type="link" @click="viewMaterial(item.id)">受控预览</a-button></a-list-item></template></a-list>
            </a-collapse-panel>
          </a-collapse>
          </a-tab-pane>
          <a-tab-pane key="records" tab="办理记录">
          <a-collapse>
            <a-collapse-panel key="tasks" header="办理任务与失败信息">
              <a-button v-if="can('EDIT')" type="link" @click="loadMessages">查看渠道处理说明</a-button>
              <a-alert v-for="(item, index) in channelMessages" :key="index" type="info" :message="item.code" :description="item.description" class="mg-b-30" />
              <a-list :data-source="detail.tasks || []" size="small"><template #renderItem="{ item }"><a-list-item><div>{{ taskLabel(item.taskType) }} · {{ label(item.state) }} · 尝试 {{ item.attempts }} 次 {{ item.lastErrorCode || '' }}<div><a-typography-text type="secondary">创建时间：{{ formatTime(item.createdAt) }}</a-typography-text></div></div></a-list-item></template></a-list>
            </a-collapse-panel>
          </a-collapse>
          <a-divider orientation="left">办理记录</a-divider>
          <a-timeline><a-timeline-item v-for="(entry, index) in detail.logs || []" :key="index">{{ entry.summary }}<a-typography-paragraph v-if="entry.review?.reason">{{ entry.review.reason }}</a-typography-paragraph><div v-if="entry.review"><a-typography-text type="secondary">送审版本 {{ entry.review.submittedRevision }}<template v-if="entry.review.confirmedRevision"> · 渠道提交版本 {{ entry.review.confirmedRevision }}</template></a-typography-text></div><div><a-typography-text type="secondary">{{ formatTime(entry.createdAt) }}</a-typography-text></div></a-timeline-item></a-timeline>
          </a-tab-pane>
          <a-tab-pane key="config" tab="签约与配置">
            <a-descriptions :column="{ xs: 1, sm: 2 }"><a-descriptions-item label="目标 AppID">{{ detail.appId }}</a-descriptions-item><a-descriptions-item label="配置接口">{{ detail.ifName || detail.ifCode }}</a-descriptions-item><a-descriptions-item label="业务开通申请">{{ label(detail.busiState) }}</a-descriptions-item><a-descriptions-item v-if="detail.wxConfigState && detail.wxConfigState !== 'NOT_REQUIRED'" label="微信商户配置">{{ label(detail.wxConfigState) }}</a-descriptions-item><a-descriptions-item label="协议状态">{{ label(detail.signState) }}</a-descriptions-item><a-descriptions-item label="支付参数">{{ label(detail.configState) }}</a-descriptions-item></a-descriptions>
            <ApplymentChannelStatus :detail="detail" show-agreements />
            <a-alert type="info" show-icon message="同步参数不代表已启用收款；费率、终端和支付方式授权需在应用支付配置中核验。" class="mg-b-30" />
            <a-space wrap class="mg-b-30"><a-button v-if="canAccess('ENT_MCH_PAY_CONFIG_LIST')" @click="openAppConfig">查看应用支付配置</a-button><a-button v-if="can('QUERY')" @click="action('query')">查询渠道结果</a-button><a-button v-if="can('SYNC') && !detail.sourceChanged && detail.busiState === 'OPENED' && detail.signState === 'SIGNED'" @click="previewSync">{{ detail.configState === 'SUCCESS' ? '重新同步参数' : '处理参数同步' }}</a-button></a-space>
          <a-typography-paragraph v-if="!manager && detail.basicState === 'APPROVED'" type="secondary">平台审核通过后再办理渠道业务；明确失败时需重新送审，签约链接以查询结果为准。</a-typography-paragraph>
          <div v-if="!detail.agreements?.length && detail.signLinks?.length" class="mg-b-30"><a-space direction="vertical"><a v-for="link in detail.signLinks || []" :key="link" :href="link" target="_blank" rel="noopener noreferrer">前往渠道签署协议</a></a-space></div>
          <div v-if="detail.confirmLinks?.length" class="mg-b-30"><a-space direction="vertical"><a v-for="link in detail.confirmLinks || []" :key="link" :href="link" target="_blank" rel="noopener noreferrer">前往渠道完成实名确认 / 授权</a></a-space></div>
          <RealNamePanel v-if="detail.busiState === 'OPENED' && can('QUERY')" :application-id="detail.sourceApplymentId || detail.id" :api="api" :can-edit="can('EDIT') && !detail.sourceApplymentId" :can-query="can('QUERY')" @updated="updateRealNameStates" />
          </a-tab-pane>
          </a-tabs>
        </template>

        <a-form v-else ref="infoForm" layout="vertical" :model="form" @finish="save">
          <a-steps :current="wizardStep" :items="wizardItems" class="mg-b-30" size="small" />
          <a-descriptions v-if="selectedApp" :column="{ xs: 1, sm: 2 }" bordered size="small" class="mg-b-30"><a-descriptions-item label="商户">{{ selectedApp.mchName }} · {{ selectedApp.mchNo }}</a-descriptions-item><a-descriptions-item label="服务商">{{ selectedApp.isvNo }}</a-descriptions-item><a-descriptions-item label="目标应用">{{ selectedApp.appName }} · {{ selectedApp.appId }}</a-descriptions-item><a-descriptions-item label="支付渠道">{{ selectedChannel?.ifName || form.ifCode || '待选择' }}</a-descriptions-item></a-descriptions>
          <template v-if="wizardStep === appStep">
            <a-row :gutter="24">
              <a-col v-if="manager" :xs="24" :md="12">
                <a-form-item label="选择商户" required><a-select v-model:value="selectedMerchant" show-search :filter-option="false" :options="merchantOptions" placeholder="搜索商户名称、商户号或应用" @search="findApps" @change="merchantChanged" /></a-form-item>
              </a-col>
              <a-col :xs="24" :md="12">
                <a-form-item label="Jeepay 商户应用" name="appId" :rules="[{ required: true, message: '请选择商户应用' }]">
                  <a-select v-model:value="form.appId" :disabled="Boolean(detail.id) || (manager && !selectedMerchant)" show-search :filter-option="false" :options="apps.filter(app => !manager || app.mchNo === selectedMerchant).map(app => ({ value: app.appId, label: `${app.appName} · ${app.appId} · ${app.mchNo}` }))" placeholder="输入应用 ID、应用名称或商户号搜索" @search="findApps" @change="appChanged" />
                </a-form-item>
              </a-col>
            </a-row>
            <a-alert v-if="manager" type="info" message="只展示正常服务商下、拥有正常应用的特约商户。选择商户后再确定本次进件的目标应用。" show-icon class="mg-b-30" />
          </template>
          <template v-if="wizardStep === channelStep && form.appId">
            <a-form-item label="选择渠道" required>
            <a-spin :spinning="channelsLoading">
            <a-alert v-if="!channelsLoading && channelsError" type="error" show-icon :message="channelsError"><template #action><a-button size="small" @click="appChanged">重试</a-button></template></a-alert>
            <a-alert v-else-if="!channelsLoading && !channels.length" type="info" show-icon message="暂无开放进件的支付接口，请联系运营配置。" />
            <a-row :gutter="[24,24]" style="width: 100%">
              <a-col v-for="channel in channels" :key="channel.ifCode" :xxl="4" :xl="6" :lg="6" :md="8" :sm="12" :xs="24">
                <ApplymentChannelCard :channel="channel" :selected="form.ifCode === channel.ifCode" :can-view="can('VIEW')" :can-reuse="can('ADD') && can('SYNC')" @select="chooseChannel" @resume="show" @reuse="previewReuse" />
              </a-col>
            </a-row>
            </a-spin>
            </a-form-item>
          </template>
          <template v-if="wizardStep === formStep">
          <a-alert type="info" show-icon :message="`表单版本：${schema.version || ''}。图片首次上传时自动保存草稿，目标商户、应用和渠道随之锁定。`" class="mg-b-30" />
          <a-form-item label="主体类型" name="merchantType" required>
            <a-radio-group v-model:value="form.merchantType" :disabled="Boolean(detail.id)"><a-radio value="ENT">企业 / 个体工商户</a-radio><a-radio value="INDV">无营业执照个人商户</a-radio></a-radio-group>
          </a-form-item>
          <a-collapse v-model:active-key="sections">
            <a-collapse-panel key="basic" header="开户及支付业务资料">
              <GroupedApplymentForm ref="groupedForm" :individual="form.merchantType === 'INDV'" :fields="requiredFields" :business-fields="schema.BUSINESS || []" required-only v-model="form.basic" :application-id="detail.id" :upload-material="api.upload" :ensure-application="ensureApplication" :load-material="can('MATERIAL') ? api.material : undefined" @error="setError" @uploaded="dirty = true">

              <template #business>
              <a-alert type="info" show-icon :message="form.autoOpenBusiness ? '请填写支付场景、协议及微信配置。商户提交后先由平台审核资料和费率，再向渠道办理开户及业务开通。' : '请填写所需产品、签约与微信配置；渠道开通费率由运营配置，开户确认通过后自动申请业务。'" class="mg-b-30" />
              <BusinessApplymentForm :merchant="!manager" :schema="schema" :basic="form.basic" :individual="form.merchantType === 'INDV'" v-model="form.business" v-model:wx-merchant-config="form.wxMerchantConfig" :application-id="detail.id" :upload-material="api.upload" :ensure-application="ensureApplication" :load-material="can('MATERIAL') ? api.material : undefined" @error="setError" />
              </template>
              </GroupedApplymentForm>
            </a-collapse-panel>
          </a-collapse>
          <a-typography-paragraph type="secondary">地区、MCC、银行及材料编码使用渠道字典。<a href="https://paas.huifu.com/docs/api/#/api_jksm" target="_blank" rel="noopener noreferrer">查看渠道文档</a></a-typography-paragraph>
          </template>
        </a-form>
      </a-spin>
      <div class="drawer-btn-center">
        <a-button style="margin-right: 8px" @click="close">{{ editing ? '取消' : '关闭' }}</a-button>
        <a-space v-if="editing"><a-button v-if="wizardStep > (manager ? 0 : 0) && !detail.id" :disabled="busy" @click="wizardStep--">上一步</a-button><a-button v-if="wizardStep < formStep" type="primary" :disabled="channelsLoading || !form.appId || (manager && !selectedMerchant) || !selectedChannel?.available" :loading="busy" @click="nextStep">下一步</a-button><template v-else><a-button :loading="busy" @click="submitDraft">保存草稿</a-button><a-popconfirm v-if="can('SUBMIT') && (!form.autoOpenBusiness || canOpenBusiness) && (!detail.id || ['DRAFT','REJECTED'].includes(detail.basicState))" :title="!manager ? '确认提交平台审核？审核期间资料锁定，运营确认费率后才开始渠道办理。' : `确认提交至 ${selectedChannel?.ifName || detail.ifName || form.ifCode}？目标应用：${form.appId}。本次资料将冻结。${form.autoOpenBusiness ? '开户确认通过后自动申请业务开通。' : ''}`" @confirm="submitWizard"><a-button type="primary" :loading="busy">{{ !manager ? '提交平台审核' : form.autoOpenBusiness ? '提交进件并自动开通业务' : '提交开户' }}</a-button></a-popconfirm></template></a-space>
      </div>
    </a-drawer>

    <a-modal v-model:open="reviewVisible" title="平台进件审核" width="min(90vw, 1100px)" :mask-closable="false" :confirm-loading="busy" ok-text="确认审核" @ok="submitReview">
      <a-descriptions :column="2" class="mg-b-30"><a-descriptions-item label="进件单号">{{ detail.applymentNo }}</a-descriptions-item><a-descriptions-item label="目标应用">{{ detail.appId }}</a-descriptions-item><a-descriptions-item label="送审版本">{{ detail.reviewRevision }}</a-descriptions-item><a-descriptions-item label="送审事项">{{ detail.reviewAction === 'OPEN' ? '业务开通' : '开户及支付业务' }}</a-descriptions-item></a-descriptions>
      <a-form layout="vertical" :model="reviewForm">
        <a-form-item label="审核决定" required><a-radio-group v-model:value="reviewForm.decision"><a-radio value="APPROVE">通过并提交渠道</a-radio><a-radio value="REJECT">驳回补正</a-radio></a-radio-group></a-form-item>
        <a-form-item :label="reviewForm.decision === 'REJECT' ? '驳回原因' : '审核说明'" :required="reviewForm.decision === 'REJECT'"><a-textarea v-model:value="reviewForm.reason" :maxlength="1000" :rows="3" /></a-form-item>
        <a-tabs v-if="reviewForm.decision === 'APPROVE'" v-model:active-key="reviewTab">
          <a-tab-pane key="basic" tab="核对开户资料"><ApplymentReadOnlyForm :schema="reviewSchema" :data="{ basic: reviewBasic }" :individual="detail.merchantType === 'INDV'" :application-id="detail.id" :include-business="false" :upload-material="api.upload" :load-material="api.material" /></a-tab-pane>
          <a-tab-pane key="business" tab="确认业务与费率"><BusinessApplymentForm :schema="reviewSchema" :basic="reviewBasic" :individual="detail.merchantType === 'INDV'" v-model="reviewForm.business" v-model:wx-merchant-config="reviewForm.wxMerchantConfig" :application-id="detail.id" :upload-material="api.upload" :load-material="api.material" @error="setError" /></a-tab-pane>
        </a-tabs>
      </a-form>
      <a-alert v-if="error" type="error" :message="error" show-icon />
    </a-modal>

    <a-modal :open="Boolean(reusePreview)" title="复用渠道账户至当前应用" :confirm-loading="busy" :mask-closable="false" :ok-button-props="{ disabled: busy || Boolean(reusePreview?.conflict && (!manager || !reuseReplaceConfirmed)) }" ok-text="确认复用并同步" cancel-text="取消" @cancel="cancelReuse" @ok="confirmReuse">
      <a-alert v-if="error" type="error" :message="error" show-icon class="mg-b-30" />
      <a-descriptions :column="1"><a-descriptions-item label="目标 AppID">{{ reusePreview?.targetAppId }}</a-descriptions-item><a-descriptions-item label="来源应用">{{ reusePreview?.sourceAppId }}</a-descriptions-item><a-descriptions-item label="来源进件">{{ reusePreview?.sourceNo }}</a-descriptions-item><a-descriptions-item label="已有渠道商户号">{{ reusePreview?.after }}</a-descriptions-item><a-descriptions-item label="目标应用现有商户号">{{ reusePreview?.before || '尚未配置' }}</a-descriptions-item></a-descriptions>
      <a-alert type="info" show-icon message="只建立当前应用的复用记录并同步可信商户号；不重新开户、开通业务或提交实名，不复制其他应用的 AppID、终端及费率，也不自动启用支付。" class="mg-b-30" />
      <a-alert v-if="reusePreview?.conflict" type="warning" show-icon message="目标应用已有不同的渠道商户号，默认保留原配置。请由运营核验账户归属后处理。" class="mg-b-30" />
      <a-checkbox v-if="manager && reusePreview?.conflict" v-model:checked="reuseReplaceConfirmed">已核验账户归属，确认替换目标应用的渠道商户号并保留其他参数</a-checkbox>
    </a-modal>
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
import IdentitySelect from '../IdentitySelect/IdentitySelect.vue'
import { computed, onMounted, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { requiredApplymentFields, validateBasicApplyment } from '../../utils/huifupayRequiredFields'
import ApplymentFields from './ApplymentFields.vue'
import BusinessApplymentForm from './BusinessApplymentForm.vue'
import ApplymentReadOnlyForm from './ApplymentReadOnlyForm.vue'
import { prepareBusiness, validateBusinessForm, validateWechatMerchantConfig } from '../../utils/huifupayBusiness'
import RealNamePanel from './RealNamePanel.vue'
import ApplymentChannelStatus from './ApplymentChannelStatus.vue'
import ApplymentChannelCard from './ApplymentChannelCard.vue'
import GroupedApplymentForm from './GroupedApplymentForm.vue'
import { realNameStateLabel } from '../../utils/huifupayRealName'
import JeepayTable from '../JeepayTable/JeepayTable.vue'
import JeepayTableColumns from '../JeepayTable/JeepayTableColumns.vue'
const emit = defineEmits(['open-config'])
const props = defineProps<{ api: any; canAccess: Function; manager?: boolean; initialAppId?: string }>()
const channelMessages = ref<any[]>([])
const apps = ref<any[]>([]), schema = ref<any>({}), detail = ref<any>({})
const infoTable = ref<any>(), infoForm = ref<any>()
const searchData = reactive<any>({ appId: props.initialAppId || '', mchNo: '' })
const searchDates = ref<any>()
const loading = ref(false), busy = ref(false), visible = ref(false), editing = ref(false), dirty = ref(false), error = ref('')
const sections = ref(['basic']), syncPreview = ref<any>(null), materialUrl = ref(''), recoverVisible = ref(false)
let draftCreation: Promise<number> | undefined
const reusePreview = ref<any>(null), reuseReplaceConfirmed = ref(false)
const reviewVisible = ref(false), reviewTab = ref('basic'), reviewSchema = ref<any>({}), reviewBasic = ref<any>({})
const reviewForm = reactive<any>({ decision: 'APPROVE', reason: '', business: {}, wxMerchantConfig: {} })
let reviewVersion: number | undefined
const recovery = reactive({ huifuId: '', applyNo: '' })
const form = reactive<any>({ appId: props.initialAppId || '', ifCode: '', merchantType: 'ENT', basic: {}, business: {}, wxMerchantConfig: {} })
const liveReviewAccess = ref<boolean>()
const can = (op: string) => op === 'REVIEW' && props.manager && liveReviewAccess.value !== undefined ? liveReviewAccess.value : props.canAccess(`ENT_MCH_APPLYMENT_${op}`)
const canViewForm = computed(() => can('EDIT') || Boolean(props.manager && can('REVIEW')))
const canViewMaterial = computed(() => can('MATERIAL') || Boolean(props.manager && can('REVIEW')))
const canOpenBusiness = computed(() => props.manager ? can('OPEN') : can('SUBMIT'))
const reviewLabels: Record<string, string> = { DRAFT: '未送审', PENDING: '待运营审核', APPROVED: '平台审核通过', REJECTED: '平台审核驳回' }
const reviewLabel = (state: string) => reviewLabels[state] || '未送审'
const reviewOptions = Object.entries(reviewLabels).map(([value, label]) => ({ value, label }))
const labels: Record<string, string> = { STORED: '已保存在本系统，待审核后上传', WAIT_MATERIAL: '等待材料上传', CANCELED: '已取消', DRAFT: '草稿', QUEUED: '等待处理', SUBMITTING: '提交中', REVIEWING: '审核/办理中', UNKNOWN: '结果待核验', REJECTED: '被拒绝', APPROVED: '开户通过', CLOSED: '已关闭', NOT_STARTED: '尚未申请', OPENED: '已开通', PROCESSING: '处理中', SIGNED: '已签署', SUCCESS: '已完成', FAILED: '失败', CONFLICT: '需处理差异', NOT_READY: '尚未就绪', RUNNING: '处理中', NOT_CONFIRMED: '尚未确认' }
const label = (value: string) => labels[value] || value || '尚未确认'
const realNameLabels: Record<string, string> = { AUDITING: '实名审核中', CONTACT_CONFIRM: '待联系人确认', LEGAL_CONFIRM: '待法人确认', AUDIT_PASS: '实名审核通过', AUDIT_REJECT: '实名审核拒绝', AUDIT_FREEZE: '已冻结', CANCELED: '已撤销', NOT_APPLY: '尚未申请', APPLYMENT_STATE_EDITTING: '资料编辑中', APPLYMENT_STATE_WAITTING_FOR_AUDIT: '实名审核中', APPLYMENT_STATE_WAITTING_FOR_CONFIRM_CONTACT: '待确认联系信息', APPLYMENT_STATE_WAITTING_FOR_CONFIRM_LEGALPERSON: '待账户验证', APPLYMENT_STATE_PASSED: '实名审核通过，需核验授权', APPLYMENT_STATE_REJECTED: '实名审核驳回', APPLYMENT_STATE_FREEZED: '已冻结', APPLYMENT_STATE_CANCELED: '已作废', APPLYMENT_STATE_NOAPPLY: '尚未申请' }
const realNameLabel = (value: string) => realNameLabels[value] || realNameStateLabel(value)
function updateRealNameStates(records: any[]) {
  const states: any = { WX: [], ALI: [] }
  for (const record of records) if (states[record.channel] && !states[record.channel].includes(record.state)) states[record.channel].push(record.state)
  detail.value.realNameStates = states
}
const taskLabel = (type: string) => ({ SUBMIT: '开户提交', OPEN: '业务开通', QUERY: '渠道查询', RECOVER: '超时核验', MATERIAL: '材料上传', REALNAME_APPLY: '实名申请', REALNAME_QUERY: '实名查询', WX_CONFIG: '微信商户配置', WX_CONFIG_QUERY: '微信配置核验' }[type] || type)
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
const columns = reactive([ { title: '进件单号 / 创建时间', key: 'number', width: 260 }, { title: '商户 / 服务商', key: 'merchant', width: 220 }, { title: '应用 / AppID', key: 'application', width: 230 }, { title: '支付渠道', dataIndex: 'ifName', width: 130 }, { title: '平台审核', dataIndex: 'reviewState', key: 'reviewState', width: 140 }, { title: '汇付开户', dataIndex: 'basicState', key: 'basicState', width: 130 }, { title: '业务开通', dataIndex: 'busiState', key: 'busiState', width: 130 }, { title: '参数同步', dataIndex: 'configState', key: 'configState', width: 130 }, { title: '操作', key: 'operation', width: 160, fixed: 'right', align: 'center' } ])
const requiredFields = computed(() => requiredApplymentFields(schema.value[form.merchantType] || [], form.basic, form.merchantType === 'INDV'))
function setError(value: string) { error.value = value }
async function run(action: Function) {
  if (busy.value) return
  busy.value = true; error.value = ''
  try { await action() } catch (e: any) { error.value = e.msg || e.message || '操作失败，请刷新状态后重试'; groupedForm.value?.locate(error.value) } finally { busy.value = false }
}
async function reqTableDataFunc(params: any) {
  try { const result = await props.api.list(params); error.value = ''; return result }
  catch (e: any) { error.value = e.msg || '无法加载进件列表'; throw e }
}
async function load(next = 0) {
  loading.value = true
  try { await infoTable.value?.refTable(next === 1) } finally { loading.value = false }
}
function resetSearch() { for (const key of Object.keys(searchData)) delete searchData[key]; searchData.appId = ''; searchData.mchNo = ''; searchDates.value = undefined; return load(1) }
async function submitDraft() { await save() }
let appsRequest = 0, channelsRequest = 0
async function findApps(search = '') {
  const request = ++appsRequest
  const found = await props.api.apps(search)
  if (request !== appsRequest) return
  const retained = apps.value.filter(app => app.appId === form.appId)
  apps.value = [...new Map([...retained, ...found].map(app => [app.appId, app])).values()]
}
async function create() {
  ++channelsRequest; ++appsRequest; channelsLoading.value = false; channelsError.value = ''; apps.value = []
  detail.value = {}; Object.assign(form, { appId: props.initialAppId || '', ifCode: '', merchantType: 'ENT', basic: {}, business: {}, wxMerchantConfig: {}, autoOpenBusiness: canOpenBusiness.value }); wizardStep.value = 0; selectedMerchant.value = ''; channels.value = []; schema.value = {}; readonlyForm.value = null
  error.value = ''; editing.value = true; visible.value = true; dirty.value = false
  await run(async () => { await findApps(props.initialAppId || ''); if (props.initialAppId) { const app = apps.value.find(app => app.appId === props.initialAppId); if (app) { selectedMerchant.value = app.mchNo; await appChanged(); wizardStep.value = channelStep.value } } })
}
async function show(id: number) { await run(async () => { detail.value = await props.api.detail(id); detailTab.value = 'basic'; readonlyForm.value = null; channelMessages.value = []; editing.value = false; visible.value = true; dirty.value = false }) }
async function edit() {
  await run(async () => { const data = await props.api.form(detail.value.id); Object.assign(form, { ...data, ifCode: detail.value.ifCode, business: data.business || {}, wxMerchantConfig: data.wxMerchantConfig || {}, autoOpenBusiness: data.autoOpenBusiness || (canOpenBusiness.value && ['DRAFT','REJECTED'].includes(detail.value.basicState)) }); schema.value = await props.api.schema(detail.value.ifCode, detail.value.id); await findApps(detail.value.appId); selectedMerchant.value = detail.value.mchNo; wizardStep.value = formStep.value; editing.value = true; dirty.value = false })
}
async function ensureApplication(): Promise<number> {
  if (detail.value.id) return detail.value.id
  if (draftCreation) return draftCreation
  if (!form.appId) throw new Error('请先选择 Jeepay 商户应用，再上传图片')
  if (busy.value) throw new Error('正在处理，请稍后上传图片')
  busy.value = true; error.value = ''
  const request = JSON.parse(JSON.stringify({ ...form, business: prepareBusiness(form.business, form.basic, form.merchantType === 'INDV'), schemaVersion: schema.value.version }))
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
  await run(async () => { const request = { ...form, business: prepareBusiness(form.business, form.basic, form.merchantType === 'INDV'), schemaVersion: schema.value.version, version: detail.value.version }; detail.value = detail.value.id ? await props.api.update(detail.value.id, request) : await props.api.create(request); dirty.value = false; await load(); })
}
async function action(name: string) { await run(async () => { detail.value = await props.api.action(detail.value.id, name, { version: detail.value.version }); await load() }) }
async function loadMessages() { await run(async () => { channelMessages.value = await props.api.messages(detail.value.id) }) }
async function openReview(id: number) {
  if (!props.manager || !can('REVIEW')) return
  await run(async () => {
    const current = await props.api.detail(id)
    if (current.reviewState !== 'PENDING') throw new Error('当前申请不在待审核状态，请刷新列表')
    const [data, published] = await Promise.all([props.api.form(id), props.api.schema(current.ifCode, id)])
    detail.value = current; visible.value = true; editing.value = false; reviewVersion = current.version
    reviewSchema.value = published; reviewBasic.value = data.basic || {}; reviewTab.value = 'basic'
    Object.assign(reviewForm, { decision: 'APPROVE', reason: '', business: prepareBusiness(data.business || {}, data.basic || {}, current.merchantType === 'INDV'), wxMerchantConfig: data.wxMerchantConfig || {} })
    reviewVisible.value = true
  })
}
async function submitReview() {
  if (!props.manager || !can('REVIEW')) return
  await run(async () => {
    if (reviewForm.decision === 'REJECT' && !reviewForm.reason.trim()) throw new Error('请填写驳回原因')
    if (reviewForm.decision === 'APPROVE') {
      try {
        validateBusinessForm(reviewForm.business, reviewBasic.value, detail.value.merchantType === 'INDV', reviewSchema.value)
        validateWechatMerchantConfig(reviewForm.wxMerchantConfig, reviewForm.business, reviewSchema.value)
      } catch (error) { reviewTab.value = 'business'; throw error }
    }
    detail.value = await props.api.review(detail.value.id, { version: reviewVersion, decision: reviewForm.decision, reason: reviewForm.reason, ...(reviewForm.decision === 'APPROVE' ? { business: prepareBusiness(reviewForm.business, reviewBasic.value, detail.value.merchantType === 'INDV'), wxMerchantConfig: reviewForm.wxMerchantConfig } : {}) })
    reviewVisible.value = false; readonlyForm.value = null; await load()
  })
}
async function previewReuse(channel: any) {
  if (!channel.canReuse || !can('ADD') || !can('SYNC') || !form.appId) return
  const appId = form.appId
  await run(async () => { reuseReplaceConfirmed.value = false; reusePreview.value = await props.api.reusePreview(channel.sourceId, appId) })
}
function cancelReuse() { if (!busy.value) { reusePreview.value = null; reuseReplaceConfirmed.value = false } }
async function confirmReuse() {
  if (!reusePreview.value || busy.value) return
  const preview = { ...reusePreview.value }, replaceConfirmed = reuseReplaceConfirmed.value
  await run(async () => {
    detail.value = await props.api.reuse(preview.sourceId, { appId: preview.targetAppId, sourceVersion: preview.sourceVersion, expectedDigest: preview.expectedDigest, replaceConfirmed })
    reusePreview.value = null; reuseReplaceConfirmed.value = false; editing.value = false; dirty.value = false; detailTab.value = 'config'; visible.value = true; await load()
  })
}
async function previewSync() { await run(async () => { syncPreview.value = await props.api.preview(detail.value.id) }) }
async function sync() { await run(async () => { detail.value = await props.api.action(detail.value.id, 'syncConfig', { expectedDigest: syncPreview.value.expectedDigest }); syncPreview.value = null; await load() }) }
async function recover() { await run(async () => { detail.value = await props.api.action(detail.value.id, 'recover', { ...recovery, version: detail.value.version }); recoverVisible.value = false }) }
async function viewMaterial(id: number) { await run(async () => { clearMaterial(); materialUrl.value = URL.createObjectURL(await props.api.material(detail.value.id, id)) }) }
function clearMaterial() { if (materialUrl.value) URL.revokeObjectURL(materialUrl.value); materialUrl.value = '' }
function confirmLeave() { return !visible.value || !editing.value || !dirty.value || window.confirm('有尚未保存的资料，确认离开？') }
function close() { if (busy.value) return; if (!confirmLeave()) return; visible.value = false; clearMaterial() }
defineExpose({ confirmLeave })
watch(form, () => { if (editing.value) dirty.value = true }, { deep: true })
const detailTab = ref('basic'), selectedMerchant = ref(''), channels = ref<any[]>([]), wizardStep = ref(0), groupedForm = ref<any>()
const definitions = ref<any[]>([])
const readonlyForm = ref<any>(null), readonlySchema = ref<any>({})
const appStep = computed(() => 0), channelStep = computed(() => 0), formStep = computed(() => 1)
const channelsLoading = ref(false), channelsError = ref('')
const wizardItems = computed(() => [{ title: props.manager ? '选择商户、应用及渠道' : '选择应用及渠道' }, { title: '填写资料' }])
const merchantOptions = computed(() => [...new Map(apps.value.map(app => [app.mchNo, { value: app.mchNo, label: `${app.mchName} · ${app.mchNo}` }])).values()])
const selectedApp = computed(() => apps.value.find(app => app.appId === form.appId) || (detail.value.id ? { ...detail.value } : null))
const selectedChannel = computed(() => channels.value.find(channel => channel.ifCode === form.ifCode))
const stateOptions = (states: string[]) => states.map(value => ({ value, label: label(value) }))
function datesChanged(value: string[] | null) { searchData.startDate = value?.[0]; searchData.endDate = value?.[1] }
async function appChanged() {
  const request = ++channelsRequest, appId = form.appId
  error.value = ''; form.ifCode = ''; form.basic = {}; form.business = {}; form.wxMerchantConfig = {}; channels.value = []; schema.value = {}; channelsError.value = ''; channelsLoading.value = false
  if (!appId || (props.manager && !apps.value.some(app => app.appId === appId && app.mchNo === selectedMerchant.value))) return
  channelsLoading.value = true
  try { const found = await props.api.channels(appId); if (request === channelsRequest && form.appId === appId) channels.value = found }
  catch (e: any) { if (request === channelsRequest) channelsError.value = e.msg || e.message || '渠道加载失败，请重试' }
  finally { if (request === channelsRequest) channelsLoading.value = false }
}
async function merchantChanged() {
  ++channelsRequest; ++appsRequest; channelsLoading.value = false; channelsError.value = ''
  error.value = ''; form.appId = ''; form.ifCode = ''; form.basic = {}; form.business = {}; form.wxMerchantConfig = {}; channels.value = []; schema.value = {}
  if (selectedMerchant.value) {
    try { await findApps(selectedMerchant.value) } catch (e: any) { error.value = e.msg || e.message || '应用加载失败，请重新搜索' }
  }
}
async function nextStep() {
  if (props.manager && !selectedMerchant.value) { error.value = '请选择商户'; return }
  if (!form.appId || (props.manager && !apps.value.some(app => app.appId === form.appId && app.mchNo === selectedMerchant.value))) { error.value = '请选择当前商户的目标应用'; return }
  if (channelsLoading.value || !form.ifCode || !selectedChannel.value?.available) { error.value = '请选择可申请的支付渠道'; return }
  await run(async () => { schema.value = await props.api.schema(form.ifCode); wizardStep.value = formStep.value })
}
function chooseChannel(channel: any) { if (!channel.available) return; error.value = ''; if (form.ifCode !== channel.ifCode) { form.basic = {}; form.business = {}; form.wxMerchantConfig = {}; schema.value = {} }; form.ifCode = channel.ifCode }
async function editRecord(id: number) { await show(id); if (detail.value.id === id) await edit() }
async function queryRecord(id: number) { await show(id); if (detail.value.id === id) await action('query') }
async function loadReadonlyForm() { await run(async () => { readonlySchema.value = await props.api.schema(detail.value.ifCode, detail.value.id); readonlyForm.value = await props.api.form(detail.value.id) }) }
async function submitWizard() {
  {
    try { validateBasicApplyment(schema.value[form.merchantType] || [], form.basic, form.merchantType === 'INDV'); validateBusinessForm(form.business, form.basic, form.merchantType === 'INDV', schema.value); validateWechatMerchantConfig(form.wxMerchantConfig || {}, form.business, schema.value) }
    catch (e: any) { error.value = e.message || '请核对支付业务及协议配置'; await groupedForm.value?.locate(error.value); return }
  }
  await save(); if (!error.value && detail.value.id) { await action('submit'); if (!error.value) { editing.value = false; detailTab.value = 'basic' } }
}
function openAppConfig() { emit('open-config', detail.value.appId) }
function leave(event: BeforeUnloadEvent) { if (visible.value && editing.value && dirty.value) { event.preventDefault(); event.returnValue = '' } }
onMounted(() => {
  window.addEventListener('beforeunload', leave)
  if (props.api.definitions || (props.manager && props.api.reviewAccess)) void run(async () => {
    await Promise.all([
      props.api.definitions ? props.api.definitions().then((data: any) => { definitions.value = data }) : Promise.resolve(),
      props.manager && props.api.reviewAccess ? props.api.reviewAccess().then((data: any) => { liveReviewAccess.value = Boolean(data.canReview) }) : Promise.resolve(),
    ])
  })
})
onBeforeUnmount(() => { window.removeEventListener('beforeunload', leave); clearMaterial() })
</script>

