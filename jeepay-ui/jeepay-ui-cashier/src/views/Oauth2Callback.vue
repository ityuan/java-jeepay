<template>
  <div>
    <p style="font-size:16px;">正在跳转...</p>
  </div>
</template>

<script>
import { getChannelUserId } from '@/api/api'
import wayCodeUtils from '@/utils/wayCode'
import channelUserIdUtil from '@/utils/channelUserId'
import config from '@/config'
import { oauthCallbackParams } from '@/utils/oauthCallback'

export default {
  mounted() {
    const allQuery = oauthCallbackParams(this.$route.query, window.location.search)

    const that = this
    getChannelUserId(allQuery).then(res => {
      channelUserIdUtil.setChannelUserId(res)

      const payWay = wayCodeUtils.getPayWay()
      if (payWay && payWay.routeName) {
        that.$router.replace({ name: payWay.routeName, query: { [config.urlTokenName]: config.cacheToken } })
      } else {
        that.$router.push({ name: config.errorPageRouteName, query: { errInfo: '无法识别支付方式' } })
      }
    }).catch(res => {
      that.$router.push({ name: config.errorPageRouteName, query: { errInfo: (res && (res.msg || res.message)) || '获取用户信息失败' } })
    })
  }
}
</script>
