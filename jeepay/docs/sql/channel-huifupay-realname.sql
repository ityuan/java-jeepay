-- 汇付独立实名认证：在已有进件迁移之后执行；不覆盖原记录。
CREATE TABLE IF NOT EXISTS t_mch_applyment_realname (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 applyment_id BIGINT NOT NULL, channel VARCHAR(3) NOT NULL,
 pay_channel_id VARCHAR(32) NOT NULL DEFAULT '', pay_scene VARCHAR(2) NOT NULL,
 source_task_id BIGINT NOT NULL, auto_apply CHAR(1) NOT NULL,
 state VARCHAR(48) NOT NULL, authorize_state VARCHAR(24) NULL,
 channel_applyment_id VARCHAR(128) NULL, payload_cipher LONGTEXT NULL, result_cipher LONGTEXT NULL,
 pending_task_id BIGINT NULL, pending_action VARCHAR(16) NULL,
 last_error_code VARCHAR(64) NULL, version BIGINT NOT NULL DEFAULT 1,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_realname_channel (applyment_id,channel,pay_channel_id,pay_scene),
 KEY idx_realname_pending (state,pending_task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='按商户及子渠道独立跟踪实名申请与授权';
