-- 一次性增量迁移；在 applyment-refactor.sql 后执行，先备份。
-- 保留商户级渠道账户防重；新增应用级记录防重，复用记录不占开户槽位。
ALTER TABLE t_mch_applyment ADD COLUMN source_applyment_id BIGINT NULL;
ALTER TABLE t_mch_applyment ADD COLUMN channel_account_slot TINYINT NULL DEFAULT 1;
UPDATE t_mch_applyment SET channel_account_slot=NULL WHERE basic_state='CLOSED' AND active_slot IS NULL;
ALTER TABLE t_mch_applyment DROP INDEX uk_active_mch;
ALTER TABLE t_mch_applyment ADD UNIQUE KEY uk_active_app (app_id,if_code,active_slot);
ALTER TABLE t_mch_applyment ADD UNIQUE KEY uk_channel_account (mch_no,isv_no,if_code,channel_account_slot);
ALTER TABLE t_mch_applyment ADD KEY idx_applyment_source (source_applyment_id);
