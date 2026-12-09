-- 在 applyment-account-reuse.sql 之后执行一次；执行前备份。
-- 不同 AppID 可以各自创建独立进件，继续保留 uk_active_app 防止同一应用重复创建。
-- 原 channel_account_slot 字段保留，供来源账户检索与历史记录兼容。
ALTER TABLE t_mch_applyment DROP INDEX uk_channel_account;
ALTER TABLE t_mch_applyment ADD UNIQUE KEY uk_channel_account (app_id,if_code,channel_account_slot);
