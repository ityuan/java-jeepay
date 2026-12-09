-- 汇付斗拱商户进件增量迁移；先备份，在目标库审核后执行。不会覆盖支付配置或角色授权。
-- 不要重新导入 init.sql；本脚本不执行 DROP/DELETE。
CREATE TABLE IF NOT EXISTS t_mch_applyment (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 applyment_no VARCHAR(32) NOT NULL, mch_no VARCHAR(64) NOT NULL, app_id VARCHAR(64) NOT NULL,
 isv_no VARCHAR(64) NOT NULL, if_code VARCHAR(20) NOT NULL DEFAULT 'huifupay',
 merchant_type VARCHAR(8) NOT NULL, channel_env VARCHAR(64) NOT NULL,
 active_slot TINYINT NULL DEFAULT 1, channel_mch_no VARCHAR(128) NULL,
 basic_apply_no VARCHAR(128) NULL, busi_apply_no VARCHAR(128) NULL,
 basic_state VARCHAR(32) NOT NULL DEFAULT 'DRAFT', busi_state VARCHAR(32) NOT NULL DEFAULT 'NOT_STARTED',
 sign_state VARCHAR(32) NOT NULL DEFAULT 'UNKNOWN', config_state VARCHAR(32) NOT NULL DEFAULT 'NOT_READY',
 cache_state VARCHAR(32) NOT NULL DEFAULT 'PENDING',
 current_revision INT NOT NULL DEFAULT 1, version BIGINT NOT NULL DEFAULT 1,
 last_error_code VARCHAR(64) NULL, result_cipher LONGTEXT NULL,
 created_uid BIGINT NOT NULL, created_sys_type VARCHAR(8) NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_applyment_no (applyment_no),
 UNIQUE KEY uk_active_mch (mch_no,isv_no,if_code,active_slot),
 KEY idx_app (app_id,if_code), KEY idx_pending (basic_state,busi_state,updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='应用关联的商户进件主单';
CREATE TABLE IF NOT EXISTS t_mch_applyment_revision (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, applyment_id BIGINT NOT NULL,
 revision_no INT NOT NULL, schema_version VARCHAR(64) NOT NULL,
 payload_cipher LONGTEXT NOT NULL, payload_hash CHAR(64) NOT NULL,
 frozen_at DATETIME(3) NULL, created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_revision (applyment_id,revision_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='不可变提交版本与可编辑草稿';
CREATE TABLE IF NOT EXISTS t_mch_applyment_log (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, applyment_id BIGINT NOT NULL,
 event_type VARCHAR(32) NOT NULL, summary VARCHAR(256) NOT NULL,
 operator_sys_type VARCHAR(8) NOT NULL, operator_id BIGINT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), KEY idx_log (applyment_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='仅含脱敏摘要的进件审计';
CREATE TABLE IF NOT EXISTS t_mch_applyment_material (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, applyment_id BIGINT NOT NULL,
 file_type VARCHAR(16) NOT NULL, media_type VARCHAR(64) NOT NULL, size_bytes INT NOT NULL,
 payload_cipher LONGTEXT NOT NULL, file_hash CHAR(64) NOT NULL,
 channel_file_id VARCHAR(128) NULL, state VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), KEY idx_material (applyment_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='私有加密图片及渠道材料编号';
CREATE TABLE IF NOT EXISTS t_mch_applyment_app_binding (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, applyment_id BIGINT NOT NULL,
 mch_no VARCHAR(64) NOT NULL, app_id VARCHAR(64) NOT NULL, isv_no VARCHAR(64) NOT NULL,
 if_code VARCHAR(20) NOT NULL, channel_mch_no VARCHAR(128) NOT NULL,
 config_digest CHAR(64) NOT NULL, source_revision INT NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_binding (app_id,if_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='可信进件与应用支付配置绑定来源';
CREATE TABLE IF NOT EXISTS t_mch_applyment_task (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, applyment_id BIGINT NOT NULL, revision_no INT NOT NULL,
 task_type VARCHAR(32) NOT NULL, dedup_key VARCHAR(160) NOT NULL,
 req_seq_id VARCHAR(32) NOT NULL, req_date CHAR(8) NOT NULL,
 request_cipher LONGTEXT NULL, result_cipher LONGTEXT NULL, state VARCHAR(32) NOT NULL DEFAULT 'QUEUED', attempts INT NOT NULL DEFAULT 0,
 next_run_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), lease_owner VARCHAR(64) NULL,
 lease_until DATETIME(3) NULL, last_error_code VARCHAR(64) NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_dedup (dedup_key), UNIQUE KEY uk_req (req_seq_id),
 KEY idx_task_due (state,next_run_at), KEY idx_task_app (applyment_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='持久化任务、租约及通知查询去重';
CREATE TABLE IF NOT EXISTS t_mch_applyment_outbox (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, applyment_id BIGINT NOT NULL,
 event_key VARCHAR(128) NOT NULL, state VARCHAR(32) NOT NULL DEFAULT 'PENDING',
 attempts INT NOT NULL DEFAULT 0, next_run_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_event (event_key), KEY idx_outbox (state,next_run_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='应用参数缓存广播事务消息';
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT','渠道进件','profile','/applyments','MchApplymentPage','ML',0,1,'ENT_MCH',25,'MGR',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT' AND sys_type='MGR');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_LIST','进件：列表','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_LIST' AND sys_type='MGR');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_VIEW','进件：详情','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_VIEW' AND sys_type='MGR');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_ADD','进件：新建','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_ADD' AND sys_type='MGR');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_EDIT','进件：编辑资料','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_EDIT' AND sys_type='MGR');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_SUBMIT','进件：提交开户','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_SUBMIT' AND sys_type='MGR');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_QUERY','进件：查询结果','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_QUERY' AND sys_type='MGR');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_SYNC','进件：同步支付参数','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_SYNC' AND sys_type='MGR');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_MATERIAL','进件：材料预览','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_MATERIAL' AND sys_type='MGR');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_CLOSE','进件：关闭草稿','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_CLOSE' AND sys_type='MGR');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_OPEN','进件：提交业务开通','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_OPEN' AND sys_type='MGR');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_RECOVER','进件：核验超时申请','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_RECOVER' AND sys_type='MGR');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT','渠道进件','profile','/applyments','MchApplymentPage','ML',0,1,'ENT_MCH_CENTER',25,'MCH',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT' AND sys_type='MCH');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_LIST','进件：列表','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_LIST' AND sys_type='MCH');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_VIEW','进件：详情','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_VIEW' AND sys_type='MCH');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_ADD','进件：新建','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_ADD' AND sys_type='MCH');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_EDIT','进件：编辑资料','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_EDIT' AND sys_type='MCH');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_SUBMIT','进件：提交开户','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_SUBMIT' AND sys_type='MCH');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_QUERY','进件：查询结果','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_QUERY' AND sys_type='MCH');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_SYNC','进件：同步支付参数','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_SYNC' AND sys_type='MCH');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_MATERIAL','进件：材料预览','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_MATERIAL' AND sys_type='MCH');
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) SELECT 'ENT_MCH_APPLYMENT_CLOSE','进件：关闭草稿','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW() WHERE NOT EXISTS (SELECT 1 FROM t_sys_entitlement WHERE ent_id='ENT_MCH_APPLYMENT_CLOSE' AND sys_type='MCH');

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
