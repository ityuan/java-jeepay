# 汇付斗拱服务商通道

接口代码为 `huifupay`，仅支持服务商的直属特约商户。实现遵循 Jeepay 的通道命名、参数工厂和 Spring 服务发现约定，采用独立的签名 HTTP 客户端，不使用有全局商户状态的 SDK 配置。

## 已实现的能力

| Jeepay 支付方式 | 斗拱交易类型/接口 | 调用方提供的数据 |
| --- | --- | --- |
| `WX_JSAPI` | `T_JSAPI`，聚合正扫 | 对应公众号的 `openid` |
| `WX_LITE` | `T_MINIAPP`，聚合正扫 | 对应小程序的 `openid` |
| `WX_BAR` | 聚合反扫，斗拱按付款码识别渠道 | `authCode` |
| `ALI_JSAPI` | `A_JSAPI`，聚合正扫 | `buyerUserId` |
| `ALI_QR` | `A_NATIVE`，聚合正扫 | 无额外用户标识，返回二维码链接 |
| `ALI_BAR` | 聚合反扫，斗拱按付款码识别渠道 | `authCode` |

包含支付、主动查单、关单、退款申请/查询、支付通知、退款通知。支付参数沿用 Jeepay 现有 RQ/RS，微信支付数据包保留斗拱返回的 `pay_info`，支付宝 JSAPI 映射到 `alipayTradeNo`，扫码支付返回 `CODE_URL`。

本节介绍支付交易；独立的商户进件与业务开通见 [汇付斗拱商户进件](huifupay-applyment.md)，需要先完成数据库增量迁移。当前不包括分账、转账、对账及 OAuth 用户授权。JSAPI/小程序调用方需通过自己配置的应用获取匹配的用户标识后发起请求。Jeepay 内置收银台的自动 OAuth 需要额外实现通道用户授权服务，本通道未注册 `huifupayChannelUserService`。未实现的支付方式不会在本通道中声明支持，分账订单会在请求上游前被拒绝。

## 安装

已有数据库只执行独立增量文件：

```bash
cd jeepay
mysql -h 127.0.0.1 -P 3306 -u root -p jeepaydb < docs/sql/channel-huifupay.sql
```

SQL 只补充缺失的接口定义，可以重复执行，不覆盖既有接口定义、服务商密钥或商户配置。初始化新数据库时 `init.sql` 已包含同一定义。不要为了安装该通道重新执行 `init.sql` 或整份历史 `patch.sql`。

重新编译并重启运营 API、商户 API 和支付网关，使三个服务均使用包含新参数模型的 core 包。三个项目的前端继续使用通用支付参数配置表单，无需独立页面。

```bash
mvn -pl jeepay-manager,jeepay-merchant,jeepay-payment -am clean package
```

本地如遇无效 JAVA_HOME，可按已安装的 ServBay JDK 17 路径设置：

```bash
export JAVA_HOME=/Applications/ServBay/package/openjdk/17/current
export PATH="$JAVA_HOME/bin:$PATH"
```

## 后台配置

1. 在运营平台“服务商管理”中，给目标服务商配置“汇付斗拱”：
   - `sysId`：汇付分配的服务商系统号，对应请求外层 `sys_id`。
   - `productId`：汇付分配的产品号。
   - `privateKey`：当前服务商 RSA 私钥，PKCS#8 Base64 或带 PEM 头尾的文本。
   - `huifuPublicKey`：汇付平台公钥，X.509 Base64 或 PEM，用于同步响应与通知验签。不是服务商自己的公钥。
   - `gatewayUrl`：默认留空，使用 `https://api.huifu.com`。需要测试环境时只填写汇付确认的 HTTPS 网关，不推测沙箱域名。
2. 创建/选用归属该服务商的“特约商户”，在该商户应用的支付通道中配置“汇付斗拱”：
   - `huifuId`：已经完成进件和业务开通的直属特约商户汇付 ID，不填写服务商的系统号。
   - `wxAppId`：本商户已在汇付完成关联配置的微信公众号 AppID，使用 `WX_JSAPI` 时必填。
   - `wxLiteAppId`：已关联的微信小程序 AppID，使用 `WX_LITE` 时必填。
   - `terminalDeviceData`：按实际终端备案及交易场景填写的 JSON 对象字符串；具体字段以汇付文档和商户权限为准，不使用固定示例终端号。
3. 为需要的支付方式设置费率并启用。
4. 将系统支付网关地址设置为汇付能够访问的公网地址，确认支付网关、数据库、Redis、RocketMQ 及补单任务正常运行。

密钥只在本地配置页面/受控配置存储中录入，不提交到 Git，也不需要发到聊天中。服务商参数脱敏返回时不修改内存中的原始私钥。

图片材料接口 `/v2/supplementary/picture` 按[官方图片协议](https://paas.huifu.com/partners/api/doc/shgl/shjj/api_shjj_shtpsc.md)独立处理，不要求响应带签名；支付、退款、开户等接口不适用该例外，继续强制验签。进件材料处理及脱敏诊断见 [进件文档](huifupay-applyment.md)。

## 调用与回调

统一下单继续调用 Jeepay 原有接口，例如 `/api/pay/unifiedOrder`，传入上述 `wayCode`。统一订单号作为斗拱 `req_seq_id`，按订单创建时刻的北京时间生成 `req_date`；查单和退款使用原交易日期，跨日后不使用查询当天日期代替原始日期。

金额在 Jeepay 中保持整数“分”，请求上游时用 BigDecimal 转为保留两位小数的“元”，不使用浮点换算。`channelExtra` 仅允许传入 `terminal_device_data`、`risk_check_data` 两个文档扩展对象（对象或 JSON 对象字符串），不能覆盖商户号、金额、请求流水号和回调地址。未显式传入风控数据时，按请求/订单的客户端 IP 构造 `ip_addr`。

回调地址由系统生成：

```text
/api/pay/notify/huifupay/{payOrderId}
/api/refund/notify/huifupay/{refundOrderId}
```

汇付按 `application/x-www-form-urlencoded` POST `resp_data` 和 `sign`。只有验签通过且商户、请求流水号、请求日期、金额与本地订单一致，才处理终态并返回 `RECV_ORD_ID_` 加请求流水号。支付和退款的业务幂等状态更新沿用 Jeepay 通知控制器，通道本身不直接写订单表。不匹配或验签失败的通知不返回成功应答。

交易结果以 `trans_stat` 为准：`S` 成功、`F` 失败、`P` 处理中、`I` 初始。仅“接口受理成功”不能视为已支付。网络超时、HTTP 异常、验签失败、查单不存在/未获得可信终态时保留未知状态，通过补单/主动查询确认；不得使用新订单号重新扣款来解决超时。

关单返回中的 `trans_stat` 是“关单操作状态”，与 `org_trans_stat`（原支付状态）不同。只有明确关单成功，Jeepay 才将订单关闭。

## 接口版本与依据

实现按 2026-12-08 查阅的官方文档使用以下地址，不把所有接口强制替换成同一版本：

| 操作 | 地址 |
| --- | --- |
| 聚合正扫 | `/v3/trade/payment/jspay` |
| 聚合反扫 | `/v3/trade/payment/micropay` |
| 支付查询 | `/v3/trade/payment/scanpay/query` |
| 关单 | `/v2/trade/payment/scanpay/close` |
| 退款 | `/v3/trade/payment/scanpay/refund` |
| 退款查询 | `/v3/trade/payment/scanpay/refundquery` |

参考：

- [Jeepay 通道对接](https://docs.jeequan.com/docs/jeepay/dev_channel)
- [斗拱接口说明](https://paas.huifu.com/docs/api/#/api_jksm)
- [聚合正扫](https://paas.huifu.com/docs/api/#/smzf/api_jhzs)
- [聚合反扫](https://paas.huifu.com/docs/api/#/smzf/api_jhfs)
- [查单](https://paas.huifu.com/docs/api/#/smzf/api_qrpay_cx)
- [关单](https://paas.huifu.com/docs/api/#/smzf/api_qrpay_jygd)
- [退款](https://paas.huifu.com/docs/api/#/smzf/api_qrpay_tk)
- [退款查询](https://paas.huifu.com/docs/api/#/smzf/api_qrpay_tkcx)
- [加签验签](https://paas.huifu.com/docs/start/#/api_v2jqyq)
- [异步消息规范](https://paas.huifu.com/docs/start/#/ybxx/jiekouguifan_ybxx)
- [官方 Java SDK 参考](https://github.com/huifurepo/bspay-java-sdk-parent)，核对请求包和签名方式时参考提交 `3b2915d1328bd8887b435bf2a6737c2cc3b67fbf`。

## 验证

```bash
mvn -pl jeepay-payment -am -Dtest='Huifupay*Test' -Dsurefire.failIfNoSpecifiedTests=false test
```

本地测试生成临时 RSA 密钥并使用伪造传输层，不调用真实汇付接口、不发起真实付款/退款、不写业务数据库。覆盖签名、篡改和错误公钥、六种下单参数、商户/金额/日期核对、查询、超时未知、支付数据映射、支付/退款通知以及关单状态区分。

真实联调仍需具备：汇付开通的服务商和直属特约商户、对应支付权限/终端备案、正确公钥私钥、匹配的微信/支付宝用户标识和可达回调域名。使用受控测试商户验证成功/失败/用户取消、重复通知、延迟通知、跨日查单、退款处理中转成功后，才能据此判断生产可用性；本地单测不代表真实渠道已通过验收。
