<template>
  <page-header-wrapper>
    <div style="background-color: #f0f2f5; padding: 20px; border-radius: 10px">
      <a-alert message="" type="info" style="width: calc(100% - 24px); margin-bottom: 20px">
        <template #description>
          <p style="display: flex; justify-content: space-between; margin: 0 0 4px">
            计全科技已开放支付接口购买渠道，官方团队开发、源码提供、下载后直接使用。
            <a href="https://docs.jeequan.com/docs/jeepay/jeepay-1ejdnsuhveb16" target="_blank">
              接口下载、安装说明。
            </a>
            <a href="https://www.jeequan.com/ifstore/list.html" target="_blank">前往接口市场 ></a>
          </p>
        </template>
      </a-alert>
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
                height: vdata.jeepayCard.height / 2 + 'px',
              }"
            >
              <img
                v-if="record.icon"
                :src="record.icon"
                :style="{ height: vdata.jeepayCard.height / 5 + 'px' }"
              />
            </div>
            <div
              class="jeepay-card-content-body"
              :style="{ height: vdata.jeepayCard.height / 2 - 50 + 'px' }"
            >
              <div class="title">
                {{ record.ifName }}
                <a-tag v-if="record.isSupportApplyment === 1" color="blue">支持进件</a-tag>
              </div>
            </div>
            <!-- 卡片底部操作栏 -->
            <div class="jeepay-card-ops">
              <a-tooltip placement="top" title="编辑">
                <EditOutlined key="edit" type="edit" @click="addOrEdit(record.ifCode)" />
              </a-tooltip>
              <a-tooltip placement="top" title="删除">
                <DeleteOutlined key="delete" type="delete" @click="del(record.ifCode)" />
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
    height: 200,
    span: { xxl: 8, xl: 4, lg: 4, md: 3, sm: 2, xs: 1 },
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
.title { font-size: 13px; }
</style>
