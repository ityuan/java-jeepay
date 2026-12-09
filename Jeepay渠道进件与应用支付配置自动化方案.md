# Jeepay 渠道进件与应用支付配置自动化方案

版本：V1.0　日期：2026-12-08　适用项目：当前 `java-jeepay` 工作区

建设目标：让运营人员或商户在选择商户应用后完成渠道进件，并将可信的渠道结果同步到该应用的支付参数，减少重复录入，同时保留签约、授权、费率和收款启用的独立控制。

本次交付为方案文档。后续开发、数据库迁移和渠道联调按本方案分阶段实施。

汇付斗拱首期实现及启用说明已另行补充至 [汇付斗拱商户进件](jeepay/docs/channel/huifupay-applyment.md)。该实现采用数据库可靠任务、七张业务表和双端共享页面；进件功能随服务启动，密钥统一使用 `JeepayKit.AES_KEY` 派生，不再要求单独的进件开关与密钥环境变量；旧版独立密钥的密文按使用说明迁移。多渠道 SPI、应用授权自动化及多应用复用仍按本方案后续阶段推进。以下总体设计保留作为扩展依据，不代表全部能力已经上线。

## 1. 需求依据与分析范围

### 1.1 分享内容和本轮需求

[分享聊天](https://chatgpt.com/share/6b17753b-f1c4-83ec-9840-d3955f92c456)当前可读取的内容是一段关于“商户应用 AppID 关联进件与自动配置”的完整方案答复，未展示此前逐轮问答。用户已确认按照这部分内容和本轮聊天继续，不再补充早期需求。因此，下文不推定不可见问答中另有约定。

需求归纳如下。

| 需求来源 | 需要解决的问题 | 本方案安排 |
| --- | --- | --- |
| 分享方案 | 进件必须关联具体商户应用，避免审核后不知道配置哪个应用 | 建单时固定 `mchNo + appId + isvNo + ifCode` |
| 分享方案 | 审核通过后自动同步子商户参数 | 统一配置同步服务、字段映射、差异预览和重试 |
| 分享方案 | 进件、签约、授权、配置和收款状态不能混为一个状态 | 多维状态和支付方式级就绪检查 |
| 分享方案 | 微信、支付宝、云闪付等渠道应可扩展 | 渠道能力声明、独立适配器和统一任务处理 |
| 本轮聊天 | 新增汇付斗拱服务商模式支付 | 复用已有 `huifupay` 交易通道，补充独立的进件能力 |
| 本轮聊天 | 同类支付方式是否要新增渠道专属编码 | 区分 `ifCode` 与 `wayCode`，复用已有支付场景编码 |
| 本轮聊天 | 运营端与商户端公共组件和样式统一维护 | 基于现有 `jeepay-ui/shared` 增加进件共享模块 |
| 本轮聊天 | 登录、菜单、图标、日期、表格、路由等兼容问题反复出现 | 纳入双端回归，新增页面遵循当前 Vue 3 技术栈 |
| 本轮聊天 | 商户应用填写渠道参数时出现无法配置提示 | 延续已统一的参数定义解析契约，区分进件表单与支付配置表单 |
| 本轮聊天 | 本地 ServBay、MySQL、MQ 启动与网络冲突 | 作为开发联调前置环境检查，不混入进件业务逻辑 |

### 1.2 官方开发约定与当前项目差异

按照 [Jeepay 功能开发文档](https://docs.jeequan.com/docs/jeepay/dev_serv)落实菜单权限、实体与服务分层、REST 接口、接口鉴权、操作审计和动态路由注册。具体字段、依赖与框架版本以当前源码为准，不能照搬旧文档示例。

| 项目 | 当前源码事实 | 开发采用的约定 |
| --- | --- | --- |
| 后端 | Java 17、Spring Boot 3.3.7、MyBatis Plus | 使用当前依赖及 Jakarta API，不引入旧版脚手架依赖 |
| 前端 | Vue 3、Vue Router 4、Pinia、Vite、Ant Design Vue 4 | 继续现有构建与组件体系，不改回 Vue 2/Vuex |
| 权限表 | `t_sys_entitlement.sys_type`，主键为 `ent_id + sys_type` | 初始化 MGR、MCH 两套权限，不使用旧示例中的 `system` |
| 权限 ID | 当前 `ent_id` 为 `VARCHAR(64)`，`pid` 为 `VARCHAR(32)` | 新权限和父节点标识控制在 32 字符以内 |
| 应用标识 | `t_mch_app.app_id`、`mch_no` 为 `VARCHAR(64)` | 新表的应用、商户和服务商标识统一兼容 64 字符 |
| 应用支付配置 | `CS.INFO_TYPE_MCH_APP = 3` | `info_type = 3, info_id = appId` |
| 商户参数定义 | 商户 API 返回筛选后的 `mchParams`；运营 API 保留两类定义 | 复用共享解析函数，避免两端各自猜测字段 |

## 2. 当前系统基础与原方案需要纠正的内容

### 2.1 可复用的基础

当前已具备商户、商户应用、服务商、支付接口定义、应用支付参数、支付通道、角色权限、文件存储和 MQ 等基础模块。现有支付参数落在 `t_pay_interface_config`；支付方式与通道启用、商户费率落在 `t_mch_pay_passage`。

当前未发现完整的进件主单、资料版本、审核状态、进件任务及结果自动同步业务。已有个别工具方法或参数注释中出现“进件”，不能据此视为已经实现进件模块。

汇付斗拱现状以 [现有通道说明](jeepay/docs/channel/huifupay.md)及其源码为准：已增加服务商和特约商户参数模型，以及支付、查询、关单、退款和通知处理；其使用前提是商户已经在汇付完成进件及业务开通。它目前不包含自动进件，也不包含内置收银台的汇付 OAuth 能力。

前端已经存在 [shared 目录](jeepay-ui/shared/README.md)，包含公共布局、菜单、表格、上传、登录、样式、路由工厂和工具函数。新功能应在此基础上扩展。

### 2.2 必须纠正的设计点

| 分享方案中的问题或不完整之处 | 当前项目中的修正 |
| --- | --- |
| 将应用配置 `infoType` 写成 `2` | `2` 是商户，`3` 才是商户应用；所有应用同步统一使用常量 `CS.INFO_TYPE_MCH_APP` |
| 商户号、应用 ID 示例长度为 32 | 对齐现有 64 字符字段，避免截断 |
| `service` 或运营控制器直接调用 `payment` 中的进件实现 | 通过持久化任务和 MQ 解耦；具体上游调用仅在支付进程执行，避免 Maven 循环依赖 |
| 一张进件单对应一个 `channelAppId` | 微信公众号、小程序及支付宝应用可能并存，使用按应用类型区分的绑定记录 |
| 以包含 `applymentNo` 的复合唯一键防重复进件 | 流水号本身唯一，不能阻止业务重复；增加业务活动锁及上游幂等流水 |
| 审核通过后直接写参数、创建通道并启用 | 分别执行参数同步、费率确认、通道准备及显式启用 |
| 仅采用事务提交后发送 MQ | 引入同事务 Outbox 持久化，覆盖提交后进程崩溃、消息未发送场景 |
| 将所有渠道进件视为同一审批流程 | 根据各渠道实际开放能力区分开户、签约、产品开通和应用授权 |
| 将所有返回内容作为日志 | 业务日志脱敏；确需保留的原始资料和通知受控加密存储 |

应用配置的关键定位应始终为：

```text
服务商参数：info_type = 1，info_id = isvNo，if_code = 渠道代码
应用参数：  info_type = 3，info_id = appId，if_code = 渠道代码
应用通道：  app_id + if_code + way_code
```

应用参数的现有唯一键是 `(info_type, info_id, if_code)`，通道唯一键是 `(app_id, if_code, way_code)`。新功能复用这些约束，不建立第二套支付配置表。

## 3. 建设范围与实施优先级

### 3.1 第一阶段必须形成的能力

支持服务商模式特约商户进件，由运营端代办或商户端自助填写，完成资料保存、提交、查询、补件、签约/授权状态展示、可信结果映射、支付参数同步、失败重试和审计。选定一个已具备接入资格与接口资料的渠道完成端到端验收。

第一阶段允许自动保存已经验证的支付参数，但新生成的支付接口配置默认停用；只有明确设置了商户费率的支付方式才允许生成停用的通道记录。启用需要额外权限及就绪校验。已有配置和支付通道不因进件结果自动切换或停用。

### 3.2 渠道顺序

分享方案建议先微信闭环，再接支付宝、云闪付；本轮又增加了汇付斗拱需求。因此采用“通用框架 + 单渠道先验收 + 其他渠道依次接入”，不同时承诺四个渠道全部上线。

默认保留微信作为首个验证候选。若汇付的进件接口、服务商权限、测试商户和回调资料先齐备，可将首个适配器切换为汇付，公共数据与界面无需重建。汇付的支付交易代码不能充当其进件接口已经具备的证据。

| 阶段 | 内容 | 完成条件 |
| --- | --- | --- |
| P0 | 渠道能力确认、表单和状态契约、测试资料准备 | 选定首个渠道，提交/查询/通知/签约/开通规则有可核对依据 |
| P1 | 数据表、权限、双端共享页面、任务与通知框架 | 使用模拟适配器完成全流程和异常恢复 |
| P2 | 首个真实渠道闭环与支付参数同步 | 使用受控测试商户验证进件至指定支付方式可用 |
| P3 | 汇付或其他剩余渠道适配 | 每个渠道独立通过同一验收清单 |
| P4 | 多应用复用体验、资料复用、OCR 等增强 | 不改变已上线渠道的隔离和幂等语义 |

第一阶段不扩展普通商户直连开户、不建设完整 CRM、不自动调整费率、不实现渠道自动轮询路由，也不顺带实现转账、分账或对账。OCR、批量导入、批量迁移与自动资料识别放在后续阶段。

## 4. 业务对象与 AppID 关联规则

### 4.1 标识定义

| 标识 | 含义 | 使用边界 |
| --- | --- | --- |
| `mchNo` | Jeepay 商户号 | 数据归属和登录租户隔离 |
| `appId` | Jeepay 商户应用 ID | 支付参数、通道配置及进件目标 |
| `isvNo` | Jeepay 服务商号 | 从商户归属推导，定位服务商渠道凭据 |
| `ifCode` | 支付接口代码，如 `huifupay` | 渠道实现和渠道配置 |
| `wayCode` | 支付场景，如 `WX_JSAPI` | 统一下单与应用通道配置 |
| `applymentNo` | Jeepay 进件单号 | 内部追踪与对外关联 |
| `channelApplymentNo` | 上游进件单号 | 渠道查询和通知匹配 |
| `channelMchNo` | 上游商户号，如汇付商户 ID | 最终映射到该渠道参数模型 |
| `channelAppId` | 微信、支付宝等上游应用标识 | 按公众号、小程序等类型分别绑定 |

Jeepay `appId` 与微信 AppID、支付宝应用 ID、汇付 `huifuId` 不能互相替代。页面名称和接口字段必须明确区分。

### 4.2 建单和变更规则

1. 运营端先选商户，再选该商户启用的应用；商户端只可选择登录商户自己的应用。
2. 后端校验商户为服务商模式特约商户，商户、应用、服务商均有效，渠道支持该模式并具备进件能力。
3. `mchNo`、`isvNo`、商户类型从数据库推导；前端仅提供目标应用及业务资料，运营代办时另提交商户筛选条件供核对。
4. 草稿允许调整资料；第一次提交后冻结关联对象和提交版本。变更应用、服务商或主体时新建业务流程，不篡改历史流水。
5. 商户服务商归属发生变化后，旧单保留审计但禁止继续同步至新归属；必须重新核验服务商和渠道账户关系。
6. 停用应用可查看历史，但不能继续提交、同步或启用收款。已提交单仍可接收可信结果，结果落库不等于启用。

### 4.3 商户级进件与多应用复用

本地进件任务有明确目标 AppID，但上游开户可能以商户主体为单位。不能因为本地新增应用就再次向上游开一个相同商户。

建单先检查同一服务商、渠道、商户及主体是否存在活动进件或已成功账户。活动单存在时引导继续办理；成功账户存在时进入“关联已有渠道商户”流程，按渠道规则补充应用授权与业务开通，不重复开户。

首期成功账户复用只允许经核验后绑定；不自动把一个应用的公众号、小程序授权或全部参数复制给其他应用。未来可抽出独立渠道账户表，第一阶段用成功进件记录和应用绑定表记录来源及复用关系。

## 5. 操作流程与状态

### 5.1 主流程

```mermaid
flowchart TD
  A[选择商户应用与渠道] --> B[检查资格及已有渠道账户]
  B --> C[保存资料草稿]
  C --> D[校验并冻结提交版本]
  D --> E[持久化提交任务]
  E --> F[调用渠道并查询或接收结果]
  F --> G{审核结果}
  G -->|补件或驳回| C
  G -->|通过| H[跟踪签约 授权 产品开通]
  H --> I[生成支付参数差异]
  I --> J[校验并同步至指定应用]
  J --> K[事务提交后广播配置更新]
  K --> L[确认费率与支付方式]
  L --> M[就绪检查及显式启用]
```

渠道可能调整签约、授权与审核的先后顺序，适配器可以表达不同流程，页面不强制所有渠道按同一顺序办理。

### 5.2 状态维度

| 维度 | 建议状态 | 说明 |
| --- | --- | --- |
| 进件 | `DRAFT / QUEUED / SUBMITTING / UNKNOWN / REVIEWING / NEED_ACTION / REJECTED / APPROVED / CLOSED` | `UNKNOWN` 表示提交结果未知，先查证而非新建流水重提 |
| 签约 | `NOT_REQUIRED / NOT_STARTED / PROCESSING / SIGNED / FAILED / EXPIRED` | 无需签约需由渠道规则确认 |
| 授权 | `NOT_REQUIRED / NOT_STARTED / PROCESSING / AUTHORIZED / FAILED / EXPIRED` | 细分授权保存在应用绑定记录 |
| 产品开通 | `NOT_REQUIRED / PENDING / OPENED / FAILED / SUSPENDED` | 必须能表达只开通部分支付方式 |
| 配置同步 | `NOT_READY / READY / RUNNING / SUCCESS / FAILED / CONFLICT` | 同步失败可独立重试，不重新进件 |
| 缓存刷新 | `PENDING / SENT / VERIFIED / FAILED` | 消息发送成功不能直接标记各实例均已刷新 |
| 收款就绪 | `NOT_READY / READY / ENABLED / SUSPENDED` | 按支付方式计算，页面汇总展示 |

状态转换由统一服务校验，不允许前端直接写状态。每次有效转换增加 `version` 并记录来源、渠道状态和本地映射版本。通知乱序时不得简单采用最后到达的一条覆盖业务终态；冻结、撤销等有效后续事件通过专门转换处理。

### 5.3 补件、超时和关闭

补件生成新资料版本，并按渠道规则更新原申请或创建新一轮申请。旧版本不可覆盖。渠道明确允许的新一轮申请才使用新上游请求流水；网络超时必须先查询原流水。

平台“关闭”只关闭本地草稿或办理入口，不能显示为已撤销上游申请。上游撤销需渠道声明支持，并返回可验证结果。已成功开户也不能通过删除本地记录实现销户。

## 6. 后端架构与依赖方向

### 6.1 模块分工

采用现有三个业务进程，首期不新增独立部署服务。渠道进件实现放在支付模块，通过数据库任务和 MQ 唤醒执行，避免运营端、商户端直接依赖支付模块。

| 模块 | 新增内容 | 不承担的职责 |
| --- | --- | --- |
| `jeepay-core` | 实体、状态枚举、进件 DTO、适配器接口、错误码和字段映射结果 | 不访问数据库，不依赖具体支付配置上下文 |
| `jeepay-service` | Mapper、归属校验、进件编排、状态转换、同步事务、任务/Outbox 持久化 | 不依赖 `jeepay-payment`，不直接调用具体渠道客户端 |
| `jeepay-manager` | 运营 API、权限、代办审计、差异确认 | 不在 Controller 内拼接上游请求 |
| `jeepay-merchant` | 商户 API、登录归属过滤、自助办理 | 不允许客户端指定其他服务商或商户费率 |
| `jeepay-payment` | 进件适配器、任务执行器、渠道通知入口、主动查询补偿、配置刷新验证 | 不复用支付订单通知 URL 处理进件通知 |
| `jeepay-components-mq` | 新业务消息、Outbox 发布集成、唤醒/广播 | 消息体不承载证照、银行卡和密钥明文 |
| `jeepay-components-oss` | 受控私有材料存储能力 | 不直接把现有公开图片上传当作进件材料存储 |

依赖保持 `manager/merchant/payment → service → core`。`payment → core` 使用进件 SPI；`service` 只生成持久化任务，不反向引用 `payment`。如后续多个进程确需共享渠道实现，可再抽出依赖 core 的独立适配器库，首期无需为此增加模块。

### 6.2 建议类和目录

```text
jeepay-core/.../entity/
  MchApplyment, MchApplymentRevision, MchApplymentLog
  MchApplymentMaterial, MchApplymentAppBinding
  MchApplymentTask, MchApplymentOutbox
jeepay-core/.../model/applyment/
  ApplymentState, ApplymentCommand, ChannelCapability
  ApplymentResult, ConfigPatch, ReadinessResult
  IApplymentChannelAdapter
jeepay-service/.../mapper/
  对应 Mapper 与 XML
jeepay-service/.../impl/applyment/
  ApplymentAccessService, MchApplymentService
  ApplymentCommandService, ApplymentStateService
  ApplymentConfigService, ApplymentReadinessService
  ApplymentTaskService, ApplymentOutboxService
jeepay-manager/.../ctrl/applyment/MchApplymentController
jeepay-merchant/.../ctrl/applyment/MchApplymentController
jeepay-payment/.../channel/applyment/{wxpay,alipay,ysfpay,huifupay}/
  各渠道进件适配器及专属请求映射
jeepay-payment/.../applyment/
  ApplymentTaskExecutor, ApplymentNotifyController
  ApplymentReconcileJob, ApplymentOutboxPublisher
```

以上为拟新增文件，不表示当前已有这些类。可使用现有代码生成器生成实体、Mapper 和基础服务，但不能覆盖已经编写的业务校验和状态逻辑。

### 6.3 适配器契约

统一接口提供能力声明、资料校验、材料上传、提交、查询、签约/授权操作、可信通知解析、支付配置映射。某项能力不支持时返回明确的能力标识，页面隐藏或解释对应操作，不以空实现伪装成功。

```java
// 契约示意；所有入参均为 core 中的不可变 DTO。
interface IApplymentChannelAdapter {
    String ifCode();
    ChannelCapability capabilities();
    ValidationResult validate(ApplymentSnapshot snapshot);
    SubmitResult submit(SubmitContext context);
    QueryResult query(QueryContext context);
    VerifiedEvent verifyAndParse(NotifyEnvelope envelope);
    ConfigPatch mapConfig(TrustedChannelAccount account);
}
```

签约、应用授权、材料上传等作为显式可选能力，按渠道需要定义独立方法。`SubmitContext` 不引用支付模块的 `MchAppConfigContext` 或 `IsvConfigContext`。执行器按冻结的服务商归属加载凭据，凭据只在内部受控传递，不序列化进任务、通知日志或 API 响应。

## 7. 数据模型与约束

### 7.1 七张新增表

首期使用七张进件业务表，复用现有商户、服务商、应用、支付配置和权限表。公共约定：MySQL 8、InnoDB、utf8mb4，主键 `BIGINT`，时间精度毫秒，业务流水独立唯一；敏感密文保存加密版本及密钥标识，字段内容不进入默认列表查询。

| 表 | 关键字段 | 索引、约束与用途 |
| --- | --- | --- |
| `t_mch_applyment` | `id, applyment_no, mch_no, app_id, isv_no, if_code, channel_env, subject_key, active_slot, channel_applyment_no, channel_mch_no, applyment_state, sign_state, auth_state, product_state, config_state, current_revision, version, last_error_code, reject_summary, submitted_at, approved_at, created_uid, created_sys_type, created_at, updated_at` | 主单和状态；流水唯一；商户/应用/渠道/更新时间索引；渠道单号索引按服务商及环境隔离 |
| `t_mch_applyment_revision` | `id, applyment_id, revision_no, schema_version, adapter_version, credential_ref, payload_cipher, key_id, payload_hash, submit_request_id, channel_applyment_no, frozen_at, created_uid, created_at` | `(applyment_id, revision_no)` 唯一；保存不可变提交快照、凭据版本引用及该轮上游关联，不保存私钥副本 |
| `t_mch_applyment_log` | `id, applyment_id, revision_no, event_type, from_state, to_state, summary, task_id, trace_id, operator_sys_type, operator_id, created_at` | 按进件单和时间查询；只存脱敏摘要，追加记录 |
| `t_mch_applyment_material` | `id, applyment_id, revision_no, material_type, object_key_cipher, file_hash, media_type, size_bytes, channel_file_id_cipher, expires_at, key_id, created_uid, created_at` | 材料类型、版本索引；私有对象定位和渠道材料凭证 |
| `t_mch_applyment_app_binding` | `id, applyment_id, mch_no, app_id, isv_no, if_code, binding_type, channel_mch_no, channel_app_id, auth_state, product_state, auth_data_cipher, key_id, source_revision, config_digest, version, created_at, updated_at` | `(app_id, if_code, binding_type)` 唯一；保留来源进件，分别记录公众号、小程序等授权 |
| `t_mch_applyment_task` | `id, task_no, applyment_id, revision_no, task_type, dedup_key, request_cipher, result_cipher, key_id, state, attempts, max_attempts, next_run_at, lease_owner, lease_until, version, last_error_code, created_at, updated_at` | `task_no`、`dedup_key` 唯一；`state + next_run_at` 索引；提交、查询、回调处理、同步与启用的可恢复任务 |
| `t_mch_applyment_outbox` | `id, event_id, aggregate_id, event_type, destination, payload, state, attempts, next_run_at, lease_owner, lease_until, created_at, sent_at` | `event_id` 唯一；未发送记录扫描索引；只保存任务标识或缓存刷新参数 |

主单身份字段使用 `VARCHAR(64)`；`if_code` 使用 `VARCHAR(20)`；渠道单号、渠道商户号、渠道应用号建议预留 `VARCHAR(128)`，最终按选定渠道核对。状态使用明确枚举映射的 `VARCHAR(32)`。`payload_cipher`、`request_cipher`、`result_cipher` 和受控差异快照使用大文本或二进制密文字段，不受现有 `if_params` 长度限制。

`channelApplymentNo` 在主单上是最新索引，在版本/任务中保留每轮历史，避免旧轮通知找不到关联。进件材料、日志和任务都需要由主单反查归属，不能仅凭子记录 ID 放行。

### 7.2 主单约束示意

以下仅表达迁移设计，不在本轮执行。最终迁移还需要完整字段注释、状态校验、索引长度和真实样本验证。

```sql
-- active_slot：活动流程固定为 1；结束后置 NULL。
-- MySQL 唯一索引允许多个 NULL，从而保留历史单。
UNIQUE KEY uk_applyment_no (applyment_no),
UNIQUE KEY uk_active_subject
  (mch_no, isv_no, if_code, channel_env, subject_key, active_slot),
KEY idx_app_channel_time (app_id, if_code, updated_at),
KEY idx_channel_request (isv_no, if_code, channel_env, channel_applyment_no)
```

`subject_key` 为服务端生成的稳定主体指纹，不存证件明文。首期限定一个 Jeepay 商户对应一个申请主体，避免同一商户利用不同 AppID 绕过活动流程检查；服务端还需串行校验同一商户/服务商/渠道下的活动单。草稿主体调整后，提交前在同一事务内重新计算指纹并校验唯一性。

跨应用的建单和首次提交可锁定商户行或采用等效数据库业务锁，校验、查询既有账户与插入活动单必须在同一事务完成。流程结束后释放 `active_slot`；结果未知期间不释放。审核成功后仍通过成功账户查询及绑定记录阻止重复开户。

唯一索引防并发活动单，成功账户查询防重复开户，两者共同生效。主体指纹相同但跨 Jeepay 商户的情况只允许运营核验，不向其他商户暴露账户存在与否。原方案中 `(mch_no, app_id, if_code, applyment_no)` 不能用于实现上述业务互斥。

### 7.3 版本和任务记录

草稿可编辑工作版本，提交时生成冻结的 revision。`submit_request_id` 在调用上游前持久化，网络重试复用同一流水。任务结果记录渠道响应码、可信状态、响应摘要及配置映射版本；确需保留原文时加密，普通日志只记录引用。

同步任务保存受控的旧配置快照、预期配置摘要及应用后的摘要，供差异比对和受限回滚使用。复用现有支付配置行，无需为每次同步新增一套配置记录。

## 8. 任务、通知、幂等与故障恢复

### 8.1 提交流程

1. Controller 鉴权、归属校验、草稿版本校验和资料规则校验。
2. 一个短事务内冻结 revision、分配上游请求流水、写任务、写 Outbox、推进主单状态。
3. 事务提交后由发布器发送任务唤醒消息。接口返回 `taskNo` 与当前状态，前端轮询详情。
4. 支付进程执行器通过数据库租约领取任务，再调用适配器。外部 HTTP 调用不放在数据库长事务中。
5. 结果以版本条件更新，记录状态和后续查询任务；缓存刷新等消息同样进入 Outbox。

MQ 只提供唤醒和广播，任务表是恢复依据。消息丢失时定时扫描到期任务；消息重复时任务状态和幂等键阻止重复提交。多实例执行使用行锁或带条件更新的租约，续租、超时回收及最大重试次数均可配置。

### 8.2 重试分类

| 情况 | 处理方式 |
| --- | --- |
| 资料不完整或业务驳回 | 停止自动重试，返回字段级错误，等待人工补件 |
| 请求超时、响应无法验签、进程崩溃 | 记录 `UNKNOWN`，按原流水查询；不能立即用新流水开户 |
| 渠道限流或暂时不可用 | 按退避和随机抖动重试，尊重上游限制 |
| 配置参数冲突 | `CONFLICT`，人工查看差异，不盲目覆盖 |
| 本地同步事务失败 | 回滚本地事务，重试同步任务，不重新进件 |
| 配置已落库但缓存消息未发送 | Outbox 重发，保留缓存待刷新状态 |
| 达到最大重试次数 | 进入人工处理队列，保留可追踪错误和重新调度入口 |

上游不支持幂等提交或原流水查询时，超时后必须转人工核验，不能声称平台可以实现外部开户的严格恰好一次语义。

### 8.3 通知接入

拟由支付进程提供独立 `/api/applyments/notify/{ifCode}` 通知入口，其访问控制按当前支付进程实际过滤链配置。该路径是本方案新增契约，不是已有路由。运营端和商户端的 `/api/anon/**` 规则不能直接推定为支付进程已有规则。

通知处理遵循渠道官方协议：保留原始验签字节，校验签名及适用的证书、时间和防重放字段，按服务商及请求上下文匹配本地申请，再校验渠道、主体和申请轮次。验签通过后将事件持久化为去重任务，再按渠道规则应答；处理失败依靠本地任务恢复。

使用上游事件 ID 或经验证业务字段组成 `dedup_key`，不使用可由未认证请求任意指定的单号直接推进状态。历史版本通知仅更新对应版本，不能覆盖当前新一轮申请。签约 URL、授权 URL 的域名和有效期由适配器校验，不把任意渠道返回字符串作为跳转地址。

### 8.4 主动查询补偿

对提交未知、审核中、待签约、授权中和开通中的记录分组查询；不同状态设置不同间隔。关闭、明确失败或完成的任务停止常规轮询，冻结/撤销类后续变化由渠道通知或专项核对覆盖。

每条任务有截止时间、尝试次数、下一执行时间和 traceId。人工查询接口只调度查询任务，防止页面连续刷新直接打满渠道接口。

## 9. 自动同步支付参数与通道配置

### 9.1 写入目标

```text
PayInterfaceConfig：
  infoType = CS.INFO_TYPE_MCH_APP（3）
  infoId   = applyment.appId
  ifCode   = applyment.ifCode

MchPayPassage：
  mchNo  = applyment.mchNo
  appId  = applyment.appId
  ifCode = applyment.ifCode
  wayCode = 已支持且实际开通的支付方式
```

现有 `if_params` 为 `VARCHAR(4096)`。自动同步前检查 JSON 大小和模型可解析性；不能将整份上游进件响应、证照、签约数据或状态历史塞入其中。

### 9.2 当前参数模型映射

下表右侧字段已经存在于项目；左侧表示需要从可信渠道资料中提取的业务信息，并非声称各渠道开户接口具有同名响应字段。

| 渠道 | 已有目标参数类 | 允许映射的核心字段 | 不能自动推定的内容 |
| --- | --- | --- | --- |
| `wxpay` | `WxpayIsvsubMchParams` | `subMchId`、经校验关联的 `subMchAppId` | 开户通过不等于公众号/小程序都已授权 |
| `alipay` | `AlipayIsvsubMchParams` | `appAuthToken` | 商户入驻通过不能凭商户号合成授权 token |
| `ysfpay` | `YsfpayIsvsubMchParams` | `merId` | 不能推定所有产品和终端已开通 |
| `huifupay` | `HuifupayIsvsubMchParams` | `huifuId`、已绑定的 `wxAppId`、`wxLiteAppId` | `terminalDeviceData` 需要真实终端资料，不能填固定示例 |

微信现有模型只有一个 `subMchAppId`，而上游可能存在多个类型应用。绑定表可记录多个授权，但支付参数转换必须遵循当前交易实现实际读取的字段。若单个 Jeepay 应用需要不同微信场景分别使用不同上游 AppID，需要另行扩展模型和交易读取逻辑并回归，不能只增加绑定表便宣称全部可用。

### 9.3 合并策略

统一由 `ApplymentConfigService` 执行以下步骤：

1. 重新校验应用、商户、服务商和渠道身份，锁定目标配置及本次同步任务。
2. 只采用经过验签或受信查询确认的渠道结果，检查来源版本和映射版本。
3. 加载现有参数 JSON，以渠道明确拥有的字段白名单生成 patch；不使用全对象覆盖。
4. 保留未知扩展字段、人工维护的终端资料和密钥。空值、脱敏占位符和未授权 token 不覆盖真实值。
5. 首次无值可自动填入；值一致则幂等成功；非空值变化形成差异并要求确认。修改主商户号或账户归属必须人工核验。
6. 校验合并后的目标参数模型、字段约束、JSON 长度和支付方式条件。
7. 同一事务保存参数、绑定来源、同步快照、日志和缓存刷新 Outbox。更新时使用行锁或版本条件防止覆盖同时发生的人工修改。

同步是字段级受控更新，不是从页面取出脱敏 JSON 再写回。人工确认必须提交预期的旧配置摘要；确认期间配置再次变化则返回冲突并重新预览。

### 9.4 费率与启用

`t_pay_interface_config.if_rate` 与 `t_mch_pay_passage.rate` 作用不同。上游返回费率不直接替代平台商户费率；新通道的 `rate` 非空且没有已确认费率时，不创建伪造的零费率记录。

现有服务展示百分数时乘以 100，保存时除以 100。例如页面 `0.6%` 对应数据库 `0.006000`。自动同步使用 BigDecimal 和同一换算约定，不能重复除以 100，也不能使用浮点数。

新增配置与通道准备默认停用，已有启用状态保持不变。最终启用由有权限的操作人确认费用、支付方式和参数差异。第一阶段该动作放在运营端；商户端只查看状态或按既有授权发起配置申请。

当前 `findMchPayPassage` 会从同一应用支付方式的多个可用接口中返回一个接口，未提供本方案所需的显式优先级。新通道启用时若存在其他启用接口，必须阻止隐式抢占，提示运营显式选择；不要通过自动进件顺带改变支付路由。

费用与通道启用校验需要收口到统一服务，运营端、商户端已有手工配置入口和新进件入口共同调用，防止仅限制新按钮而旧接口仍能绕过。历史手工配置走其现有有效配置校验，不强制补造进件单；涉及已有收款通道的调整单独确认并回归。

### 9.5 缓存刷新

应用支付参数应复用 `ResetIsvMchAppInfoConfigMQ` 的 `RESET_TYPE_MCH_APP`，填写 `mchNo` 和 `appId`。`ResetAppConfigMQ` 当前用于系统分组配置，不适合替代应用支付参数刷新。

配置事务提交后通过 Outbox 广播。发布成功标记 `SENT`；若需展示 `VERIFIED`，必须新增版本摘要核验或消费回执机制，覆盖所有存活支付实例及新启动实例加载。现有广播没有这类业务回执，不能仅据 MQ send 返回值显示刷新全部完成。

启用前校验目标版本已加载；刷新失败可重发，不回滚上游开户。已有人工配置入口后续也应纳入同样的版本及刷新策略，避免新功能正确而旧入口继续产生覆盖竞态。

### 9.6 支付方式级就绪条件

对于通过本功能配置的方式，只有商户、应用、服务商及接口启用，渠道账户可信，所需签约/授权有效，产品已开通，参数模型校验通过，商户费率已确认，缓存版本已验证且通道路由无冲突，才可执行启用。启用成功还需目标 `MchPayPassage.state = 1` 及应用支付接口配置有效。

就绪检查返回每个 `wayCode` 的独立条件与 `blockingReasons`。某个方式缺少小程序授权时，只阻塞相关方式，不把整张进件单改成审核失败。渠道不要求的条件必须显式标记 `NOT_REQUIRED`，不能用空字符串默认为完成。

## 10. 支付方式编码与汇付斗拱边界

### 10.1 新通道不必新增专属支付方式

`ifCode` 表示由哪个支付接口处理，`wayCode` 表示用户采用什么支付场景。接入汇付斗拱需要 `huifupay` 接口定义及相应支付实现，但微信 JSAPI 仍使用 `WX_JSAPI`，支付宝扫码仍使用 `ALI_QR`。

当前汇付通道声明的方式为 `WX_JSAPI`、`WX_LITE`、`WX_BAR`、`ALI_JSAPI`、`ALI_QR`、`ALI_BAR`。进件通过后也只能准备该实现支持、该商户实际获准开通的方式，不能把渠道平台所有产品直接全部挂上。

只有出现现有场景无法表达的新能力，才新增 `CS.PAY_WAY_CODE`、支付方式字典、RQ/RS、参数转换和 UI 展示，并单独评审兼容性。不会创建仅用于重复表达已有微信/支付宝场景的 `HUIFU_WX_*` 编码。

### 10.2 汇付自动进件的补充工作

已有支付通道使用 `sysId`、`productId`、签名密钥等服务商配置以及商户 `huifuId`。进件适配器应确认这些凭据是否同时具备开户、业务开通、材料上传和状态查询权限，不根据支付调用成功推断开户权限。

针对 [斗拱官方文档入口](https://paas.huifu.com/docs/api/#/api_jksm)，在 P0 完成以下接口核对表；当前方案不虚构开户 URL、签约状态码或回调 ACK。

| 需确认事项 | 适配器输出或约束 |
| --- | --- |
| 企业/个体/个人等实际支持主体及资料要求 | 对应 schema、条件必填规则、可支持主体清单 |
| 新增商户、查询商户、资料变更及请求幂等约定 | 提交及查询契约，上游流水和商户号映射 |
| 聚合业务开通和支付产品状态 | 按方式返回 `productState`，不把开户成功视为支付产品全部开通 |
| 签约流程、链接有效期和签署结果 | 独立 `signState` 和受控签约动作 |
| 微信公众号/小程序、支付宝应用绑定规则 | 分类型绑定、授权状态及目标参数映射 |
| 终端备案和 `terminal_device_data` 要求 | 真实终端资料校验，缺失时对应方式不可启用 |
| 通知签名、证书轮换、应答与重试 | 独立进件通知适配，不直接套用交易通知应答 |
| 测试环境、服务商权限和额度限制 | 对应环境配置、联调账号和功能开关 |

汇付 `huifuId` 只能从可信开户/查询结果或经核验的既有账户关联取得；它不是 `sysId`，也不是 Jeepay 应用 ID。支付宝、微信用户身份获取及内置收银台 OAuth 属于另外的交易前置能力，自动进件不等于补齐这些能力。

## 11. API 契约

### 11.1 接口分组

运营 API 服务使用 `/api/mchApplyments`；商户 API 服务使用 `/api/mch/applyments`。两组接口可以共用 service，但 Controller、权限上下文及可见字段分别处理。代理到不同服务时仍保留清晰前缀，避免误调用。

| 方法与相对路径 | 含义 | 权限操作后缀 |
| --- | --- | --- |
| `GET /` | 条件分页列表 | `LIST` |
| `GET /{id}` | 脱敏详情、状态、下一步操作 | `VIEW` |
| `POST /` | 新增草稿 | `ADD` |
| `PUT /{id}` | 更新可编辑资料，携带 version | `EDIT` |
| `POST /{id}/submit` | 校验、冻结版本并调度提交 | `SUBMIT` |
| `POST /{id}/query` | 调度主动查询 | `QUERY` |
| `GET /{id}/configPreview` | 获取参数差异和阻塞条件 | `VIEW`，敏感差异另受 `SYNC` 限制 |
| `POST /{id}/syncConfig` | 同步或重试同步 | `SYNC` |
| `POST /{id}/signAction` | 获取/刷新受控签约动作 | `SIGN` |
| `POST /{id}/authAction` | 发起应用授权 | `AUTH` |
| `POST /{id}/close` | 关闭本地办理流程 | `CLOSE` |
| `POST /{id}/enable` | 运营显式启用指定方式 | `ENABLE`，商户端首期不开放 |
| `GET /{id}/logs` | 脱敏日志分页 | `VIEW` |
| `GET /tasks/{taskNo}` | 查询本单任务结果 | 对应业务权限及归属校验 |
| `GET /availableApps` | 可选择应用 | `ADD` |
| `GET /channels?appId=...` | 可办理渠道与能力 | `ADD` 或 `VIEW` |
| `GET /schemas/{ifCode}` | 返回版本化进件 schema | `ADD` 或 `EDIT` |
| `POST /{id}/materials` | 私有材料上传/登记 | `EDIT` |
| `GET /{id}/materials/{materialId}/preview` | 受控材料预览 | `MATERIAL` |

静态路径如 `tasks`、`availableApps`、`channels` 需在路由与参数类型上消除与 `{id}` 的歧义。已提交的记录不提供物理删除接口；草稿清理按独立保留策略处理。

### 11.2 请求与响应示例

```json
{
  "appId": "Jeepay应用ID",
  "ifCode": "huifupay",
  "schemaVersion": "huifupay-applyment-v1",
  "formData": {},
  "materialIds": []
}
```

运营端可附带 `mchNo` 供选择校验，商户端忽略或拒绝传入的租户覆盖字段。具体 `formData` 由 P0 核定的渠道 schema 约束，不在通用 DTO 中固定全部渠道表单字段。

提交类请求携带客户端幂等键及预期 version；服务端将幂等键绑定到操作者范围、进件单、版本及动作。同键不同载荷拒绝，同键同载荷返回原任务。返回继续使用当前 `ApiRes` 包装：

```json
{
  "taskNo": "AT20261208000001",
  "applymentNo": "AP20261208000001",
  "state": "QUEUED",
  "version": 4,
  "nextActions": ["VIEW"],
  "blockingReasons": []
}
```

示例仅为 `ApiRes.data`。异步动作优先返回 HTTP 202；前端请求封装须确认接受全部 2xx，并按统一错误码处理。若现有封装需要 HTTP 200，则统一返回 `QUEUED + taskNo`，不能把异步受理写成业务完成。

建议错误码分为应用归属错误、资料校验错误、重复活动流程、版本冲突、渠道能力不支持、提交未知、配置冲突、费率未确认和缓存待刷新。对商户端不存在或不归属的 ID 返回一致的错误，不泄露其他租户信息。

### 11.3 通知与公共接口

渠道通知入口不使用商户登录态；由适配器进行完整上游身份认证。资料上传、详情、主动查询、配置同步和签约链接获取均为受登录与权限保护的业务接口，不因渠道回调需要匿名访问而一并放行。

## 12. 菜单、权限与审计

在运营“商户管理”下和商户“商户中心”下分别增加“渠道进件”。对应 `sys_type` 为 `MGR`、`MCH`，权限 ID 可同名，授权记录按系统区分。

| 资源 | ent_id / 配置 | MGR | MCH |
| --- | --- | --- | --- |
| 左侧菜单 | `ENT_MCH_APPLYMENT`，`ML`，`component_name=MchApplymentPage` | 父节点 `ENT_MCH` | 父节点 `ENT_MCH_CENTER` |
| 列表 | `ENT_MCH_APPLYMENT_LIST` | 可授权 | 可授权 |
| 查看 | `ENT_MCH_APPLYMENT_VIEW` | 可授权 | 仅本商户 |
| 新增/编辑 | `ENT_MCH_APPLYMENT_ADD / EDIT` | 可授权 | 仅本商户 |
| 提交/查询 | `ENT_MCH_APPLYMENT_SUBMIT / QUERY` | 可授权 | 仅本商户 |
| 参数同步 | `ENT_MCH_APPLYMENT_SYNC` | 差异确认 | 仅受控字段，不改费用与服务商凭据 |
| 签约/授权 | `ENT_MCH_APPLYMENT_SIGN / AUTH` | 代办受限 | 本商户受控动作 |
| 材料预览 | `ENT_MCH_APPLYMENT_MATERIAL` | 单独授权 | 单独授权且归属校验 |
| 关闭 | `ENT_MCH_APPLYMENT_CLOSE` | 可授权 | 仅允许的本地流程 |
| 收款启用 | `ENT_MCH_APPLYMENT_ENABLE` | 单独授权 | 首期不开放 |

所有动作资源初始化为 `PB`，不显示在侧栏。Controller 每个业务方法显式配置 `@PreAuthorize`；前端 `$access` 只决定展示，不能替代后端校验。角色权限增量授予指定角色，不能默认授予所有历史角色。

进件提交、资料修改、参数同步、签约/授权发起、账户绑定、启用及人工恢复记录操作审计。使用 `@MethodLog` 前检查 AOP 是否采集完整请求参数；敏感接口采用脱敏 DTO 或专用审计方式，不让默认日志泄露资料。记录操作者、来源系统、申请、版本、动作、结果及 traceId。

## 13. 双端前端与 shared 方案

### 13.1 页面结构

运营端列表提供商户、应用、服务商、渠道、进件、签约、同步状态筛选；商户端去掉跨商户、跨服务商选项。列表显示明确的 Jeepay 应用名称/ID，避免只显示主体名称。

新建采用“选择应用及渠道 → 填写主体及经营资料 → 上传材料 → 预览确认 → 提交”。草稿保存与正式提交分离，离开页面时提示未保存内容；提交按钮防重复点击但仍依靠后端幂等保护。

详情包括申请概览、资料版本、材料、状态时间线、签约/授权、产品开通、配置差异、通道就绪检查和操作日志。审核通过但签约未完成时，明确显示阻塞原因；配置成功但费率未确认时不显示“已可收款”。

应用列表增加“渠道进件”入口，带入已校验的 `appId`；已有“支付配置”页面继续可用，并展示配置来源、同步状态和进入进件单的链接，不替换所有手工配置流程。

### 13.2 共享边界

```text
jeepay-ui/shared/
  components/applyment/
    ApplymentForm.vue
    ApplymentStatus.vue
    ApplymentTimeline.vue
    ApplymentMaterialUpload.vue
    ApplymentConfigDiff.vue
    ApplymentReadiness.vue
    ApplymentAppSelect.vue
  composables/useApplyment.ts
  types/applyment.ts
  utils/applymentSchema.ts
  styles/applyment.less

jeepay-ui/jeepay-ui-manager/src/views/applyment/
  List.vue, Detail.vue, AddOrEdit.vue
jeepay-ui/jeepay-ui-merchant/src/views/applyment/
  List.vue, Detail.vue, AddOrEdit.vue
```

共享组件通过 props、事件及注入的 API/权限能力工作；不直接 import 某一端的 store、Axios 实例、路由单例或业务用户类型。运营端跨商户选择器由运营壳提供，商户端壳注入当前商户范围。共用的只是 UI 与业务状态转换，不共用可绕过租户隔离的请求上下文。

渠道进件 schema 独立于支付配置 `normalMchParams/isvsubMchParams/mchParams`。后者只描述最终支付参数，不能直接承担证件、结算、签约等进件资料结构。schema 需要支持版本、分组、条件显示、服务端校验、字段脱敏、材料类型和渠道错误映射；不允许通过 schema 下发任意 JS、HTML 或网络目标。

### 13.3 动态路由与兼容

两端 `src/config/appConfig.js` 注册 `MchApplymentPage`，与数据库 `component_name` 对齐；详情可采用受保护子路由 `/applyments/:id`。应用入口使用已有 query 传参约定或声明过的路由参数，不能传递未声明的 `params.appId`，避免再次出现 Vue Router 丢弃参数警告。

继续复用当前图标组件、`PageHeaderWrapper`、布局事件和表格列宽处理。表单 `model` 绑定对象，日期区间为空使用组件支持的 `null/undefined` 而非空字符串，预设区间使用当前组件要求的数组结构；颜色输入使用规范十六进制值；禁止对只读 props 直接双向赋值。

商户支付参数页继续使用 `getMerchantParamDefinitions` 解析 `mchParams`；运营端按商户类型解析完整定义。同步后刷新应用配置页面，不以无参数定义作为“进件失败”的判断依据。

## 14. 资料保护与访问隔离

进件资料包括证照、证件、联系人、结算信息、签约和授权数据，采用最小返回字段、受控预览和私有存储。列表只展示必要的脱敏摘要。

材料上传校验类型、大小、文件真实格式及恶意内容，不信任扩展名；限制远程拉取，防止任意 URL 下载和内网访问。私有对象使用短期签名或鉴权流式预览，访问前重新核验商户及申请归属，并禁止长效公开链接和将签名 URL 写入日志。

申请快照、授权 token、完整通知及敏感配置差异采用带密钥版本的加密存储，密钥由受控配置提供。不能直接把现有支付 `if_params` 全部加密字符串替换，因为当前支付参数工厂期望 JSON；若要加密现有配置存储，需要单独补充兼容的统一读写编解码层和迁移。

签约/授权回跳使用绑定申请、渠道及有效期的一次性 state，验证重放和过期。回跳页面结果不作为授权成功依据，最终采用可信查询/通知确认。授权 token 不返回浏览器，必要展示仅返回掩码和有效状态。

材料保留、到期清理及备份恢复规则由项目数据政策确定，并在上线前配置。删除材料不删除业务审计来源。开发和测试使用脱敏或专用测试资料，用户无需向聊天提供私钥或真实证件。

## 15. 既有数据接入与上线回滚

### 15.1 增量迁移

新增独立 `docs/sql/channel-applyment.sql` 等增量迁移文件，创建新表和新权限，配套变更校验清单。不重新执行包含建库重建语句的 `init.sql`，也不自动改写历史支付参数。

已有手工配置应用显示“手工配置/待核验”，不伪造“进件已通过”状态。需要转入新流程时，通过受控的“关联已有渠道账户”动作校验渠道商户号、服务商归属和应用授权，再记录来源；不得批量猜测历史配置对应的进件单。

原有汇付增量脚本只负责支付接口定义，新进件迁移与其分离。旧应用无需重新录入所有服务商密钥。

### 15.2 发布顺序

1. 在隔离测试库验证增量迁移、唯一索引和版本兼容，准备数据库及材料备份。
2. 先完成数据库表及权限迁移，再发布后端的任务处理及回调代码，三个服务统一使用相同的 core 加密配置。
3. 验证 MQ、补偿扫描、私有材料存储、凭据读取和公网通知可达。
4. 发布共享组件及双端页面，按角色授权。
5. 为指定服务商、渠道、商户白名单开启，先允许办理和停用配置同步。
6. 完成真实渠道闭环后单独开放启用操作，逐步扩大范围。

上线配置至少包含渠道能力开关、办理白名单、提交限流、任务并发、查询间隔、重试上限、材料限制及自动同步策略。默认不开启自动启用收款。

### 15.3 回滚边界

通过权限暂停新建和提交后，保留通知、查询和任务恢复能力，避免上游处理中申请失联。软件回滚优先回滚页面和新入口，数据库采取向后兼容的新增变更，不直接删表。

配置恢复仅在目标配置仍与本次同步后的摘要一致、且没有后续人工修改时使用旧快照；否则转差异处理。撤销本地配置无法撤销上游开户，需调用渠道明确支持的业务操作或人工处理。

## 16. 本地开发与运维检查

本地仍使用当前 ServBay 管理的 Java、数据库、缓存及相关服务，MQ 按当前实际部署方式使用。诊断环境问题先通过 ServBay MCP 检查运行状态、端口、版本及日志；不在业务代码中硬编码端口或关闭鉴权来规避环境问题。

此前 Docker 提示网络地址池重叠，属于 Docker 网络配置问题，应检查现有网络及 Compose 子网后解决，不能通过调整进件状态或渠道 SDK 修复。前端 `npm ci` 的弃用和审计提示也不能直接用 `npm audit fix --force` 批量升级处理；依赖升级与进件功能分开验证。

本地进件联调还需可被渠道访问的 HTTPS 回调地址。内网服务启动成功、材料表单能打开或本地模拟测试通过，都不能替代上游接入资格和真实回调验证。测试环境、渠道环境和凭据必须匹配，并在申请记录/任务中保留环境上下文或对应的凭据版本引用，避免跨环境查询及通知误配。

监控至少包括任务积压/最老任务时间、提交未知数量、审核超时、通知验签失败、重复通知、配置冲突、同步失败、Outbox 延迟和缓存待刷新。业务日志用 `applymentNo + taskNo + traceId` 串联，避免输出敏感资料。

## 17. 验收清单

| 类别 | 必须验证的场景 | 通过标准 |
| --- | --- | --- |
| 租户隔离 | 直接换 appId、申请 ID、材料 ID、taskNo；伪造 mchNo/isvNo | 无法读写其他商户数据；子资源同样校验归属 |
| 权限 | 无提交、同步、材料、启用权限时直接调用 API | 后端拒绝，前端展示与后端权限一致 |
| 关联 | 同商户多应用、同渠道多服务商、服务商归属变化 | 参数始终写入正确应用；旧归属不能继续同步 |
| 防重复 | 双击、并发提交、不同应用同主体重复申请 | 返回同任务或业务冲突；无重复上游开户 |
| 不确定结果 | 提交超时、进程崩溃、任务租约过期 | 原流水查证，不以新流水盲目重提 |
| 资料版本 | 审核中编辑、补件、旧轮通知 | 已提交快照不变，旧轮不覆盖当前轮 |
| 通知 | 签名篡改、错误公钥、错商户、重复、乱序、未知申请 | 非可信通知不改变状态；重复处理幂等 |
| 渠道状态 | 部分产品通过、待签约、授权过期、冻结 | 对应方式显示真实阻塞原因，不能提前启用 |
| 参数映射 | wx/alipay/ysf/huifu 模型解析、缺字段、超长 JSON | 字段正确且长度合规，无整份响应入 ifParams |
| 参数冲突 | 人工改值与自动同步并发、重复同步、主商户号变化 | 无丢失更新；非空差异需确认；重复同步不重复建行 |
| 费用 | 无费率、0.6% 换算、上游费率与商户费率不同 | 无默认零费率误启用，无重复比例换算 |
| 路由 | 新旧通道支持同一支付方式 | 不自动抢占原有通道，显式冲突处理 |
| 事务/MQ | 事务回滚、提交后消息失败、重复消费、实例离线 | Outbox 可恢复；所有实例加载正确版本 |
| 材料 | 大文件、伪造格式、过期链接、跨租户预览 | 服务端拒绝或鉴权；日志和公开对象无资料泄露 |
| 前端双端 | 登录、菜单、列表、抽屉、刷新详情、应用入口、参数编辑 | 无新增 Vue 警告、只读 props 更新或路由丢参 |
| 渠道真实闭环 | 受控商户提交、审核/补件、签约/授权、开通、同步 | 与渠道后台状态一致，能在指定方式完成受控交易验证 |
| 运维恢复 | 应用停用、服务商停用、重启、软件回滚 | 不误启用；上游在途申请仍可查询和处理 |

测试采用状态转换单测、适配器合同测试、MySQL 8 并发与事务集成测试、双端组件及路由测试、端到端流程测试和真实渠道联调。模拟适配器应能稳定复现超时、驳回、签约延迟、重复通知和冲突。

后续实施时执行后端相关模块构建、进件测试与现有交易通道回归；前端执行共享逻辑测试及运营/商户两套生产构建。仅修改方案文档不需要运行支付测试或重建服务，本轮不产生这些测试已通过的结论。

## 18. 开发任务与交付物

| 工作包 | 具体交付物 | 依赖 |
| --- | --- | --- |
| 渠道合同核对 | 首渠道能力矩阵、接口版本、资料 schema、状态映射、通知与幂等规则、测试账号准备记录 | 无 |
| 数据与领域 | 七表完整增量 DDL、实体/Mapper、状态枚举、版本与租户校验 | 合同核对 |
| 可靠任务 | 任务领取、租约、幂等、Outbox、查询补偿、通知受理、人工恢复 | 数据与领域 |
| 配置同步 | 白名单映射、差异预览、冲突确认、同步快照、费用与就绪检查、缓存刷新验证 | 数据与领域、首渠道映射 |
| 后端 API | 两端 Controller、OpenAPI 契约、错误码、权限、审计和材料接口 | 领域与任务 |
| 前端 | shared 进件组件、两端页面壳、动态路由、应用入口、支付配置来源展示 | API/schema |
| 首渠道 | 完整适配器及测试夹具、真实流程联调记录 | 任务及渠道资格 |
| 其他渠道 | 支付宝、云闪付、汇付等各自契约和适配器 | 公共框架及各渠道权限 |
| 发布运维 | 功能开关、白名单、监控、告警、迁移/回滚及材料保留手册 | 全流程验收 |

每个工作包需提交可审查的变更和对应验证结果。P1 使用模拟渠道即可先验证平台流程；只有 P2 真实渠道验收通过，才允许对该渠道展示“支持自动进件并同步支付配置”。

### 18.1 开发前需要落实的外部条件

以下是执行关口，不影响按本方案先开发通用框架：

| 条件 | 当前安排 | 缺失时的处理 |
| --- | --- | --- |
| 首渠道选择及接入资格 | 默认微信候选，汇付资料齐备可优先替换 | 保留模拟适配器，真实渠道按钮不开放 |
| 上游完整接口与签约/授权规则 | 按 P0 核对，记录文档版本和字段 | 不编造请求地址、状态码及签名规则 |
| 商户费率来源 | 复用运营确认的费用配置 | 未确认则不能生成可启用通道 |
| 终端备案及应用授权 | 按真实商户提供受控资料 | 仅对应支付方式保持未就绪 |
| 资料存储、密钥和保留策略 | 使用私有存储与受控密钥配置 | 不上线真实资料提交 |
| 公网回调及测试商户 | 在受控环境联调 | 本地模拟通过不代表生产验收 |

## 19. 依据与源码索引

外部依据：

- [分享聊天：AppID 关联进件与自动配置方案](https://chatgpt.com/share/6b17753b-f1c4-83ec-9840-d3955f92c456)：需求分析范围见第 1 节。
- [Jeepay 功能开发文档](https://docs.jeequan.com/docs/jeepay/dev_serv)：菜单权限、分层、API、鉴权、审计和动态路由的开发约定；版本及字段差异已按当前源码调整。
- [Jeepay 通道对接文档](https://docs.jeequan.com/docs/jeepay/dev_channel)：此前支付通道接入的参考入口；新进件能力不等同于交易通道接入。
- [汇付斗拱接口文档](https://paas.huifu.com/docs/api/#/api_jksm)：汇付后续接口核对入口，进件接口明细需按第 10 节补齐。

当前项目事实可从以下文件核对：

- [后端模块与版本](jeepay/pom.xml)、[service 依赖](jeepay/jeepay-service/pom.xml)。
- [账号类型与支付方式常量](jeepay/jeepay-core/src/main/java/com/jeequan/jeepay/core/constants/CS.java)。
- [现有表结构及菜单初始化](jeepay/docs/sql/init.sql)。
- [商户应用实体](jeepay/jeepay-core/src/main/java/com/jeequan/jeepay/core/entity/MchApp.java)、[商户实体](jeepay/jeepay-core/src/main/java/com/jeequan/jeepay/core/entity/MchInfo.java)。
- [应用支付配置实体](jeepay/jeepay-core/src/main/java/com/jeequan/jeepay/core/entity/PayInterfaceConfig.java)、[支付通道服务](jeepay/jeepay-service/src/main/java/com/jeequan/jeepay/service/impl/MchPayPassageService.java)。
- [商户支付配置 API](jeepay/jeepay-merchant/src/main/java/com/jeequan/jeepay/mch/ctrl/merchant/MchPayInterfaceConfigController.java)。
- [应用配置刷新消息](jeepay/jeepay-components/jeepay-components-mq/src/main/java/com/jeequan/jeepay/components/mq/model/ResetIsvMchAppInfoConfigMQ.java)、[支付进程刷新处理](jeepay/jeepay-payment/src/main/java/com/jeequan/jeepay/pay/mq/ResetIsvMchAppInfoMQReceiver.java)。
- [微信参数](jeepay/jeepay-core/src/main/java/com/jeequan/jeepay/core/model/params/wxpay/WxpayIsvsubMchParams.java)、[支付宝参数](jeepay/jeepay-core/src/main/java/com/jeequan/jeepay/core/model/params/alipay/AlipayIsvsubMchParams.java)、[云闪付参数](jeepay/jeepay-core/src/main/java/com/jeequan/jeepay/core/model/params/ysf/YsfpayIsvsubMchParams.java)。
- [汇付通道现状与使用前提](jeepay/docs/channel/huifupay.md)、[汇付特约商户参数](jeepay/jeepay-core/src/main/java/com/jeequan/jeepay/core/model/params/huifupay/HuifupayIsvsubMchParams.java)。
- [前端共享说明](jeepay-ui/shared/README.md)、[商户参数定义解析](jeepay-ui/shared/utils/payConfigSchema.ts)、[共享路由工厂](jeepay-ui/shared/router/createConsoleRouter.ts)。
- [运营路由注册](jeepay-ui/jeepay-ui-manager/src/config/appConfig.js)、[商户路由注册](jeepay-ui/jeepay-ui-merchant/src/config/appConfig.js)、[商户前端依赖](jeepay-ui/jeepay-ui-merchant/package.json)。

本方案中的拟新增表、类、接口、目录及状态均属于后续开发设计；既有功能和拟建能力通过上述章节明确区分。
