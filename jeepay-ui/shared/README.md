# 运营端与商户端共享代码

`jeepay-ui-manager` 和 `jeepay-ui-merchant` 直接编译此目录的源码。修改共享文件后，两个运行中的 Vite 开发服务都会监听更新；生产环境需要分别重新构建、部署两端。

## 目录

- `components/ConsoleLogin`：共用登录表单，平台标题通过 `title` 传入。
- `components/JeepayLayout`：共用布局、递归菜单及展开/选中事件；`variant="merchant"` 保留商户端的折叠菜单和背景设置，默认是运营端。
- `components/JeepayTable`：表格、操作列、下拉操作及状态组件。
- `components/JeepayUpload`、`JeepayTextUp`、`GlobalLoad`：上传、输入框和加载组件。
- `styles`：主题变量、基础全局样式及导航进度条样式。
- `router/createConsoleRouter.ts`：共用导航守卫。各平台注入登录页、404 页、用户状态、token 存储和业务路由生成器。
- `utils/throttle.js`：节流与防抖。
- `tests/console.test.cjs`：导航和菜单事件回归测试。
- `components/applyment`：双端进件列表、资料、结算账户、材料及办理状态页面；宿主注入请求实例和权限。
- `utils/createApplymentApi.ts`：按宿主请求封装创建运营/商户进件 API，不持有另一端的登录态。数据库仅执行 `jeepay/docs/sql/init.sql` 即完成初始化；完整启用步骤见后端 `docs/channel/huifupay-applyment.md`。

## 使用方式

两个应用均配置了 `@shared` 别名，组件扫描器同时扫描本地和共享组件。例如：

```ts
import ConsoleLogin from '@shared/components/ConsoleLogin/ConsoleLogin.vue'
```

颜色变量通过 Vite 的 Less 配置自动引入，公共全局样式由各应用 `src/global.less` 导入。商户端的表格间距、卡片边框等差异继续保留在商户端的该文件中。不要在本地再创建一个同名共享组件，否则自动扫描可能产生名称冲突。

`@` 始终指向当前应用的 `src`。现有登录及上传组件通过这一别名使用当前应用的 API、用户 store、token 配置和品牌图片，并使用当前应用注册的 `$infoBox`。共享目录不直接引用另一端的源码，因此两端的接口地址和登录态仍分别管理。新增通用组件优先通过 props、插槽和事件传入业务能力，导航守卫使用显式注入。

## 依赖与验证

此目录不单独安装依赖，也不需要先打包。依赖继续在两个应用中分别安装；Vite 的 `resolve.dedupe` 确保共享源码使用当前应用的 Vue、路由、Ant Design Vue 等依赖。TypeScript 路径和开发服务器文件访问范围已同步配置。

在任意一端目录中执行：

```bash
npm ci
npm run dev
npm run test:shared
npm run build
```

修改共享代码后，两端都应执行 `test:shared` 和 `build`。两套测试分别使用对应应用安装的依赖，覆盖首次登录、刷新、用户状态加载失败、未知地址和两种布局菜单的事件同步。测试不替代浏览器交互和外部支付流程验证。

构建或复制项目时，必须同时包含应用目录与同级 `shared` 目录。仓库现有 Dockerfile 以 `jeepay-ui` 根目录为构建上下文，已包含此目录，无需改变构建命令。业务不同的商户/运营页面、卡片和用户菜单仍保留在各自应用中。

## 汇付行业字典

`data/huifupay-mcc.json` 保存汇付官方行业字典快照，运营端、商户端通过 `utils/huifupayOptions.ts` 共用搜索和选项转换。下拉显示行业名称及 MCC 编码，支持名称、编码、大类和小类搜索，提交的值仍为字符串编码，保留前导零。经营类型按渠道约定提交 `1`（实体）或 `2`（虚拟）。

字典来源：[汇付 MCC JSON](https://cloudpnrcdn.oss-cn-shanghai.aliyuncs.com/opps/api/prod/download_file/MCC%E7%A0%81/%E6%B1%87%E4%BB%98mcc.json)，2026-12-08 获取，共 444 条。更新时替换此快照，保留原始字段和字符串编码，并运行两端共享测试及生产构建。页面不在浏览器中请求远端字典。

## 汇付地区与支行字典

`data/huifupay-area.json` 为[汇付省市区编码](https://cloudpnrcdn.oss-cn-shanghai.aliyuncs.com/opps/api/prod/download_file/area/%E7%9C%81%E5%B8%82%E5%8C%BA%E7%BC%96%E7%A0%81.json)原始快照（2026-12-08），包含 31 个省级、369 个市级和 3058 个区县/直属城市叶子选项。注册、经营和结算银行地区控件共用 `AreaSelect`，支持省市区名称、完整地区路径和编码搜索，选择区县时带入所属省市，切换省市时清空原下级。嘉峪关市在官方数据中没有区县子级，使用字典直接提供的 `620200` 作为叶子选项。历史编码仍可回显，不因字典更新自动改写。

`data/huifupay-bank-branches.json` 来自用户提供的 `银行支行编码.xlsx`，2026-12-08 转换。源文件 SHA-256：`252a9c0067b6225f17b690ce1f44556fc30a5541834cc892a91b5042a4dbabb9`。JSON 每行依次为 `[联行号, 联行名称, 总行银行号, 总行银行名称]`，保留全部 154513 条源记录及字符串编码。更新时从 `jeepay-ui` 目录执行：

```bash
python3 shared/scripts/convert-huifupay-branches.py /path/to/银行支行编码.xlsx
```

搜索索引合并 26 条重复联行号记录，并排除 3 条 `aaaaaa` 开头的非数字占位编码，得到 154484 个可选联行号。重复记录对应的总行编码不一致时，选择支行后将可选的总行银行编码留空，不自动猜选、无需人工填写；其他记录选中后带入 `card_info.branch_code`、`branch_name`、`bank_code`。联行号与总行银行编码是不同字段，选择支行不会推断银行所在地。银行卡号及高级结算字段保持不变。

支行 JSON 作为独立静态资源发布，仅在控件首次聚焦或回显已有联行号时从本站加载，不打包进首页 JavaScript。多个控件共享加载结果；失败可重试。搜索支持支行名称、联行号和总行名称/编码，多个空格分隔关键词共同匹配，150ms 防抖，最多展示前 100 项并保留当前选中项。两端构建目录必须完整发布，包含此 JSON 资源。

当前斗拱企业、个人商户进件契约均将 `card_info.bank_code` 标记为 `N`（非必填），因此结算表单不提供“总行银行编码”独立输入框，也不因该字段为空提示补填；支行下拉仍保留无歧义编码的自动带入。已保存的高级结算字段不因隐藏控件而丢失。核对日期：2026-12-08；[企业契约](https://paas.huifu.com/navigator/ossApi/api_shjj_qyshjbxxrz.json)、[个人契约](https://paas.huifu.com/navigator/ossApi/api_shjj_grshjbxxrz.json)。

## 汇付嵌套资料的字段化表单

当前表单及嵌套字段只读取支付接口发布 JSON 中的 `definition`；不提供静态或旧版表单回退。2026-12-08 对照以下接口定义生成并核对：

- 用户指定的[企业 2022 契约](https://paas.huifu.com/navigator/ossApi/api_shjj_qyshjbxxrz.json)、[个人 2022 契约](https://paas.huifu.com/navigator/ossApi/api_shjj_grshjbxxrz.json)。
- 本系统已有新版字段对应的[企业进件契约](https://paas.huifu.com/navigator/ossApi/api_shjj_qyshjbxxrz_kyc.json)、[个人进件契约](https://paas.huifu.com/navigator/ossApi/api_shjj_grshjbxxrz_kyc.json)。请求地址仍为 `/v2/merchant/basicdata/ent`、`/indv`。
- 系统运营配置对应的[商户业务开通契约](https://paas.huifu.com/navigator/ossApi/api_shjj_shywkt_kyc.json)。

`StructuredField.vue` 使用系统 Ant Design Collapse 和原有双列表单。结算卡补充信息、受益人、结算、取现、电子账户、股东、扩展材料、对公卡、签约人、协议及微信/支付宝配置均拆成独立字段；数组可新增、删除，电子账户绑卡和实名资料等下一层仍可折叠填写。结算卡的总行银行编码不重新开放手工填写。

字段编辑复用 `ApplymentFields` 的日期、地区、支行、枚举、上传与私有预览控件。嵌套字段不注册为根表单的同名字段，组合控件通过 `FormItemRest` 隔离，避免重复收集警告。嵌套微信/支付宝 `mcc` 是其各自渠道类目，按官方说明填写，不能套用汇付经营行业 MCC 字典。

顶层及声明为 JSON 字符串的嵌套项仍提交原有 JSON 字符串，数组顺序及原资料中的未知字段保留；可选空分组不主动创建。页面不改开户接口、进件权限、费用开通策略和服务端校验。损坏的历史 JSON 会提示异常并停止该分组编辑，不会用空对象覆盖。数组条目使用稳定标识，删除一项后，未完成的旧上传回调不会写入后续条目。扩展材料的 `file_id` 复用既有上传流程，并同时写入文件类型，正式提交前仍由后台替换为真实汇付文件 ID。

新增回归覆盖容器类型、空分组、未知字段保留、列表增删、异步材料回填隔离及日期/材料字段定义。两端均需运行共享测试和生产构建，并在更新契约后重新核对条件字段说明和枚举。

## 精简开户表单

开户基本资料启用 `requiredOnly` 模式，移除纯可选的 N 字段入口和“补充资料与特殊场景”面板。`huifupayRequiredFields.ts` 统一筛选必填、条件必填和控制字段，两端共用。备注、英文名称、可选结算/取现/电子账户产品、受益人/股东等独立可选分组不再在开户表单显示；隐藏不删除原模型值，保存或编辑其他字段时仍保留历史配置。

不能仅按旧版文档的 `N` 字母删除：2022 版备注中的“对私结算必填”“使用电子签约必填”等仍属条件必填；新版开户字段及现有服务端要求也必须满足。因此保留系统 `required`/`condition` 标记，以及负责人证件有效期类型、结算卡有效期类型等决定截止日期必传条件的控制字段。银行省市仍保留用于地区联动（2022 版两者为必填），个人结算的预留手机号按个人接口要求保留。

在未填写场景时保留待确定的条件项；明确选择后，线上经营隐藏详细地址及门店照片，长期证件隐藏截止日期，个体工商户等无需注册资本的主体隐藏注册资本。对公/对私/非法人结算分别显示相应证明与授权材料；个人或对私账户不再显示非必填的支行联行号，对公结算保留。依赖历史网站地址的 ICP 字段仅在有该地址时显示。

结算补充折叠区也按模式隐藏纯可选字段（如默认结算卡标志），但完整嵌套定义仍保留在契约快照中。运营端“支付业务及协议配置”用于独立的产品开通，继续保留，不把企业/个人开户的 N 标记错误套用到微信、支付宝开通接口。此改动不放宽服务端校验，不修改数据库或删去已经保存的参数。

## 公共参数下拉

`data/huifupay-common-codes.json` 保存 2026-12-08 核对的[公共参数编码](https://paas.huifu.com/open/doc/api/#/api_ggcsbm)快照（官方 Markdown：[公共参数编码](https://paas.huifu.com/partners/api/doc/api_ggcsbm.md)）。自然人证件包含 00–11、13、14、15；不将已注释掉的 12 当成自然人证件类型。机构证照编码、微信支付场景也保留原始字符串。

`huifupayEnums.ts` 为有明确编码的字段提供统一、可按名称/编码搜索的下拉。法人、结算持卡人的证件类型使用自然人字典；股东及企业受益人按接口要求使用 00–11 及 12（营业执照）；微信实名联系人使用公共说明限定的 00、01、11、13、14、15。结算、电子账户、签约和支付场景中具有明确枚举的字段也通过字段专属 options 显示。既有有效值正常回显；不在当前快照的已保存值显示“原编码”，不默认替换或选中第一项，选择新值才按新编码更新。

字段专属枚举优先于公共字典：支付宝法人身份信息中的 `card_type=13` 按该接口解释为港澳居民证，不能套用自然人公共字典中 `13` 的含义；微信和支付宝 `pay_scene` 也分别定义。业务开通接口的支付宝场景按本系统实际调用的接口契约填写 1（线下扫码）、2（线上扫码）、3（非盈利费率），不直接套用公共页面另一处简写。来源仍为上一节所列企业、个人及业务开通契约。

本次只更换已有字段的控件，不重新显示精简模式隐藏的 N 字段，不修改后端参数名、默认值、权限或提交格式。证件号、姓名、联系方式、金额及无完整枚举依据的编号仍为对应输入控件。

## 图片材料类型的内部传递

普通图片上传区域不再显示或允许修改 `Fxx` 输入框。`huifupayMaterials.ts` 根据字段定义自动解析 `file_type`，并处理签约人身份和电子账户授权等场景；上传仍调用原有私有材料接口，后台任务继续把该类型提交给汇付图片接口。编码无法确定时阻止上传并提示核对配置，不默认猜选任意类型。可选扩展资料的 `file_id` 则读取该条资料已有的 `file_type`，不在图片按钮旁重复提供编码输入。

## 客诉管理

`components/complaint/ComplaintPage.vue` 与 `utils/createComplaintApi.ts` 供运营和商户两端共用。微信、支付宝、400 用 Tabs 区分；按宿主权限展示同步、回复、退款审批反馈、本地记录及分派。支付接口开关、数据库迁移和能力范围见 [`huifupay-complaint.md`](../../jeepay/docs/channel/huifupay-complaint.md)。
