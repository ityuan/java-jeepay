-- 汇付斗拱服务商模式：仅插入缺失定义，不覆盖已有配置和商户密钥，可重复执行。
-- 已有数据库只执行本文件，不要重新执行 init.sql 或历史 patch.sql。
INSERT INTO t_pay_interface_define
(if_code, if_name, is_mch_mode, is_isv_mode, config_page_type, isv_params,
 isvsub_mch_params, normal_mch_params, way_codes, icon, bg_color, state, remark)
SELECT 'huifupay', '汇付斗拱', 0, 1, 1,
'[{"name":"sysId","desc":"汇付服务商系统号 sys_id","type":"text","verify":"required"},{"name":"productId","desc":"汇付分配的产品号 product_id","type":"text","verify":"required"},{"name":"privateKey","desc":"服务商 RSA 私钥（PKCS#8）","type":"textarea","verify":"required","star":"1"},{"name":"huifuPublicKey","desc":"汇付平台 RSA 公钥（X.509）","type":"textarea","verify":"required"},{"name":"gatewayUrl","desc":"网关地址（留空使用 https://api.huifu.com）","type":"text"}]',
'[{"name":"huifuId","desc":"直属特约商户汇付 ID","type":"text","verify":"required"},{"name":"wxAppId","desc":"微信公众号 AppID（WX_JSAPI 必填）","type":"text"},{"name":"wxLiteAppId","desc":"微信小程序 AppID（WX_LITE 必填）","type":"text"},{"name":"terminalDeviceData","desc":"已备案终端信息 terminal_device_data（JSON 对象）","type":"textarea"}]',
NULL, '[{"wayCode":"WX_JSAPI"},{"wayCode":"WX_LITE"},{"wayCode":"WX_BAR"},{"wayCode":"ALI_JSAPI"},{"wayCode":"ALI_QR"},{"wayCode":"ALI_BAR"}]', NULL, '#1677FF', 1, '汇付斗拱直属特约商户聚合支付'
WHERE NOT EXISTS (SELECT 1 FROM t_pay_interface_define WHERE if_code = 'huifupay');
