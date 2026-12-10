<template>
  <page-header-wrapper>
    <div class="pay-interface-list">
      <JeepayCard
        ref="infoCard"
        :reqCardListFunc="reqCardListFunc"
        :span="vdata.jeepayCard.span"
        :height="vdata.jeepayCard.height"
        :name="vdata.jeepayCard.name"
        :addAuthority="vdata.jeepayCard.addAuthority"
        @addJeepayCard="addOrEdit"
      >
        <template #cardContentSlot="{ record }">
          <div :style="{ height: vdata.jeepayCard.height + 'px' }" class="jeepay-card-content">
            <!-- 卡片自定义样式 -->
            <div
              class="jeepay-card-content-header"
              :style="{
                backgroundColor: record.bgColor,
                height: '100px',
              }"
            >
              <img
                v-if="record.icon"
                :src="record.icon"
                class="interface-icon"
                :alt="record.ifName"
              />
            </div>
            <div class="jeepay-card-content-body">
              <div class="title" :title="record.ifName">{{ record.ifName }}</div>
              <a-space class="interface-capabilities" :size="4" wrap>
                <a-tag v-if="record.isSupportApplyment === 1" color="blue">支持进件</a-tag>
                <a-tag v-if="record.isSupportComplaint === 1" color="green">客诉已开启</a-tag>
              </a-space>
            </div>
            <!-- 卡片底部操作栏 -->
            <div class="jeepay-card-ops">
              <a-tooltip v-if="$access('ENT_PC_IF_DEFINE_EDIT')" placement="top" title="编辑">
                <a-button type="text" :aria-label="`编辑${record.ifName}`" @click="addOrEdit(record.ifCode)"><EditOutlined /></a-button>
              </a-tooltip>
              <a-tooltip v-if="$access('ENT_PC_IF_DEFINE_DEL')" placement="top" title="删除">
                <a-button type="text" :aria-label="`删除${record.ifName}`" @click="del(record.ifCode)"><DeleteOutlined /></a-button>
              </a-tooltip>
            </div>
          </div>
        </template>
      </JeepayCard>
    </div>
    <!-- 新增页面组件  -->
    <PayIfDefineAddOrEdit ref="payIfDefineAddOrEdit" :callbackFunc="refCardList" />
  </page-header-wrapper>
</template>

<script setup lang="ts">
import { API_URL_IFDEFINES_LIST, req } from '@/api/manage'
import PayIfDefineAddOrEdit from './AddOrEdit.vue'
import { reactive, getCurrentInstance, ref } from 'vue'
const { $infoBox, $access } = getCurrentInstance()!.appContext.config.globalProperties

const vdata = reactive({
  jeepayCard: {
    name: '支付接口',
    height: 240,
    span: { xxl: 6, xl: 4, lg: 4, md: 3, sm: 2, xs: 1 },
    addAuthority: $access('ENT_PC_IF_DEFINE_ADD'),
  },
})

const infoCard = ref()
const payIfDefineAddOrEdit = ref()

// 请求支付接口定义数据
function reqCardListFunc() {
  return req.list(API_URL_IFDEFINES_LIST)
}
// 刷新card列表
function refCardList() {
  infoCard.value.refCardList()
}
function addOrEdit(ifCode) {
  payIfDefineAddOrEdit.value.show(ifCode)
}
function del(ifCode) {
  $infoBox.confirmDanger('确认删除？', '', () => {
    req.delById(API_URL_IFDEFINES_LIST, ifCode).then((res) => {
      $infoBox.message.success('删除成功！')
      refCardList()
    })
  })
}
</script>

<style lang="less" scoped>
@import "@shared/styles/pay-interface-card.less";
.pay-interface-list {
  padding: 20px;
}
.interface-icon {
  height: 40px;
  max-width: calc(100% - 32px);
  object-fit: contain;
}
.jeepay-card-content-body {
  height: 90px;
  padding: 12px;
  box-sizing: border-box;
  justify-content: center;
  gap: 8px;
  .title {
    width: 100%;
    font-size: 14px;
    font-weight: 500;
    letter-spacing: normal;
    text-align: center;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}
.interface-capabilities {
  min-height: 22px;
  justify-content: center;
  :deep(.ant-tag) { margin-inline-end: 0; }
}
</style>
