import config from '@/config'
import wayCode from '@/utils/wayCode'

// 每个收银台订单及支付方式独立保存授权，避免不同商户公众号间串用 OpenID。
const key = () => `jeepay.cashier.auth:${config.cacheToken}:${wayCode.getPayWay()?.wayCode || ''}`
const read = () => {
  try { return JSON.parse(sessionStorage.getItem(key()) || 'null') } catch { return null }
}
export default {
  getChannelUserId: () => read()?.channelUserId || '',
  getAuthToken: () => read()?.authToken || '',
  setChannelUserId: (value) => {
    if (!value?.channelUserId || !value?.authToken) throw new Error('微信授权未返回有效用户信息，请重新扫码')
    sessionStorage.setItem(key(), JSON.stringify(value))
  },
  clear: () => sessionStorage.removeItem(key())
}
