-- 一次性增量迁移：在 channel-huifupay-applyment.sql 之后执行，执行前备份。
-- 不删除原申请、任务、材料、实名、支付参数或授权。
ALTER TABLE t_pay_interface_define
 ADD COLUMN is_support_applyment TINYINT NOT NULL DEFAULT 0;
ALTER TABLE t_pay_interface_define
 ADD COLUMN applyment_params LONGTEXT NULL;
ALTER TABLE t_pay_interface_define
 ADD COLUMN applyment_version VARCHAR(64) NOT NULL DEFAULT '1.0';
ALTER TABLE t_pay_interface_define
 ADD COLUMN applyment_desc VARCHAR(500) NULL;
ALTER TABLE t_mch_applyment_revision ADD COLUMN schema_snapshot LONGTEXT NULL;
UPDATE t_pay_interface_define SET is_support_applyment=1,applyment_version='huifupay-merchant-20261208',applyment_desc='完成开户、支付业务开通、实名与协议后，同步至选定的商户应用。' WHERE if_code='huifupay';
