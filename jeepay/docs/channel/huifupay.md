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

本节介绍支付交易；独立的商户进件与业务开通见 [汇付斗拱商户进件](huifupay-applyment.md)，全新数据库由 `init.sql` 一次初始化。当前不包括分账、转账、对账及 OAuth 用户授权。JSAPI/小程序调用方需通过自己配置的应用获取匹配的用户标识后发起请求。Jeepay 内置收银台的自动 OAuth 需要额外实现通道用户授权服务，本通道未注册 `huifupayChannelUserService`。未实现的支付方式不会在本通道中声明支持，分账订单会在请求上游前被拒绝。

## 安装

全新数据库只执行一次完整初始化：

```bash
cd jeepay
mysql -h 127.0.0.1 -P 3306 -u root -p jeepaydb < docs/sql/init.sql
```

初始化已包含汇付支付、进件、实名、客诉的最终表结构、完整表单和菜单权限，不需要额外 SQL；不导入任何真实密钥或商户业务资料。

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
   - `wxAppSecret`：该公众号的 AppSecret；使用本系统收银台自动获取 OpenID 时必填。仅配置在服务端，不是微信支付 API 密钥。商户自行获取 OpenID 后直接调用统一下单时不要求此字段。
   - `wxLiteAppId`：已关联的微信小程序 AppID，使用 `WX_LITE` 时必填。
   - `terminalDeviceData`：按实际终端备案及交易场景填写的 JSON 对象字符串；具体字段以汇付文档和商户权限为准，不使用固定示例终端号。
3. 为需要的支付方式设置费率并启用。
4. 将系统支付网关地址设置为汇付能够访问的公网地址，确认支付网关、数据库、Redis、RocketMQ 及补单任务正常运行。

密钥只在本地配置页面/受控配置存储中录入，不提交到 Git，也不需要发到聊天中。服务商参数脱敏返回时不修改内存中的原始私钥。

图片材料接口 `/v2/supplementary/picture` 按[官方图片协议](https://paas.huifu.com/partners/api/doc/shgl/shjj/api_shjj_shtpsc.md)独立处理，不要求响应带签名；支付、退款、开户等接口不适用该例外，继续强制验签。进件材料处理及脱敏诊断见 [进件文档](huifupay-applyment.md)。

## 调用与回调

### 自有微信公众号收银台

`jeepay-ui-cashier` 按目标应用实际启用的支付通道发起授权。汇付通道使用该应用的 `wxAppId/wxAppSecret`，不读取 `wxpay` 官方通道的公众号配置。微信授权后由支付服务换取 OpenID，收银台携带服务端签发的授权凭据下单，公众号 AppID、支付通道或收银台订单变化时须重新授权。

在微信公众号后台配置实际收银台的网页授权域名，在微信支付侧配置实际调起支付页面的授权目录，并确保该公众号 AppID 已关联目标微信商户号。运营端「系统配置 → 应用配置」的 `cashierSiteUrl`（独立收银台地址）控制收银台入口与网页授权回调，使用现有 `t_sys_config` 存储，不新增表。填写 `https://cashier.07903.cn` 时，入口为 `https://cashier.07903.cn/index.html#/hub/{token}`，微信授权回调为不带 hash 的 `https://cashier.07903.cn/index.html?jeepayToken={token}&oauthCallback=1`，页面加载后恢复内部 `#/oauth2Callback/{token}` 路由，前端 `VITE_BASE_URL=/`。若部署在子目录，例如 `https://cashier.example/pay`，前端资源路径设为 `/pay/`。留空时使用支付网关的 `/cashier/index.html`，对应 `VITE_BASE_URL=/cashier/`。支付通知、扫码图片接口及其他服务端接口仍由 `paySiteUrl` 生成。独立域名可反向代理 `/api/` 至支付服务并留空 `VITE_API_BASE_URL`；也可设置实际支付网关 API 地址，并在网关配置允许该收银台源的跨域访问。授权 state 在 Redis 保存 20 分钟并一次性消费；浏览器授权按订单和支付方式保存于 sessionStorage。

进件同步的公众号 AppID 不等于拥有该公众号的 AppSecret。没有汇付自有公众号的 AppSecret 时，不能通过本系统直接换取它的 OpenID，应接入汇付提供的授权代理或托管支付；自有收银台未实现授权代理；需要托管支付时可使用下述 `HUIFU_CASHIER` 独立支付方式。汇付支付宝收银台授权也尚未实现，不会借用微信授权或官方支付宝通道的用户标识。

发布时同时更新支付服务和收银台前端；旧页面保存的裸 OpenID 不再用于下单，需要重新扫码授权。进件状态和支付通道启用状态不因本功能自动改变。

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


## 汇付统一收银台（托管 H5/PC）

商户业务开通请求在服务端加签前固定注入 `half_pay_host_flag: "Y"`（统一收银台开关），无需在进件动态表单中填写。业务重新提交同样生效；现有已开通商户不会因更新代码自动重新提交业务开通。

该能力与 `QR_CASHIER`（Jeepay 自有收银台）、`WX_JSAPI`（自有公众号直接下单）独立。调用汇付 H5/PC 预下单接口，由汇付返回收银台链接，授权与支付交互由已开通的托管项目负责。无需先调用本系统 `/api/cashier/channelUserId`。这不等于绕过商户准入、支付产品权限或汇付托管项目配置。

前置配置：

1. 服务商向汇付开通统一收银台产品并取得可用于目标商户的项目号。
2. 运营端「服务商管理 → 汇付斗拱参数」填写 `hostingProjectId`（托管项目号）、`hostingProjectTitle`（账单项目标题，选填）。系统号、产品号、签名密钥沿用该服务商已有配置。
3. 应用汇付参数填写正确的 `huifuId`；在应用支付通道配置中启用 `HUIFU_CASHIER` 并设置平台费率。支持的实际支付产品、渠道交易费率由汇付侧配置。
4. 新环境仍只执行 `docs/sql/init.sql`。现有本地数据库已补充支付方式和参数定义，不会自动启用商户支付通道，也不会更改已有服务商密钥。

统一下单仍调用 `POST /api/pay/unifiedOrder`，公共参数、商户签名、金额单位（分）保持现有规范。示例业务字段：

```json
{
  "mchNo": "你的商户号",
  "appId": "你的Jeepay应用ID",
  "mchOrderNo": "你的唯一订单号",
  "wayCode": "HUIFU_CASHIER",
  "amount": 21,
  "currency": "CNY",
  "subject": "测试商品",
  "body": "测试商品",
  "channelExtra": "{\"payDataType\":\"payUrl\",\"requestType\":\"M\",\"transType\":\"T_JSAPI,A_JSAPI\"}"
}
```

`channelExtra`：

| 参数 | 说明 |
| --- | --- |
| payDataType | `payUrl`（默认）、`codeUrl`、`codeImgUrl`，沿用本系统链接/二维码响应格式 |
| requestType | `M`（默认，H5）、`P`（PC） |
| transType | 选填，逗号分隔的汇付支付类型，例如 `T_JSAPI,A_JSAPI`；不传由托管项目提供可用支付方式。单个类型可能直接进入支付页 |

回跳地址使用公共参数 `returnUrl`，由服务端放入 `hosting_data.callback_url`；异步通知固定为本系统支付服务通知地址，再由 Jeepay 通知商户，调用方不能覆盖汇付项目号、商户号、金额和异步通知地址。固定不合单、不允许未完成时切换支付方式；不支持本通道分账。

商户端「支付测试 → 其它支付 → 汇付统一收银台」提供二维码调试入口，仅在该应用已启用对应支付通道后显示。订单创建成功仅为支付中；跳转回 `returnUrl`、返回链接、预下单成功均不表示付款成功。

服务端生命周期：

| 操作 | 汇付端点 |
| --- | --- |
| 预下单 | `/v2/trade/hosting/payment/preorder` |
| 查单 | `/v2/trade/hosting/payment/queryorderinfo` |
| 关单 | `/v2/trade/hosting/payment/close` |
| 退款 | `/v2/trade/hosting/payment/htRefund` |
| 退款查询 | `/v2/trade/hosting/payment/queryRefundInfo` |

查单按托管预下单 `order_stat` 与交易状态判定结果；查询接口的 `resp_code=00000000` 仅表示查询成功。通知沿用 `resp_data` 原文 RSA 验签，并校验商户号、原流水、日期、金额。网络异常、验签失败、响应错配或状态冲突留待查询，不当作支付成功。退款走托管退款端点；线上交易退款还需按汇付要求配置已备案终端 `terminalDeviceData`，请求传入付款方/请求方 IP 风控信息。此版本未实现合单、拆单及特殊支付方式的定制业务扩展。

官方文档：[H5/PC 预下单](https://paas.huifu.com/open/doc/api/#/cpjs/api_cpjs_hosting)、[统一收银台查单](https://paas.huifu.com/open/doc/api/#/cpjs/api_cpjs_hostingcx)、[退款](https://paas.huifu.com/open/doc/api/#/cpjs/api_cpjs_hostingtk)、[退款查询](https://paas.huifu.com/open/doc/api/#/cpjs/api_cpjs_hostingtkcx)、[关单](https://paas.huifu.com/open/doc/api/#/cpjs/api_cpjs_hostinggd)。实现使用官方 Markdown 参数表，未向生产汇付发起下单、退款或扣款验证；上线前需以已开通的项目号做小额联调。
