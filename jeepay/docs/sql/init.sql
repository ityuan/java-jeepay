-- Jeepay 全新系统初始化：在空数据库中只执行本文件一次。
-- 包含基础功能、汇付支付、进件、实名及客诉的最终表结构与配置。
SET NAMES utf8mb4;

--   RBAC设计思路：  [用户] 1<->N [角色] 1<->N [权限]

-- 权限表
CREATE TABLE `t_sys_entitlement` (
  `ent_id` VARCHAR(64) NOT NULL COMMENT '权限ID[ENT_功能模块_子模块_操作], eg: ENT_ROLE_LIST_ADD',
  `ent_name` VARCHAR(32) NOT NULL COMMENT '权限名称',
  `menu_icon` VARCHAR(32) COMMENT '菜单图标',
  `menu_uri` VARCHAR(128) COMMENT '菜单uri/路由地址',
  `component_name` VARCHAR(32) COMMENT '组件Name（前后端分离使用）',
  `ent_type` CHAR(2) NOT NULL COMMENT '权限类型 ML-左侧显示菜单, MO-其他菜单, PB-页面/按钮',
  `quick_jump` TINYINT(6) NOT NULL DEFAULT 0 COMMENT '快速开始菜单 0-否, 1-是',
  `state` TINYINT(6) NOT NULL DEFAULT 1 COMMENT '状态 0-停用, 1-启用',
  `pid` VARCHAR(32) NOT NULL COMMENT '父ID',
  `ent_sort` INT(11) NOT NULL DEFAULT 0 COMMENT '排序字段, 规则：正序',
  `sys_type` VARCHAR(8) NOT NULL COMMENT '所属系统： MGR-运营平台, MCH-商户中心',
  `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`ent_id`, `sys_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统权限表';

-- 角色表
CREATE TABLE `t_sys_role` (
  `role_id` VARCHAR(32) NOT NULL COMMENT '角色ID, ROLE_开头',
  `role_name` VARCHAR(32) NOT NULL COMMENT '角色名称',
  `sys_type` VARCHAR(8) NOT NULL COMMENT '所属系统： MGR-运营平台, MCH-商户中心',
  `belong_info_id` VARCHAR(64) NOT NULL DEFAULT '0' COMMENT '所属商户ID / 0(平台)',
  `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统角色表';

-- 角色<->权限 关联表
CREATE TABLE `t_sys_role_ent_rela` (
  `role_id` VARCHAR(32) NOT NULL COMMENT '角色ID',
  `ent_id` VARCHAR(64) NOT NULL COMMENT '权限ID' ,
  PRIMARY KEY (`role_id`, `ent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统角色权限关联表';

-- 系统用户表
CREATE TABLE `t_sys_user` (
	`sys_user_id` BIGINT(20) NOT NULL AUTO_INCREMENT COMMENT '系统用户ID',
    `login_username` VARCHAR(32) NOT NULL COMMENT '登录用户名',
	`realname` VARCHAR(32) NOT NULL COMMENT '真实姓名',
	`telphone` VARCHAR(32) NOT NULL COMMENT '手机号',
	`sex` TINYINT(6) NOT NULL DEFAULT 0 COMMENT '性别 0-未知, 1-男, 2-女',
	`avatar_url` VARCHAR(128) COMMENT '头像地址',
    `user_no` VARCHAR(32) COMMENT '员工编号',
    `is_admin` TINYINT(6) NOT NULL DEFAULT 0 COMMENT '是否超管（超管拥有全部权限） 0-否 1-是',
    `state` TINYINT(6) NOT NULL DEFAULT 0 COMMENT '状态 0-停用 1-启用',
    `sys_type` VARCHAR(8) NOT NULL COMMENT '所属系统： MGR-运营平台, MCH-商户中心',
    `belong_info_id` VARCHAR(64) NOT NULL DEFAULT '0' COMMENT '所属商户ID / 0(平台)',
	`created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
	PRIMARY KEY (`sys_user_id`),
    UNIQUE KEY(`sys_type`,`login_username`),
    UNIQUE KEY(`sys_type`,`telphone`),
    UNIQUE KEY(`sys_type`, `user_no`)
) ENGINE=InnoDB AUTO_INCREMENT=100001 DEFAULT CHARSET=utf8mb4 COMMENT='系统用户表';

-- 系统用户认证表
CREATE TABLE `t_sys_user_auth` (
	`auth_id` BIGINT(20) NOT NULL AUTO_INCREMENT COMMENT 'ID',
	`user_id` BIGINT(20) NOT NULL COMMENT 'user_id',
	`identity_type` TINYINT(6) NOT NULL DEFAULT '0' COMMENT '登录类型  1-登录账号 2-手机号 3-邮箱  10-微信  11-QQ 12-支付宝 13-微博',
	`identifier` VARCHAR(128) NOT NULL COMMENT '认证标识 ( 用户名 | open_id )',
	`credential` VARCHAR(128) NOT NULL COMMENT '密码凭证',
	`salt` VARCHAR(128) NOT NULL COMMENT 'salt',
    `sys_type` VARCHAR(8) NOT NULL COMMENT '所属系统： MGR-运营平台, MCH-商户中心',
	PRIMARY KEY (`auth_id`)
) ENGINE=InnoDB AUTO_INCREMENT=1001 DEFAULT CHARSET=utf8mb4 COMMENT='系统用户认证表';

-- 操作员<->角色 关联表
CREATE TABLE `t_sys_user_role_rela` (
  `user_id` BIGINT(20) NOT NULL COMMENT '用户ID',
  `role_id`VARCHAR(32) NOT NULL COMMENT '角色ID',
  PRIMARY KEY (`user_id`, `role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作员<->角色 关联表';


-- 系统配置表
CREATE TABLE `t_sys_config` (
    `config_key` VARCHAR(50) NOT NULL COMMENT '配置KEY',
    `config_name` VARCHAR(50) NOT NULL COMMENT '配置名称',
    `config_desc` VARCHAR(200) NOT NULL COMMENT '描述信息',
    `group_key` VARCHAR(50) NOT NULL COMMENT '分组key',
    `group_name` VARCHAR(50) NOT NULL COMMENT '分组名称',
    `config_val` TEXT NOT NULL COMMENT '配置内容项',
    `type` VARCHAR(20) NOT NULL DEFAULT 'text' COMMENT '类型: text-输入框, textarea-多行文本, uploadImg-上传图片, switch-开关',
    `sort_num` BIGINT(20) NOT NULL DEFAULT 0 COMMENT '显示顺序',
    `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统配置表';

-- 系统操作日志表
CREATE TABLE `t_sys_log` (
  `sys_log_id` int(11) NOT NULL AUTO_INCREMENT COMMENT 'id',
  `user_id` bigint(20) DEFAULT NULL COMMENT '系统用户ID',
  `user_name` varchar(32) DEFAULT NULL COMMENT '用户姓名',
  `user_ip` varchar(128) NOT NULL DEFAULT '' COMMENT '用户IP',
  `sys_type` varchar(8) NOT NULL COMMENT '所属系统： MGR-运营平台, MCH-商户中心',
  `method_name` varchar(128) NOT NULL DEFAULT '' COMMENT '方法名',
  `method_remark` varchar(128) NOT NULL DEFAULT '' COMMENT '方法描述',
  `req_url` varchar(256) NOT NULL DEFAULT '' COMMENT '请求地址',
  `opt_req_param` TEXT DEFAULT NULL COMMENT '操作请求参数',
  `opt_res_info` TEXT DEFAULT NULL COMMENT '操作响应结果',
  `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`sys_log_id`)
) ENGINE = INNODB DEFAULT CHARSET = utf8mb4 COMMENT = '系统操作日志表';

-- 商户信息表
CREATE TABLE `t_mch_info` (
        `mch_no` VARCHAR(64) NOT NULL COMMENT '商户号',
        `mch_name` VARCHAR(64) NOT NULL COMMENT '商户名称',
        `mch_short_name` VARCHAR(32) NOT NULL COMMENT '商户简称',
        `type` TINYINT(6) NOT NULL DEFAULT 1 COMMENT '类型: 1-普通商户, 2-特约商户(服务商模式)',
        `isv_no` VARCHAR(64) COMMENT '服务商号',
        `contact_name` VARCHAR(32) COMMENT '联系人姓名',
        `contact_tel` VARCHAR(32) COMMENT '联系人手机号',
        `contact_email` VARCHAR(32) COMMENT '联系人邮箱',
        `state` TINYINT(6) NOT NULL DEFAULT 1 COMMENT '商户状态: 0-停用, 1-正常',
        `remark` VARCHAR(128) COMMENT '商户备注',
        `init_user_id` BIGINT(20) DEFAULT NULL COMMENT '初始用户ID（创建商户时，允许商户登录的用户）',
        `created_uid` BIGINT(20) COMMENT '创建者用户ID',
        `created_by` VARCHAR(64) COMMENT '创建者姓名',
        `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
        `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
        PRIMARY KEY (`mch_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商户信息表';

-- 商户应用表
CREATE TABLE `t_mch_app` (
         `app_id` varchar(64) NOT NULL COMMENT '应用ID',
         `app_name` varchar(64) NOT NULL DEFAULT '' COMMENT '应用名称',
         `mch_no` VARCHAR(64) NOT NULL COMMENT '商户号',
         `state` TINYINT(6) NOT NULL DEFAULT 1 COMMENT '应用状态: 0-停用, 1-正常',
         `app_secret` VARCHAR(128) NOT NULL COMMENT '应用私钥',
         `remark` varchar(128) DEFAULT NULL COMMENT '备注',
         `created_uid` BIGINT(20) COMMENT '创建者用户ID',
         `created_by` VARCHAR(64) COMMENT '创建者姓名',
         `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
         `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
         PRIMARY KEY (`app_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商户应用表';

-- 服务商信息表
CREATE TABLE `t_isv_info` (
        `isv_no` VARCHAR(64) NOT NULL COMMENT '服务商号',
        `isv_name` VARCHAR(64) NOT NULL COMMENT '服务商名称',
        `isv_short_name` VARCHAR(32) NOT NULL COMMENT '服务商简称',
        `contact_name` VARCHAR(32) COMMENT '联系人姓名',
        `contact_tel` VARCHAR(32) COMMENT '联系人手机号',
        `contact_email` VARCHAR(32) COMMENT '联系人邮箱',
        `state` TINYINT(6) NOT NULL DEFAULT 1 COMMENT '状态: 0-停用, 1-正常',
        `remark` VARCHAR(128) DEFAULT NULL COMMENT '备注',
        `created_uid` BIGINT(20) COMMENT '创建者用户ID',
        `created_by` VARCHAR(64) COMMENT '创建者姓名',
        `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
        `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
        PRIMARY KEY (`isv_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='服务商信息表';

-- 支付方式表  pay_way
CREATE TABLE `t_pay_way` (
        `way_code` VARCHAR(20) NOT NULL COMMENT '支付方式代码  例如： wxpay_jsapi',
        `way_name` VARCHAR(20) NOT NULL COMMENT '支付方式名称',
        `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
        `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
        PRIMARY KEY (`way_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='支付方式表';

-- 支付接口定义表
CREATE TABLE `t_pay_interface_define` (
          `if_code` VARCHAR(20) NOT NULL COMMENT '接口代码 全小写  wxpay alipay ',
          `if_name` VARCHAR(20) NOT NULL COMMENT '接口名称',
          `is_mch_mode` TINYINT(6) NOT NULL DEFAULT 1 COMMENT '是否支持普通商户模式: 0-不支持, 1-支持',
          `is_isv_mode` TINYINT(6) NOT NULL DEFAULT 1 COMMENT '是否支持服务商子商户模式: 0-不支持, 1-支持',
          `config_page_type` TINYINT(6) NOT NULL DEFAULT 1 COMMENT '支付参数配置页面类型:1-JSON渲染,2-自定义',
          `is_support_applyment` TINYINT NOT NULL DEFAULT 0 COMMENT '是否开启进件',
          `applyment_params` LONGTEXT NULL COMMENT '完整进件表单定义',
          `applyment_version` VARCHAR(64) NOT NULL DEFAULT '1.0' COMMENT '表单发布版本',
          `applyment_desc` VARCHAR(500) NULL COMMENT '进件说明',
          `is_support_complaint` TINYINT NOT NULL DEFAULT 0 COMMENT '是否开启客诉接入',
          `isv_params` VARCHAR(4096) DEFAULT NULL COMMENT 'ISV接口配置定义描述,json字符串',
          `isvsub_mch_params` VARCHAR(4096) DEFAULT NULL COMMENT '特约商户接口配置定义描述,json字符串',
          `normal_mch_params` VARCHAR(4096) DEFAULT NULL COMMENT '普通商户接口配置定义描述,json字符串',
          `way_codes` JSON NOT NULL COMMENT '支持的支付方式 ["wxpay_jsapi", "wxpay_bar"]',
          `icon` VARCHAR(256) DEFAULT NULL COMMENT '页面展示：卡片-图标',
          `bg_color` VARCHAR(20) DEFAULT NULL COMMENT '页面展示：卡片-背景色',
          `state` TINYINT(6) NOT NULL DEFAULT 1 COMMENT '状态: 0-停用, 1-启用',
          `remark` VARCHAR(128) DEFAULT NULL COMMENT '备注',
          `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
          `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
          PRIMARY KEY (`if_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='支付接口定义表';

-- 支付接口配置参数表
CREATE TABLE `t_pay_interface_config` (
          `id` BIGINT(20) NOT NULL AUTO_INCREMENT COMMENT 'ID',
          `info_type` TINYINT(6) NOT NULL COMMENT '账号类型:1-服务商 2-商户 3-商户应用',
          `info_id` VARCHAR(64) NOT NULL COMMENT '服务商号/商户号/应用ID',
          `if_code` VARCHAR(20) NOT NULL COMMENT '支付接口代码',
          `if_params` VARCHAR(4096) NOT NULL COMMENT '接口配置参数,json字符串',
          `if_rate` DECIMAL(20,6) DEFAULT NULL COMMENT '支付接口费率',
          `state` TINYINT(6) NOT NULL default 1 COMMENT '状态: 0-停用, 1-启用',
          `remark` VARCHAR(128) DEFAULT NULL COMMENT '备注',
          `created_uid` BIGINT(20) COMMENT '创建者用户ID',
          `created_by` VARCHAR(64) COMMENT '创建者姓名',
          `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
          `updated_uid` BIGINT(20) COMMENT '更新者用户ID',
          `updated_by` VARCHAR(64) COMMENT '更新者姓名',
          `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
          PRIMARY KEY (`id`),
          UNIQUE KEY `Uni_InfoType_InfoId_IfCode` (`info_type`, `info_id`, `if_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='支付接口配置参数表';


-- 商户支付通道表 (允许商户  支付方式 对应多个支付接口的配置)
CREATE TABLE `t_mch_pay_passage` (
         `id` BIGINT(20) NOT NULL AUTO_INCREMENT COMMENT 'ID',
         `mch_no` VARCHAR(64) NOT NULL COMMENT '商户号',
         `app_id` VARCHAR(64) NOT NULL COMMENT '应用ID',
         `if_code` VARCHAR(20) NOT NULL COMMENT '支付接口',
         `way_code` VARCHAR(20) NOT NULL COMMENT '支付方式',
         `rate` DECIMAL(20,6) NOT NULL COMMENT '支付方式费率',
         `risk_config` JSON DEFAULT NULL COMMENT '风控数据',
         `state` TINYINT(6) NOT NULL COMMENT '状态: 0-停用, 1-启用',
         `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
         `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
         PRIMARY KEY (`id`),
         UNIQUE KEY `Uni_AppId_WayCode` (`app_id`,`if_code`, `way_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商户支付通道表';


-- 轮询表
-- mch_no, way_code, 轮询策略。


-- 支付订单表
CREATE TABLE `t_pay_order` (
        `pay_order_id` VARCHAR(30) NOT NULL COMMENT '支付订单号',
        `mch_no` VARCHAR(64) NOT NULL COMMENT '商户号',
        `isv_no` VARCHAR(64) DEFAULT NULL COMMENT '服务商号',
        `app_id` VARCHAR(64) NOT NULL COMMENT '应用ID',
        `mch_name` VARCHAR(30) NOT NULL COMMENT '商户名称',
        `mch_type` TINYINT(6) NOT NULL COMMENT '类型: 1-普通商户, 2-特约商户(服务商模式)',
        `mch_order_no` VARCHAR(64) NOT NULL COMMENT '商户订单号',
        `if_code` VARCHAR(20) COMMENT '支付接口代码',
        `way_code` VARCHAR(20) NOT NULL COMMENT '支付方式代码',
        `amount` BIGINT(20) NOT NULL COMMENT '支付金额,单位分',
        `mch_fee_rate` decimal(20,6) NOT NULL COMMENT '商户手续费费率快照',
        `mch_fee_amount` BIGINT(20) NOT NULL COMMENT '商户手续费,单位分',
        `currency` VARCHAR(3) NOT NULL DEFAULT 'cny' COMMENT '三位货币代码,人民币:cny',
        `state` TINYINT(6) NOT NULL DEFAULT '0' COMMENT '支付状态: 0-订单生成, 1-支付中, 2-支付成功, 3-支付失败, 4-已撤销, 5-已退款, 6-订单关闭',
        `notify_state` TINYINT(6) NOT NULL DEFAULT '0' COMMENT '向下游回调状态, 0-未发送,  1-已发送',
        `client_ip` VARCHAR(32) DEFAULT NULL COMMENT '客户端IP',
        `subject` VARCHAR(64) NOT NULL COMMENT '商品标题',
        `body` VARCHAR(256) NOT NULL COMMENT '商品描述信息',
        `channel_extra` VARCHAR(512) DEFAULT NULL COMMENT '特定渠道发起额外参数',
        `channel_user` VARCHAR(64) DEFAULT NULL COMMENT '渠道用户标识,如微信openId,支付宝账号',
        `channel_order_no` VARCHAR(64) DEFAULT NULL COMMENT '渠道订单号',
        `refund_state` TINYINT(6) NOT NULL DEFAULT '0' COMMENT '退款状态: 0-未发生实际退款, 1-部分退款, 2-全额退款',
        `refund_times` INT NOT NULL DEFAULT 0 COMMENT '退款次数',
        `refund_amount` BIGINT(20) NOT NULL DEFAULT 0 COMMENT '退款总金额,单位分',
        `division_mode` TINYINT(6) DEFAULT 0 COMMENT '订单分账模式：0-该笔订单不允许分账, 1-支付成功按配置自动完成分账, 2-商户手动分账(解冻商户金额)',
        `division_state` TINYINT(6) DEFAULT 0 COMMENT '订单分账状态：0-未发生分账, 1-等待分账任务处理, 2-分账处理中, 3-分账任务已结束(不体现状态)',
        `division_last_time` DATETIME COMMENT '最新分账时间',
        `err_code` VARCHAR(128) DEFAULT NULL COMMENT '渠道支付错误码',
        `err_msg` VARCHAR(256) DEFAULT NULL COMMENT '渠道支付错误描述',
        `ext_param` VARCHAR(2048) DEFAULT NULL COMMENT '商户扩展参数',
        `notify_url` VARCHAR(128) NOT NULL default '' COMMENT '异步通知地址',
        `return_url` VARCHAR(128) DEFAULT '' COMMENT '页面跳转地址',
        `expired_time` DATETIME DEFAULT NULL COMMENT '订单失效时间',
        `success_time` DATETIME DEFAULT NULL COMMENT '订单支付成功时间',
        `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
        `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
        PRIMARY KEY (`pay_order_id`),
        UNIQUE KEY `Uni_MchNo_MchOrderNo` (`mch_no`, `mch_order_no`),
        INDEX(`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='支付订单表';


-- 商户通知记录表
CREATE TABLE `t_mch_notify_record` (
        `notify_id` BIGINT(20) NOT NULL AUTO_INCREMENT COMMENT '商户通知记录ID',
        `order_id` VARCHAR(64) NOT NULL COMMENT '订单ID',
        `order_type` TINYINT(6) NOT NULL COMMENT '订单类型:1-支付,2-退款',
        `mch_order_no` VARCHAR(64) NOT NULL COMMENT '商户订单号',
        `mch_no` VARCHAR(64) NOT NULL COMMENT '商户号',
        `isv_no` VARCHAR(64) COMMENT '服务商号',
        `app_id` VARCHAR(64) NOT NULL COMMENT '应用ID',
        `notify_url` TEXT NOT NULL COMMENT '通知地址',
        `res_result` TEXT DEFAULT NULL COMMENT '通知响应结果',
        `notify_count` INT(11) NOT NULL DEFAULT '0' COMMENT '通知次数',
        `notify_count_limit` INT(11) NOT NULL DEFAULT '6' COMMENT '最大通知次数, 默认6次',
        `state` TINYINT(6) NOT NULL DEFAULT '1' COMMENT '通知状态,1-通知中,2-通知成功,3-通知失败',
        `last_notify_time` DATETIME DEFAULT NULL COMMENT '最后一次通知时间',
        `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
        `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
        PRIMARY KEY (`notify_id`),
        UNIQUE KEY `Uni_OrderId_Type` (`order_id`, `order_type`)
) ENGINE=InnoDB AUTO_INCREMENT=1001 DEFAULT CHARSET=utf8mb4 COMMENT='商户通知记录表';


-- 订单接口数据快照（加密存储）
CREATE TABLE `t_order_snapshot` (
        `order_id` VARCHAR(64) NOT NULL COMMENT '订单ID',
        `order_type` TINYINT(6) NOT NULL COMMENT '订单类型: 1-支付, 2-退款',
        `mch_req_data` TEXT DEFAULT NULL COMMENT '下游请求数据',
        `mch_req_time` DATETIME DEFAULT NULL COMMENT '下游请求时间',
        `mch_resp_data` TEXT DEFAULT NULL COMMENT '向下游响应数据',
        `mch_resp_time` DATETIME DEFAULT NULL COMMENT '向下游响应时间',
        `channel_req_data` TEXT DEFAULT NULL COMMENT '向上游请求数据',
        `channel_req_time` DATETIME DEFAULT NULL COMMENT '向上游请求时间',
        `channel_resp_data` TEXT DEFAULT NULL COMMENT '上游响应数据',
        `channel_resp_time` DATETIME DEFAULT NULL COMMENT '上游响应时间',
        `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
        `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
        PRIMARY KEY (`order_id`, `order_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单接口数据快照';


-- 退款订单表
CREATE TABLE `t_refund_order` (
          `refund_order_id` VARCHAR(30) NOT NULL COMMENT '退款订单号（支付系统生成订单号）',
          `pay_order_id` VARCHAR(30) NOT NULL COMMENT '支付订单号（与t_pay_order对应）',
          `channel_pay_order_no` VARCHAR(64) DEFAULT NULL COMMENT '渠道支付单号（与t_pay_order channel_order_no对应）',
          `mch_no` VARCHAR(64) NOT NULL COMMENT '商户号',
          `isv_no` VARCHAR(64) COMMENT '服务商号',
          `app_id` VARCHAR(64) NOT NULL COMMENT '应用ID',
          `mch_name` VARCHAR(30) NOT NULL COMMENT '商户名称',
          `mch_type` TINYINT(6) NOT NULL COMMENT '类型: 1-普通商户, 2-特约商户(服务商模式)',
          `mch_refund_no` VARCHAR(64) NOT NULL COMMENT '商户退款单号（商户系统的订单号）',
          `way_code` VARCHAR(20) NOT NULL COMMENT '支付方式代码',
          `if_code` VARCHAR(20) NOT NULL COMMENT '支付接口代码',
          `pay_amount` BIGINT(20) NOT NULL COMMENT '支付金额,单位分',
          `refund_amount` BIGINT(20) NOT NULL COMMENT '退款金额,单位分',
          `currency` VARCHAR(3) NOT NULL DEFAULT 'cny' COMMENT '三位货币代码,人民币:cny',
          `state` TINYINT(6) NOT NULL DEFAULT '0' COMMENT '退款状态:0-订单生成,1-退款中,2-退款成功,3-退款失败,4-退款任务关闭',
          `client_ip` VARCHAR(32) DEFAULT NULL COMMENT '客户端IP',
          `refund_reason` VARCHAR(256) NOT NULL COMMENT '退款原因',
          `channel_order_no` VARCHAR(128) DEFAULT NULL COMMENT '渠道订单号',
          `err_code` VARCHAR(128) DEFAULT NULL COMMENT '渠道错误码',
          `err_msg` VARCHAR(2048) DEFAULT NULL COMMENT '渠道错误描述',
          `channel_extra` VARCHAR(512) DEFAULT NULL COMMENT '特定渠道发起时额外参数',
          `notify_url` VARCHAR(128) DEFAULT NULL COMMENT '通知地址',
          `ext_param` VARCHAR(2048) DEFAULT NULL COMMENT '商户扩展参数',
          `success_time` DATETIME DEFAULT NULL COMMENT '订单退款成功时间',
          `expired_time` DATETIME DEFAULT NULL COMMENT '退款失效时间（失效后系统更改为退款任务关闭状态）',
          `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
          `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
          PRIMARY KEY (`refund_order_id`),
          UNIQUE KEY `Uni_MchNo_MchRefundNo` (`mch_no`, `mch_refund_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='退款订单表';


-- 转账订单表
CREATE TABLE `t_transfer_order` (
           `transfer_id` VARCHAR(32) NOT NULL COMMENT '转账订单号',
           `mch_no` VARCHAR(64) NOT NULL COMMENT '商户号',
           `isv_no` VARCHAR(64) COMMENT '服务商号',
           `app_id` VARCHAR(64) NOT NULL COMMENT '应用ID',
           `mch_name` VARCHAR(30) NOT NULL COMMENT '商户名称',
           `mch_type` TINYINT(6) NOT NULL COMMENT '类型: 1-普通商户, 2-特约商户(服务商模式)',
           `mch_order_no` VARCHAR(64) NOT NULL COMMENT '商户订单号',
           `if_code` VARCHAR(20)  NOT NULL COMMENT '支付接口代码',
           `entry_type` VARCHAR(20) NOT NULL COMMENT '入账方式： WX_CASH-微信零钱; ALIPAY_CASH-支付宝转账; BANK_CARD-银行卡',
           `amount` BIGINT(20) NOT NULL COMMENT '转账金额,单位分',
           `currency` VARCHAR(3) NOT NULL DEFAULT 'cny' COMMENT '三位货币代码,人民币:cny',
           `account_no` VARCHAR(64) NOT NULL COMMENT '收款账号',
           `account_name` VARCHAR(64) COMMENT '收款人姓名',
           `bank_name` VARCHAR(32) COMMENT '收款人开户行名称',
           `transfer_desc` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '转账备注信息',
           `client_ip` VARCHAR(32) DEFAULT NULL COMMENT '客户端IP',
           `state` TINYINT(6) NOT NULL DEFAULT '0' COMMENT '支付状态: 0-订单生成, 1-转账中, 2-转账成功, 3-转账失败, 4-订单关闭',
           `channel_extra` VARCHAR(512) DEFAULT NULL COMMENT '特定渠道发起额外参数',
           `channel_order_no` VARCHAR(64) DEFAULT NULL COMMENT '渠道订单号',
           `channel_res_data` TEXT DEFAULT NULL COMMENT '渠道响应数据（如微信确认数据包）',
           `err_code` VARCHAR(128) DEFAULT NULL COMMENT '渠道支付错误码',
           `err_msg` VARCHAR(256) DEFAULT NULL COMMENT '渠道支付错误描述',
           `ext_param` VARCHAR(128) DEFAULT NULL COMMENT '商户扩展参数',
           `notify_url` VARCHAR(128) NOT NULL default '' COMMENT '异步通知地址',
           `success_time` DATETIME DEFAULT NULL COMMENT '转账成功时间',
           `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
           `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
           PRIMARY KEY (`transfer_id`),
           UNIQUE KEY `Uni_MchNo_MchOrderNo` (`mch_no`, `mch_order_no`),
           INDEX(`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='转账订单表';

-- 商户分账接收者账号组
CREATE TABLE `t_mch_division_receiver_group` (
           `receiver_group_id` BIGINT(20) NOT NULL AUTO_INCREMENT COMMENT '组ID',
           `receiver_group_name` VARCHAR(64) NOT NULL COMMENT '组名称',
           `mch_no` VARCHAR(64) NOT NULL COMMENT '商户号',
           `auto_division_flag` TINYINT(6) NOT NULL DEFAULT 0 COMMENT '自动分账组（当订单分账模式为自动分账，改组将完成分账逻辑） 0-否 1-是',
           `created_uid` BIGINT(20) NOT NULL COMMENT '创建者用户ID',
           `created_by` VARCHAR(64) NOT NULL COMMENT '创建者姓名',
           `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
           `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
           PRIMARY KEY (`receiver_group_id`)
) ENGINE=InnoDB AUTO_INCREMENT=100001 DEFAULT CHARSET=utf8mb4 COMMENT='分账账号组';

-- 商户分账接收者账号绑定关系表
CREATE TABLE `t_mch_division_receiver` (
          `receiver_id` BIGINT(20) NOT NULL AUTO_INCREMENT COMMENT '分账接收者ID',
          `receiver_alias` VARCHAR(64) NOT NULL COMMENT '接收者账号别名',
          `receiver_group_id` BIGINT(20) COMMENT '组ID（便于商户接口使用）',
          `receiver_group_name` VARCHAR(64) COMMENT '组名称',
          `mch_no` VARCHAR(64) NOT NULL COMMENT '商户号',
          `isv_no` VARCHAR(64) COMMENT '服务商号',
          `app_id` VARCHAR(64) NOT NULL COMMENT '应用ID',
          `if_code` VARCHAR(20) NOT NULL COMMENT '支付接口代码',
          `acc_type` TINYINT(6) NOT NULL COMMENT '分账接收账号类型: 0-个人(对私) 1-商户(对公)',
          `acc_no` VARCHAR(50) NOT NULL COMMENT '分账接收账号',
          `acc_name` VARCHAR(30) NOT NULL DEFAULT '' COMMENT '分账接收账号名称',
          `relation_type` VARCHAR(30) NOT NULL COMMENT '分账关系类型（参考微信）， 如： SERVICE_PROVIDER 服务商等',
          `relation_type_name` VARCHAR(30) NOT NULL COMMENT '当选择自定义时，需要录入该字段。 否则为对应的名称',
          `division_profit` DECIMAL(20,6) COMMENT '分账比例',
          `state` TINYINT(6) NOT NULL COMMENT '分账状态（本系统状态，并不调用上游关联关系）: 1-正常分账, 0-暂停分账',
          `channel_bind_result` TEXT COMMENT '上游绑定返回信息，一般用作查询账号异常时的记录',
          `channel_ext_info` TEXT COMMENT '渠道特殊信息',
          `bind_success_time` DATETIME DEFAULT NULL COMMENT '绑定成功时间',
          `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
          `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
          PRIMARY KEY (`receiver_id`)
) ENGINE=InnoDB AUTO_INCREMENT=800001 DEFAULT CHARSET=utf8mb4 COMMENT='商户分账接收者账号绑定关系表';

-- 分账记录表
CREATE TABLE `t_pay_order_division_record` (
          `record_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '分账记录ID',
          `mch_no` VARCHAR(64) NOT NULL COMMENT '商户号',
          `isv_no` VARCHAR(64) COMMENT '服务商号',
          `app_id` VARCHAR(64) NOT NULL COMMENT '应用ID',
          `mch_name` VARCHAR(30) NOT NULL COMMENT '商户名称',
          `mch_type` TINYINT(6) NOT NULL COMMENT '类型: 1-普通商户, 2-特约商户(服务商模式)',
          `if_code` VARCHAR(20)  NOT NULL COMMENT '支付接口代码',
          `pay_order_id` VARCHAR(30) NOT NULL COMMENT '系统支付订单号',
          `pay_order_channel_order_no` VARCHAR(64) COMMENT '支付订单渠道支付订单号',
          `pay_order_amount` BIGINT(20) NOT NULL COMMENT '订单金额,单位分',
          `pay_order_division_amount` BIGINT(20) NOT NULL COMMENT '订单实际分账金额, 单位：分（订单金额 - 商户手续费 - 已退款金额）',
          `batch_order_id` VARCHAR(30) NOT NULL COMMENT '系统分账批次号',
          `channel_batch_order_id` VARCHAR(64) COMMENT '上游分账批次号',
          `state` TINYINT(6) NOT NULL COMMENT '状态: 0-待分账 1-分账成功（明确成功）, 2-分账失败（明确失败）, 3-分账已受理（上游受理）',
          `channel_resp_result` TEXT COMMENT '上游返回数据包',
          `receiver_id` BIGINT(20) NOT NULL COMMENT '账号快照》 分账接收者ID',
          `receiver_group_id` BIGINT(20) COMMENT '账号快照》 组ID（便于商户接口使用）',
          `receiver_alias` VARCHAR(64) COMMENT '接收者账号别名',
          `acc_type` TINYINT(6) NOT NULL COMMENT '账号快照》 分账接收账号类型: 0-个人 1-商户',
          `acc_no` VARCHAR(50) NOT NULL COMMENT '账号快照》 分账接收账号',
          `acc_name` VARCHAR(30) NOT NULL DEFAULT '' COMMENT '账号快照》 分账接收账号名称',
          `relation_type` VARCHAR(30) NOT NULL COMMENT '账号快照》 分账关系类型（参考微信）， 如： SERVICE_PROVIDER 服务商等',
          `relation_type_name` VARCHAR(30) NOT NULL COMMENT '账号快照》 当选择自定义时，需要录入该字段。 否则为对应的名称',
          `division_profit` DECIMAL(20,6) NOT NULL COMMENT '账号快照》 配置的实际分账比例',
          `cal_division_amount` BIGINT(20) NOT NULL COMMENT '计算该接收方的分账金额,单位分',
          `created_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
          `updated_at` TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
          PRIMARY KEY (`record_id`)
) ENGINE=InnoDB AUTO_INCREMENT=1001 DEFAULT CHARSET=utf8mb4 COMMENT='分账记录表';



#####  ↑↑↑↑↑↑↑↑↑↑  表结构DDL  ↑↑↑↑↑↑↑↑↑↑  #####

#####  ↓↓↓↓↓↓↓↓↓↓  初始化DML  ↓↓↓↓↓↓↓↓↓↓  #####

-- 权限表数据 （ 不包含根目录 ）
insert into t_sys_entitlement values('ENT_COMMONS', '系统通用菜单', 'no-icon', '', 'RouteView', 'MO', 0, 1,  'ROOT', '-1', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_C_USERINFO', '个人中心', 'no-icon', '/current/userinfo', 'CurrentUserInfo', 'MO', 0, 1,  'ENT_COMMONS', '-1', 'MGR', now(), now());

insert into t_sys_entitlement values('ENT_C_MAIN', '主页', 'home', '/main', 'MainPage', 'ML', 0, 1,  'ROOT', '1', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_C_MAIN_PAY_AMOUNT_WEEK', '主页周支付统计', 'no-icon', '', '', 'PB', 0, 1,  'ENT_C_MAIN', '0', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_C_MAIN_NUMBER_COUNT', '主页数量总统计', 'no-icon', '', '', 'PB', 0, 1,  'ENT_C_MAIN', '0', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_C_MAIN_PAY_COUNT', '主页交易统计', 'no-icon', '', '', 'PB', 0, 1,  'ENT_C_MAIN', '0', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_C_MAIN_PAY_TYPE_COUNT', '主页交易方式统计', 'no-icon', '', '', 'PB', 0, 1,  'ENT_C_MAIN', '0', 'MGR', now(), now());

-- 商户管理
insert into t_sys_entitlement values('ENT_MCH', '商户管理', 'shop', '', 'RouteView', 'ML', 0, 1,  'ROOT', '30', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_MCH_INFO', '商户列表', 'profile', '/mch', 'MchListPage', 'ML', 0, 1,  'ENT_MCH', '10', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_LIST', '页面：商户列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_INFO', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_INFO_ADD', '按钮：新增', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_INFO', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_INFO_EDIT', '按钮：编辑', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_INFO', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_INFO_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_INFO', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_INFO_DEL', '按钮：删除', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_INFO', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_APP_CONFIG', '应用配置', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_INFO', '0', 'MGR', now(), now());

    -- 应用管理
    insert into t_sys_entitlement values('ENT_MCH_APP', '应用列表', 'appstore', '/apps', 'MchAppPage', 'ML', 0, 1,  'ENT_MCH', '20', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_APP_LIST', '页面：应用列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_APP_ADD', '按钮：新增', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_APP_EDIT', '按钮：编辑', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_APP_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_APP_DEL', '按钮：删除', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_CONFIG_LIST', '应用支付参数配置列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_CONFIG_ADD', '应用支付参数配置', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_PAY_CONFIG_LIST', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_CONFIG_VIEW', '应用支付参数配置详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_PAY_CONFIG_LIST', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_PASSAGE_LIST', '应用支付通道配置列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_PASSAGE_CONFIG', '应用支付通道配置入口', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_PAY_PASSAGE_LIST', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_PASSAGE_ADD', '应用支付通道配置保存', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_PAY_PASSAGE_LIST', '0', 'MGR', now(), now());

-- 服务商管理
insert into t_sys_entitlement values('ENT_ISV', '服务商管理', 'block', '', 'RouteView', 'ML', 0, 1,  'ROOT', '40', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_ISV_INFO', '服务商列表', 'profile', '/isv', 'IsvListPage', 'ML', 0, 1,  'ENT_ISV', '10', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_ISV_LIST', '页面：服务商列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_ISV_INFO', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_ISV_INFO_ADD', '按钮：新增', 'no-icon', '', '', 'PB', 0, 1,  'ENT_ISV_INFO', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_ISV_INFO_EDIT', '按钮：编辑', 'no-icon', '', '', 'PB', 0, 1,  'ENT_ISV_INFO', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_ISV_INFO_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_ISV_INFO', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_ISV_INFO_DEL', '按钮：删除', 'no-icon', '', '', 'PB', 0, 1,  'ENT_ISV_INFO', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_ISV_PAY_CONFIG_LIST', '服务商支付参数配置列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_ISV_INFO', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_ISV_PAY_CONFIG_ADD', '服务商支付参数配置', 'no-icon', '', '', 'PB', 0, 1,  'ENT_ISV_PAY_CONFIG_LIST', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_ISV_PAY_CONFIG_VIEW', '服务商支付参数配置详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_ISV_PAY_CONFIG_LIST', '0', 'MGR', now(), now());

-- 订单管理
insert into t_sys_entitlement values('ENT_ORDER', '订单管理', 'transaction', '', 'RouteView', 'ML', 0, 1,  'ROOT', '50', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_PAY_ORDER', '支付订单', 'account-book', '/pay', 'PayOrderListPage', 'ML', 0, 1,  'ENT_ORDER', '10', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_ORDER_LIST', '页面：订单列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PAY_ORDER', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PAY_ORDER_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PAY_ORDER', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PAY_ORDER_REFUND', '按钮：订单退款', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PAY_ORDER', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PAY_ORDER_SEARCH_PAY_WAY', '筛选项：支付方式', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PAY_ORDER', '0', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_REFUND_ORDER', '退款订单', 'exception', '/refund', 'RefundOrderListPage', 'ML', 0, 1,  'ENT_ORDER', '20', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_REFUND_LIST', '页面：退款订单列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_REFUND_ORDER', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_REFUND_ORDER_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_REFUND_ORDER', '0', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_TRANSFER_ORDER', '转账订单', 'property-safety', '/transfer', 'TransferOrderListPage', 'ML', 0, 1,  'ENT_ORDER', '25', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_TRANSFER_ORDER_LIST', '页面：转账订单列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_TRANSFER_ORDER', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_TRANSFER_ORDER_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_TRANSFER_ORDER', '0', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_MCH_NOTIFY', '商户通知', 'notification', '/notify', 'MchNotifyListPage', 'ML', 0, 1,  'ENT_ORDER', '30', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_NOTIFY_LIST', '页面：商户通知列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_NOTIFY', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_NOTIFY_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_NOTIFY', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_NOTIFY_RESEND', '按钮：重发通知', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_NOTIFY', '0', 'MGR', now(), now());

-- 支付配置菜单
insert into t_sys_entitlement values('ENT_PC', '支付配置', 'file-done', '', 'RouteView', 'ML', 0, 1,  'ROOT', '60', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_PC_IF_DEFINE', '支付接口', 'interaction', '/ifdefines', 'IfDefinePage', 'ML', 0, 1,  'ENT_PC', '10', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PC_IF_DEFINE_LIST', '页面：支付接口定义列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PC_IF_DEFINE', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PC_IF_DEFINE_SEARCH', '页面：搜索', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PC_IF_DEFINE', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PC_IF_DEFINE_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PC_IF_DEFINE', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PC_IF_DEFINE_ADD', '按钮：新增', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PC_IF_DEFINE', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PC_IF_DEFINE_EDIT', '按钮：修改', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PC_IF_DEFINE', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PC_IF_DEFINE_DEL', '按钮：删除', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PC_IF_DEFINE', '0', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_PC_WAY', '支付方式', 'appstore', '/payways', 'PayWayPage', 'ML', 0, 1,  'ENT_PC', '20', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PC_WAY_LIST', '页面：支付方式列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PC_WAY', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PC_WAY_SEARCH', '页面：搜索', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PC_WAY', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PC_WAY_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PC_WAY', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PC_WAY_ADD', '按钮：新增', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PC_WAY', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PC_WAY_EDIT', '按钮：修改', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PC_WAY', '0', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_PC_WAY_DEL', '按钮：删除', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PC_WAY', '0', 'MGR', now(), now());

-- 系统管理
insert into t_sys_entitlement values('ENT_SYS_CONFIG', '系统管理', 'setting', '', 'RouteView', 'ML', 0, 1,  'ROOT', '200', 'MGR', now(), now());
    insert into t_sys_entitlement values('ENT_UR', '用户角色管理', 'team', '', 'RouteView', 'ML', 0, 1,  'ENT_SYS_CONFIG', '10', 'MGR', now(), now());
        insert into t_sys_entitlement values('ENT_UR_USER', '操作员管理', 'contacts', '/users', 'SysUserPage', 'ML', 0, 1,  'ENT_UR', '10', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_LIST', '页面：操作员列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_SEARCH', '按钮：搜索', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_ADD', '按钮：添加操作员', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_VIEW', '按钮： 详情', '', 'no-icon', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_EDIT', '按钮： 修改基本信息', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_DELETE', '按钮： 删除操作员', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_UPD_ROLE', '按钮： 角色分配', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MGR', now(), now());

        insert into t_sys_entitlement values('ENT_UR_ROLE', '角色管理', 'user', '/roles', 'RolePage', 'ML', 0, 1,  'ENT_UR', '20', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_LIST', '页面：角色列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_SEARCH', '页面：搜索', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_ADD', '按钮：添加角色', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_DIST', '按钮： 分配权限', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_EDIT', '按钮： 修改基本信息', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_DEL', '按钮： 删除', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE', '0', 'MGR', now(), now());

        insert into t_sys_entitlement values('ENT_UR_ROLE_ENT', '权限管理', 'apartment', '/ents', 'EntPage', 'ML', 0, 1,  'ENT_UR', '30', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_ENT_LIST', '页面： 权限列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE_ENT', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_ENT_EDIT', '按钮： 权限变更', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE_ENT', '0', 'MGR', now(), now());

    insert into t_sys_entitlement values('ENT_SYS_CONFIG_INFO', '系统配置', 'setting', '/config', 'SysConfigPage', 'ML', 0, 1,  'ENT_SYS_CONFIG', '15', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_SYS_CONFIG_EDIT', '按钮： 修改', 'no-icon', '', '', 'PB', 0, 1,  'ENT_SYS_CONFIG_INFO', '0', 'MGR', now(), now());

    insert into t_sys_entitlement values('ENT_SYS_LOG', '系统日志', 'file-text', '/log', 'SysLogPage', 'ML', 0, 1,  'ENT_SYS_CONFIG', '20', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_LOG_LIST', '页面：系统日志列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_SYS_LOG', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_SYS_LOG_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_SYS_LOG', '0', 'MGR', now(), now());
            insert into t_sys_entitlement values('ENT_SYS_LOG_DEL', '按钮：删除', 'no-icon', '', '', 'PB', 0, 1,  'ENT_SYS_LOG', '0', 'MGR', now(), now());


-- 【商户系统】 主页
insert into t_sys_entitlement values('ENT_COMMONS', '系统通用菜单', 'no-icon', '', 'RouteView', 'MO', 0, 1,  'ROOT', '-1', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_C_USERINFO', '个人中心', 'no-icon', '/current/userinfo', 'CurrentUserInfo', 'MO', 0, 1,  'ENT_COMMONS', '-1', 'MCH', now(), now());

insert into t_sys_entitlement values('ENT_MCH_MAIN', '主页', 'home', '/main', 'MainPage', 'ML', 0, 1,  'ROOT', '1', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_MCH_MAIN_PAY_AMOUNT_WEEK', '主页周支付统计', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_MAIN', '0', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_MCH_MAIN_NUMBER_COUNT', '主页数量总统计', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_MAIN', '0', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_MCH_MAIN_PAY_COUNT', '主页交易统计', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_MAIN', '0', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_MCH_MAIN_PAY_TYPE_COUNT', '主页交易方式统计', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_MAIN', '0', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_MCH_MAIN_USER_INFO', '主页用户信息', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_MAIN', '0', 'MCH', now(), now());

-- 【商户系统】 商户中心
insert into t_sys_entitlement values('ENT_MCH_CENTER', '商户中心', 'team', '', 'RouteView', 'ML', 0, 1, 'ROOT', '10', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_MCH_APP', '应用管理', 'appstore', '/apps', 'MchAppPage', 'ML', 0, 1,  'ENT_MCH_CENTER', '10', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_APP_LIST', '页面：应用列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_APP_ADD', '按钮：新增', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_APP_EDIT', '按钮：编辑', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_APP_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_APP_DEL', '按钮：删除', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_CONFIG_LIST', '应用支付参数配置列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_CONFIG_ADD', '应用支付参数配置', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_PAY_CONFIG_LIST', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_CONFIG_VIEW', '应用支付参数配置详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_PAY_CONFIG_LIST', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_PASSAGE_LIST', '应用支付通道配置列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_APP', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_PASSAGE_CONFIG', '应用支付通道配置入口', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_PAY_PASSAGE_LIST', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_PASSAGE_ADD', '应用支付通道配置保存', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_PAY_PASSAGE_LIST', '0', 'MCH', now(), now());

    insert into t_sys_entitlement values('ENT_MCH_PAY_TEST', '支付测试', 'transaction', '/paytest', 'PayTestPage', 'ML', 0, 1,  'ENT_MCH_CENTER', '20', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_TEST_PAYWAY_LIST', '页面：获取全部支付方式', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_PAY_TEST', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_PAY_TEST_DO', '按钮：支付测试', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_PAY_TEST', '0', 'MCH', now(), now());

    insert into t_sys_entitlement values('ENT_MCH_TRANSFER', '转账', 'property-safety', '/doTransfer', 'MchTransferPage', 'ML', 0, 1,  'ENT_MCH_CENTER', '30', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_TRANSFER_IF_CODE_LIST', '页面：获取全部代付通道', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_TRANSFER', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_TRANSFER_CHANNEL_USER', '按钮：获取渠道用户', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_TRANSFER', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_MCH_TRANSFER_DO', '按钮：发起转账', 'no-icon', '', '', 'PB', 0, 1,  'ENT_MCH_TRANSFER', '0', 'MCH', now(), now());

-- 【商户系统】 订单管理
insert into t_sys_entitlement values('ENT_ORDER', '订单中心', 'transaction', '', 'RouteView', 'ML', 0, 1,  'ROOT', '20', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_PAY_ORDER', '订单管理', 'account-book', '/pay', 'PayOrderListPage', 'ML', 0, 1,  'ENT_ORDER', '10', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_ORDER_LIST', '页面：订单列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PAY_ORDER', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_PAY_ORDER_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PAY_ORDER', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_PAY_ORDER_SEARCH_PAY_WAY', '筛选项：支付方式', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PAY_ORDER', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_PAY_ORDER_REFUND', '按钮：订单退款', 'no-icon', '', '', 'PB', 0, 1,  'ENT_PAY_ORDER', '0', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_REFUND_ORDER', '退款记录', 'exception', '/refund', 'RefundOrderListPage', 'ML', 0, 1,  'ENT_ORDER', '20', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_REFUND_LIST', '页面：退款订单列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_REFUND_ORDER', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_REFUND_ORDER_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_REFUND_ORDER', '0', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_TRANSFER_ORDER', '转账订单', 'property-safety', '/transfer', 'TransferOrderListPage', 'ML', 0, 1,  'ENT_ORDER', '30', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_TRANSFER_ORDER_LIST', '页面：转账订单列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_TRANSFER_ORDER', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_TRANSFER_ORDER_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_TRANSFER_ORDER', '0', 'MCH', now(), now());

-- 【商户系统】 分账管理
insert into t_sys_entitlement values('ENT_DIVISION', '分账管理', 'apartment', '', 'RouteView', 'ML', 0, 1,  'ROOT', '30', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_DIVISION_RECEIVER_GROUP', '账号组管理', 'team', '/divisionReceiverGroup', 'DivisionReceiverGroupPage', 'ML', 0, 1,  'ENT_DIVISION', '10', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECEIVER_GROUP_LIST', '页面：数据列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECEIVER_GROUP', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECEIVER_GROUP_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECEIVER_GROUP', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECEIVER_GROUP_ADD', '按钮：新增', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECEIVER_GROUP', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECEIVER_GROUP_EDIT', '按钮：修改', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECEIVER_GROUP', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECEIVER_GROUP_DELETE', '按钮：删除', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECEIVER_GROUP', '0', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_DIVISION_RECEIVER', '收款账号管理', 'trademark', '/divisionReceiver', 'DivisionReceiverPage', 'ML', 0, 1,  'ENT_DIVISION', '20', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECEIVER_LIST', '页面：数据列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECEIVER', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECEIVER_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECEIVER', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECEIVER_ADD', '按钮：新增收款账号', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECEIVER', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECEIVER_DELETE', '按钮：删除收款账号', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECEIVER', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECEIVER_EDIT', '按钮：修改账号信息', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECEIVER', '0', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_DIVISION_RECORD', '分账记录', 'unordered-list', '/divisionRecord', 'DivisionRecordPage', 'ML', 0, 1,  'ENT_DIVISION', '30', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECORD_LIST', '页面：数据列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECORD', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECORD_VIEW', '按钮：详情', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECORD', '0', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_DIVISION_RECORD_RESEND', '按钮：重试', 'no-icon', '', '', 'PB', 0, 1,  'ENT_DIVISION_RECORD', '0', 'MCH', now(), now());


-- 【商户系统】 系统管理
insert into t_sys_entitlement values('ENT_SYS_CONFIG', '系统管理', 'setting', '', 'RouteView', 'ML', 0, 1,  'ROOT', '200', 'MCH', now(), now());
    insert into t_sys_entitlement values('ENT_UR', '用户角色管理', 'team', '', 'RouteView', 'ML', 0, 1,  'ENT_SYS_CONFIG', '10', 'MCH', now(), now());
        insert into t_sys_entitlement values('ENT_UR_USER', '操作员管理', 'contacts', '/users', 'SysUserPage', 'ML', 0, 1,  'ENT_UR', '10', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_LIST', '页面：操作员列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_SEARCH', '按钮：搜索', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_ADD', '按钮：添加操作员', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_VIEW', '按钮： 详情', '', 'no-icon', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_EDIT', '按钮： 修改基本信息', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_DELETE', '按钮： 删除操作员', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_USER_UPD_ROLE', '按钮： 角色分配', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_USER', '0', 'MCH', now(), now());

        insert into t_sys_entitlement values('ENT_UR_ROLE', '角色管理', 'user', '/roles', 'RolePage', 'ML', 0, 1,  'ENT_UR', '20', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_LIST', '页面：角色列表', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE', '0', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_SEARCH', '页面：搜索', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE', '0', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_ADD', '按钮：添加角色', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE', '0', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_DIST', '按钮： 分配权限', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE', '0', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_EDIT', '按钮： 修改名称', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE', '0', 'MCH', now(), now());
            insert into t_sys_entitlement values('ENT_UR_ROLE_DEL', '按钮： 删除', 'no-icon', '', '', 'PB', 0, 1,  'ENT_UR_ROLE', '0', 'MCH', now(), now());

-- 默认角色
insert into t_sys_role values ('ROLE_ADMIN', '系统管理员', 'MGR', '0', '2021-05-01');
insert into t_sys_role values ('ROLE_OP', '普通操作员', 'MGR', '0', '2021-05-01');
-- 角色权限关联， [超管]用户 拥有所有权限
-- insert into t_sys_role_ent_rela select '801', ent_id from t_sys_entitlement;

-- 超管用户： jeepay / jeepay123
insert into t_sys_user values (801, 'jeepay', '超管', '13000000001', '1', 'https://jeequan.oss-cn-beijing.aliyuncs.com/jeepay/img/defava_m.png', 'D0001', 1, 1, 'MGR', '0', '2020-06-13', '2020-06-13');
insert into t_sys_user_auth values (801, '801', '1', 'jeepay', '$2a$10$WKuPJKE1XhX15ibqDM745eOCaZZVUiRitUjEyX6zVNd9k.cQXfzGa', 'testkey', 'MGR');

-- insert into t_sys_user_role_rela values (801, 801);

INSERT INTO `t_sys_config` VALUES ('mgrSiteUrl', '运营平台网址(不包含结尾/)', '运营平台网址(不包含结尾/)', 'applicationConfig', '系统应用配置', 'http://127.0.0.1:9217', 'text', 0, '2021-5-18 14:46:10');
INSERT INTO `t_sys_config` VALUES ('mchSiteUrl', '商户平台网址(不包含结尾/)', '商户平台网址(不包含结尾/)', 'applicationConfig', '系统应用配置', 'http://127.0.0.1:9218', 'text', 0, '2021-5-18 14:46:10');
INSERT INTO `t_sys_config` VALUES ('paySiteUrl', '支付网关地址(不包含结尾/)', '支付网关地址(不包含结尾/)', 'applicationConfig', '系统应用配置', 'http://127.0.0.1:9216', 'text', 0, '2021-5-18 14:46:10');
INSERT INTO `t_sys_config` VALUES ('cashierSiteUrl', '独立收银台地址', '例如 https://cashier.07903.cn；可含部署子目录，不含 index.html、查询参数或 # 路由；留空使用支付网关下 /cashier。', 'applicationConfig', '系统应用配置', '', 'text', 1, '2021-5-18 14:46:10');
INSERT INTO `t_sys_config` VALUES ('ossPublicSiteUrl', '公共oss访问地址(不包含结尾/)', '公共oss访问地址(不包含结尾/)', 'applicationConfig', '系统应用配置', 'http://127.0.0.1:9217/api/anon/localOssFiles', 'text', 0, '2021-5-18 14:46:10');


-- 初始化支付方式
INSERT INTO t_pay_way (way_code, way_name) VALUES ('ALI_BAR', '支付宝条码');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('ALI_JSAPI', '支付宝生活号');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('ALI_APP', '支付宝APP');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('ALI_WAP', '支付宝WAP');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('ALI_PC', '支付宝PC网站');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('ALI_QR', '支付宝二维码');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('ALI_LITE', '支付宝小程序');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('ALI_OC', '支付宝订单码');

INSERT INTO t_pay_way (way_code, way_name) VALUES ('WX_BAR', '微信条码');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('WX_JSAPI', '微信公众号');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('HUIFU_CASHIER', '汇付统一收银台');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('WX_APP', '微信APP');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('WX_H5', '微信H5');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('WX_NATIVE', '微信扫码');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('WX_LITE', '微信小程序');

INSERT INTO t_pay_way (way_code, way_name) VALUES ('YSF_BAR', '云闪付条码');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('YSF_JSAPI', '云闪付jsapi');

INSERT INTO t_pay_way (way_code, way_name) VALUES ('PP_PC', 'PayPal支付');

INSERT INTO t_pay_way (way_code, way_name) VALUES ('UP_APP', '银联App支付');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('UP_WAP', '银联手机网站支付');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('UP_QR', '银联二维码(主扫)');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('UP_BAR', '银联二维码(被扫)');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('UP_B2B', '银联企业网银支付');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('UP_PC', '银联网关支付');
INSERT INTO t_pay_way (way_code, way_name) VALUES ('UP_JSAPI', '银联Js支付');


-- 初始化支付接口定义
INSERT INTO t_pay_interface_define (if_code, if_name, is_mch_mode, is_isv_mode, config_page_type, isv_params, isvsub_mch_params, normal_mch_params, way_codes, icon, bg_color, state, remark)
VALUES ('alipay', '支付宝官方', 1, 1, 2,
        '[{"name":"sandbox","desc":"环境配置","type":"radio","verify":"","values":"1,0","titles":"沙箱环境,生产环境","verify":"required"},{"name":"pid","desc":"合作伙伴身份（PID）","type":"text","verify":"required"},{"name":"appId","desc":"应用App ID","type":"text","verify":"required"},{"name":"privateKey", "desc":"应用私钥", "type": "textarea","verify":"required","star":"1"},{"name":"alipayPublicKey", "desc":"支付宝公钥(不使用证书时必填)", "type": "textarea","star":"1"},{"name":"signType","desc":"接口签名方式(推荐使用RSA2)","type":"radio","verify":"","values":"RSA,RSA2","titles":"RSA,RSA2","verify":"required"},{"name":"useCert","desc":"公钥证书","type":"radio","verify":"","values":"1,0","titles":"使用证书（请使用RSA2私钥）,不使用证书"},{"name":"appPublicCert","desc":"应用公钥证书（.crt格式）","type":"file","verify":""},{"name":"alipayPublicCert","desc":"支付宝公钥证书（.crt格式）","type":"file","verify":""},{"name":"alipayRootCert","desc":"支付宝根证书（.crt格式）","type":"file","verify":""}]',
        '[{"name":"appAuthToken", "desc":"子商户app_auth_token", "type": "text","readonly":"readonly"},{"name":"refreshToken", "desc":"子商户刷新token", "type": "hidden","readonly":"readonly"},{"name":"expireTimestamp", "desc":"authToken有效期（13位时间戳）", "type": "hidden","readonly":"readonly"}]',
        '[{"name":"sandbox","desc":"环境配置","type":"radio","verify":"","values":"1,0","titles":"沙箱环境,生产环境","verify":"required"},{"name":"appId","desc":"应用App ID","type":"text","verify":"required"},{"name":"privateKey", "desc":"应用私钥", "type": "textarea","verify":"required","star":"1"},{"name":"alipayPublicKey", "desc":"支付宝公钥(不使用证书时必填)", "type": "textarea","star":"1"},{"name":"signType","desc":"接口签名方式(推荐使用RSA2)","type":"radio","verify":"","values":"RSA,RSA2","titles":"RSA,RSA2","verify":"required"},{"name":"useCert","desc":"公钥证书","type":"radio","verify":"","values":"1,0","titles":"使用证书（请使用RSA2私钥）,不使用证书"},{"name":"appPublicCert","desc":"应用公钥证书（.crt格式）","type":"file","verify":""},{"name":"alipayPublicCert","desc":"支付宝公钥证书（.crt格式）","type":"file","verify":""},{"name":"alipayRootCert","desc":"支付宝根证书（.crt格式）","type":"file","verify":""}]',
        '[{"wayCode": "ALI_JSAPI"}, {"wayCode": "ALI_WAP"}, {"wayCode": "ALI_BAR"}, {"wayCode": "ALI_APP"}, {"wayCode": "ALI_PC"}, {"wayCode": "ALI_QR"}, {"wayCode": "ALI_OC"}]',
        'http://jeequan.oss-cn-beijing.aliyuncs.com/jeepay/img/alipay.png', '#1779FF', 1, '支付宝官方通道');

INSERT INTO t_pay_interface_define (if_code, if_name, is_mch_mode, is_isv_mode, config_page_type, isv_params, isvsub_mch_params, normal_mch_params, way_codes, icon, bg_color, state, remark)
VALUES ('wxpay', '微信支付官方', 1, 1, 2,
        '[{"name":"mchId", "desc":"微信支付商户号", "type": "text","verify":"required"},{"name":"appId","desc":"应用App ID","type":"text","verify":"required"},{"name":"appSecret","desc":"应用AppSecret","type":"text","verify":"required","star":"1"},{"name":"oauth2Url", "desc":"oauth2地址（置空将使用官方）", "type": "text"},{"name":"apiVersion", "desc":"微信支付API版本", "type": "radio","values":"V2,V3","titles":"V2,V3","verify":"required"},{"name":"key", "desc":"APIv2密钥", "type": "textarea","verify":"required","star":"1"},{"name":"apiV3Key", "desc":"APIv3密钥（V3接口必填）", "type": "textarea","verify":"","star":"1"},{"name":"serialNo", "desc":"序列号（V3接口必填）", "type": "textarea","verify":"","star":"1"},{"name":"cert", "desc":"API证书(apiclient_cert.p12)", "type": "file","verify":""},{"name":"apiClientCert", "desc":"证书文件(apiclient_cert.pem) ", "type": "file","verify":""},{"name":"apiClientKey", "desc":"私钥文件(apiclient_key.pem)", "type": "file","verify":""}]',
        '[{"name":"subMchId","desc":"子商户ID","type":"text","verify":"required"},{"name":"subMchAppId","desc":"子账户appID(线上支付必填)","type":"text","verify":""}]',
        '[{"name":"mchId", "desc":"微信支付商户号", "type": "text","verify":"required"},{"name":"appId","desc":"应用App ID","type":"text","verify":"required"},{"name":"appSecret","desc":"应用AppSecret","type":"text","verify":"required","star":"1"},{"name":"oauth2Url", "desc":"oauth2地址（置空将使用官方）", "type": "text"},{"name":"apiVersion", "desc":"微信支付API版本", "type": "radio","values":"V2,V3","titles":"V2,V3","verify":"required"},{"name":"key", "desc":"APIv2密钥", "type": "textarea","verify":"required","star":"1"},{"name":"apiV3Key", "desc":"APIv3密钥（V3接口必填）", "type": "textarea","verify":"","star":"1"},{"name":"serialNo", "desc":"序列号（V3接口必填）", "type": "textarea","verify":"","star":"1" },{"name":"cert", "desc":"API证书(apiclient_cert.p12)", "type": "file","verify":""},{"name":"apiClientCert", "desc":"证书文件(apiclient_cert.pem) ", "type": "file","verify":""},{"name":"apiClientKey", "desc":"私钥文件(apiclient_key.pem)", "type": "file","verify":""}]',
        '[{"wayCode": "WX_APP"}, {"wayCode": "WX_H5"}, {"wayCode": "WX_NATIVE"}, {"wayCode": "WX_JSAPI"}, {"wayCode": "WX_BAR"}, {"wayCode": "WX_LITE"}]',
        'http://jeequan.oss-cn-beijing.aliyuncs.com/jeepay/img/wxpay.png', '#04BE02', 1, '微信官方通道');

INSERT INTO t_pay_interface_define (if_code, if_name, is_mch_mode, is_isv_mode, config_page_type, isv_params, isvsub_mch_params, normal_mch_params, way_codes, icon, bg_color, state, remark)
VALUES ('ysfpay', '云闪付官方', 0, 1, 1,
        '[{"name":"sandbox","desc":"环境配置","type":"radio","verify":"","values":"1,0","titles":"沙箱环境,生产环境","verify":"required"},{"name":"serProvId","desc":"服务商开发ID[serProvId]","type":"text","verify":"required"},{"name":"isvPrivateCertFile","desc":"服务商私钥文件（.pfx格式）","type":"file","verify":"required"},{"name":"isvPrivateCertPwd","desc":"服务商私钥文件密码","type":"text","verify":"required","star":"1"},{"name":"ysfpayPublicKey","desc":"云闪付开发公钥（证书管理页面可查询）","type":"textarea","verify":"required","star":"1"},{"name":"acqOrgCode","desc":"可用支付机构编号","type":"text","verify":"required"}]',
        '[{"name":"merId","desc":"商户编号","type":"text","verify":"required"}]',
        NULL,
        '[{"wayCode": "YSF_BAR"}, {"wayCode": "ALI_JSAPI"}, {"wayCode": "WX_JSAPI"}, {"wayCode": "ALI_BAR"}, {"wayCode": "WX_BAR"}]',
        'http://jeequan.oss-cn-beijing.aliyuncs.com/jeepay/img/ysfpay.png', 'red', 1, '云闪付官方通道');

INSERT INTO t_pay_interface_define (if_code, if_name, is_mch_mode, is_isv_mode, config_page_type, isv_params, isvsub_mch_params, normal_mch_params, way_codes, icon, bg_color, state, remark)
VALUES ('pppay', 'PayPal支付', 1, 0, 1,
        NULL,
        NULL,
        '[{"name":"sandbox","desc":"环境配置","type":"radio","verify":"required","values":"1,0","titles":"沙箱环境, 生产环境"},{"name":"clientId","desc":"Client ID（客户端ID）","type":"text","verify":"required"},{"name":"secret","desc":"Secret（密钥）","type":"text","verify":"required","star":"1"},{"name":"refundWebhook","desc":"退款 Webhook id","type":"text","verify":"required"},{"name":"notifyWebhook","desc":"支付 Webhook id","type":"text","verify":"required"}]',
        '[{"wayCode": "PP_PC"}]',
        'http://jeequan.oss-cn-beijing.aliyuncs.com/jeepay/img/paypal.png', '#005ea6', 1, 'PayPal官方通道');

-- 计全付支付通道
INSERT INTO t_pay_interface_define (if_code, if_name, is_mch_mode, is_isv_mode, config_page_type, isv_params, isvsub_mch_params, normal_mch_params, way_codes, icon, bg_color, state, remark)
VALUES ('plspay', '计全付', 1, 0, 1,
        NULL,
        NULL,
        '[{"name":"signType","desc":"签名方式","type":"radio","verify":"required","values":"MD5,RSA2","titles":"MD5,RSA2"},{"name":"merchantNo","desc":"计全付商户号","type":"text","verify":"required"},{"name":"appId","desc":"应用ID","type":"text","verify":"required"},{"name":"appSecret","desc":"md5秘钥","type":"textarea","verify":"required","star":"1"},{"name":"rsa2AppPrivateKey","desc":"RSA2: 应用私钥","type":"textarea","verify":"required","star":"1"},{"name":"rsa2PayPublicKey","desc":"RSA2: 支付网关公钥","type":"textarea","verify":"required","star":"1"}]',
        '[{"wayCode": "ALI_APP"}, {"wayCode": "ALI_BAR"}, {"wayCode": "ALI_JSAPI"}, {"wayCode": "ALI_LITE"}, {"wayCode": "ALI_PC"}, {"wayCode": "ALI_QR"}, {"wayCode": "ALI_WAP"}, {"wayCode": "WX_APP"}, {"wayCode": "WX_BAR"}, {"wayCode": "WX_H5"}, {"wayCode": "WX_JSAPI"}, {"wayCode": "WX_LITE"}, {"wayCode": "WX_NATIVE"}]',
        'http://jeequan.oss-cn-beijing.aliyuncs.com/jeepay/img/plspay.svg', '#0CACFF', 1, '计全付');




-- 进件、实名认证与客诉业务表

CREATE TABLE t_mch_applyment (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 applyment_no VARCHAR(32) NOT NULL, mch_no VARCHAR(64) NOT NULL, app_id VARCHAR(64) NOT NULL,
 isv_no VARCHAR(64) NOT NULL, if_code VARCHAR(20) NOT NULL DEFAULT 'huifupay',
 source_applyment_id BIGINT NULL,
 merchant_type VARCHAR(8) NOT NULL, channel_env VARCHAR(64) NOT NULL,
 active_slot TINYINT NULL DEFAULT 1, channel_mch_no VARCHAR(128) NULL,
 basic_apply_no VARCHAR(128) NULL, busi_apply_no VARCHAR(128) NULL,
 review_state VARCHAR(32) NOT NULL DEFAULT 'DRAFT', review_action VARCHAR(16) NULL,
 review_revision INT NULL, review_reason VARCHAR(1000) NULL, reviewed_uid BIGINT NULL, reviewed_at DATETIME(3) NULL,
 basic_state VARCHAR(32) NOT NULL DEFAULT 'DRAFT', busi_state VARCHAR(32) NOT NULL DEFAULT 'NOT_STARTED',
 sign_state VARCHAR(32) NOT NULL DEFAULT 'UNKNOWN', config_state VARCHAR(32) NOT NULL DEFAULT 'NOT_READY',
 cache_state VARCHAR(32) NOT NULL DEFAULT 'PENDING',
 current_revision INT NOT NULL DEFAULT 1, version BIGINT NOT NULL DEFAULT 1,
 last_error_code VARCHAR(64) NULL, result_cipher LONGTEXT NULL,
 created_uid BIGINT NOT NULL, created_sys_type VARCHAR(8) NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_applyment_no (applyment_no),
 UNIQUE KEY uk_active_app (app_id,if_code,active_slot),
 KEY idx_applyment_source (source_applyment_id), KEY idx_platform_review (review_state,updated_at),
 KEY idx_app (app_id,if_code), KEY idx_pending (basic_state,busi_state,updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='应用关联的商户进件主单';

CREATE TABLE t_mch_applyment_revision (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, applyment_id BIGINT NOT NULL,
 revision_no INT NOT NULL, schema_version VARCHAR(64) NOT NULL, schema_snapshot LONGTEXT NOT NULL,
 payload_cipher LONGTEXT NOT NULL, payload_hash CHAR(64) NOT NULL,
 frozen_at DATETIME(3) NULL, created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_revision (applyment_id,revision_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='不可变提交版本与可编辑草稿';

CREATE TABLE t_mch_applyment_log (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, applyment_id BIGINT NOT NULL,
 event_type VARCHAR(32) NOT NULL, summary VARCHAR(256) NOT NULL, details_cipher LONGTEXT NULL,
 operator_sys_type VARCHAR(8) NOT NULL, operator_id BIGINT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), KEY idx_log (applyment_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='仅含脱敏摘要的进件审计';

CREATE TABLE t_mch_applyment_material (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, applyment_id BIGINT NOT NULL,
 file_type VARCHAR(16) NOT NULL, media_type VARCHAR(64) NOT NULL, size_bytes INT NOT NULL,
 payload_cipher LONGTEXT NOT NULL, file_hash CHAR(64) NOT NULL,
 channel_file_id VARCHAR(128) NULL, state VARCHAR(32) NOT NULL DEFAULT 'STORED',
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), KEY idx_material (applyment_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='私有加密图片及渠道材料编号';

CREATE TABLE t_mch_applyment_app_binding (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, applyment_id BIGINT NOT NULL,
 mch_no VARCHAR(64) NOT NULL, app_id VARCHAR(64) NOT NULL, isv_no VARCHAR(64) NOT NULL,
 if_code VARCHAR(20) NOT NULL, channel_mch_no VARCHAR(128) NOT NULL,
 config_digest CHAR(64) NOT NULL, source_revision INT NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_binding (app_id,if_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='可信进件与应用支付配置绑定来源';

CREATE TABLE t_mch_applyment_task (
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

CREATE TABLE t_mch_applyment_outbox (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, applyment_id BIGINT NOT NULL,
 event_key VARCHAR(128) NOT NULL, state VARCHAR(32) NOT NULL DEFAULT 'PENDING',
 attempts INT NOT NULL DEFAULT 0, next_run_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_event (event_key), KEY idx_outbox (state,next_run_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='应用参数缓存广播事务消息';

CREATE TABLE t_mch_applyment_realname (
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

CREATE TABLE t_complaint (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, complaint_no VARCHAR(40) NOT NULL,
 if_code VARCHAR(20) NOT NULL, source_type VARCHAR(16) NOT NULL, channel_env CHAR(64) NOT NULL,
 isv_no VARCHAR(64) NOT NULL, mch_no VARCHAR(64) NOT NULL, app_id VARCHAR(64) NULL,
 channel_mch_no VARCHAR(64) NOT NULL, channel_complaint_no VARCHAR(64) NOT NULL,
 platform_mch_id VARCHAR(64) NULL, sub_mch_id VARCHAR(64) NULL,
 channel_state VARCHAR(48) NULL, normalized_state VARCHAR(24) NOT NULL DEFAULT 'UNKNOWN',
 local_state VARCHAR(24) NOT NULL DEFAULT 'PENDING', assigned_uid BIGINT NULL,
 complaint_time VARCHAR(40) NULL, payload_cipher LONGTEXT NULL,
 pending_task_id BIGINT NULL, last_error_code VARCHAR(64) NULL, last_error_desc VARCHAR(512) NULL,
 synced_at DATETIME(3) NULL, version BIGINT NOT NULL DEFAULT 1,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_complaint_no(complaint_no),
 UNIQUE KEY uk_channel_complaint(if_code,channel_env,isv_no,source_type,channel_complaint_no),
 KEY idx_complaint_list(mch_no,source_type,id), KEY idx_complaint_app(app_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE t_complaint_order (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, complaint_id BIGINT NOT NULL, pay_order_id VARCHAR(64) NOT NULL,
 UNIQUE KEY uk_complaint_order(complaint_id,pay_order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE t_complaint_record (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, complaint_id BIGINT NOT NULL,
 record_type VARCHAR(32) NOT NULL, external_key VARCHAR(128) NULL,
 summary VARCHAR(256) NOT NULL, payload_cipher LONGTEXT NULL,
 operator_sys_type VARCHAR(8) NOT NULL, operator_id BIGINT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_complaint_history(complaint_id,external_key), KEY idx_complaint_record(complaint_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE t_complaint_attachment (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, complaint_id BIGINT NOT NULL,
 media_type VARCHAR(64) NOT NULL, payload_cipher LONGTEXT NOT NULL,
 channel_file_id VARCHAR(128) NULL, state VARCHAR(24) NOT NULL DEFAULT 'QUEUED',
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), KEY idx_complaint_attachment(complaint_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE t_complaint_task (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, complaint_id BIGINT NULL, account_app_id VARCHAR(64) NOT NULL,
 mch_no VARCHAR(64) NOT NULL, isv_no VARCHAR(64) NOT NULL, channel_mch_no VARCHAR(64) NOT NULL,
 channel_env CHAR(64) NOT NULL, source_type VARCHAR(16) NOT NULL, action VARCHAR(32) NOT NULL,
 request_key VARCHAR(64) NOT NULL, request_hash CHAR(64) NOT NULL,
 request_cipher LONGTEXT NULL, result_cipher LONGTEXT NULL,
 state VARCHAR(24) NOT NULL DEFAULT 'QUEUED', req_seq_id VARCHAR(32) NOT NULL,
 lease_owner VARCHAR(64) NULL, lease_until DATETIME(3) NULL,
 error_code VARCHAR(64) NULL, error_desc VARCHAR(512) NULL,
 actor_sys_type VARCHAR(8) NOT NULL, actor_id BIGINT NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_complaint_request(actor_sys_type,actor_id,request_key),
 KEY idx_complaint_task(state,id), KEY idx_complaint_task_record(complaint_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT','渠道进件','profile','/applyments','MchApplymentPage','ML',0,1,'ENT_MCH',25,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_LIST','进件：列表','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_VIEW','进件：详情','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_ADD','进件：新建','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_EDIT','进件：编辑资料','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_SUBMIT','进件：提交开户','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_QUERY','进件：查询结果','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_SYNC','进件：同步支付参数','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_MATERIAL','进件：材料预览','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_CLOSE','进件：关闭草稿','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_OPEN','进件：提交业务开通','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_REVIEW','进件：平台审核','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_RECOVER','进件：核验超时申请','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT','渠道进件','profile','/applyments','MchApplymentPage','ML',0,1,'ENT_MCH_CENTER',25,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_LIST','进件：列表','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_VIEW','进件：详情','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_ADD','进件：新建','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_EDIT','进件：编辑资料','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_SUBMIT','进件：提交开户','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_QUERY','进件：查询结果','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_SYNC','进件：同步支付参数','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_MATERIAL','进件：材料预览','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement (ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_MCH_APPLYMENT_CLOSE','进件：关闭草稿','profile','','','PB',0,1,'ENT_MCH_APPLYMENT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement(ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_COMPLAINT','客诉管理','message','/complaints','ComplaintPage','ML',0,1,'ENT_ORDER',80,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement(ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_COMPLAINT_LIST','客诉列表','message','','','PB',0,1,'ENT_COMPLAINT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement(ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_COMPLAINT_VIEW','客诉详情','message','','','PB',0,1,'ENT_COMPLAINT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement(ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_COMPLAINT_SYNC','同步渠道客诉','message','','','PB',0,1,'ENT_COMPLAINT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement(ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_COMPLAINT_HANDLE','回复及处理客诉','message','','','PB',0,1,'ENT_COMPLAINT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement(ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_COMPLAINT_ASSIGN','分派客诉','message','','','PB',0,1,'ENT_COMPLAINT',0,'MGR',NOW(),NOW());
INSERT INTO t_sys_entitlement(ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_COMPLAINT','客诉管理','message','/complaints','ComplaintPage','ML',0,1,'ENT_ORDER',80,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement(ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_COMPLAINT_LIST','客诉列表','message','','','PB',0,1,'ENT_COMPLAINT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement(ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_COMPLAINT_VIEW','客诉详情','message','','','PB',0,1,'ENT_COMPLAINT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement(ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_COMPLAINT_SYNC','同步渠道客诉','message','','','PB',0,1,'ENT_COMPLAINT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement(ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_COMPLAINT_HANDLE','回复及处理客诉','message','','','PB',0,1,'ENT_COMPLAINT',0,'MCH',NOW(),NOW());
INSERT INTO t_sys_entitlement(ent_id,ent_name,menu_icon,menu_uri,component_name,ent_type,quick_jump,state,pid,ent_sort,sys_type,created_at,updated_at) VALUES ('ENT_COMPLAINT_ASSIGN','分派客诉','message','','','PB',0,1,'ENT_COMPLAINT',0,'MCH',NOW(),NOW());

-- 汇付斗拱通道及完整进件表单（定义来源：docs/channel/huifupay/applyment-form.json）
INSERT INTO t_pay_interface_define
(if_code, if_name, is_mch_mode, is_isv_mode, config_page_type, isv_params,
 isvsub_mch_params, normal_mch_params, way_codes, icon, bg_color, state, remark, is_support_applyment, applyment_params, applyment_version, applyment_desc)
VALUES ('huifupay', '汇付斗拱', 0, 1, 1,
'[{"name":"sysId","desc":"汇付服务商系统号 sys_id","type":"text","verify":"required"},{"name":"productId","desc":"汇付分配的产品号 product_id","type":"text","verify":"required"},{"name":"privateKey","desc":"服务商 RSA 私钥（PKCS#8）","type":"textarea","verify":"required","star":"1"},{"name":"huifuPublicKey","desc":"汇付平台 RSA 公钥（X.509）","type":"textarea","verify":"required"},{"name":"gatewayUrl","desc":"网关地址（留空使用 https://api.huifu.com）","type":"text"},{ "name":"hostingProjectId","desc":"统一收银台托管项目号（HUIFU_CASHIER 必填）","type":"text"},{"name":"hostingProjectTitle","desc":"统一收银台项目标题（留空使用汇付统一收银台）","type":"text"},{"name":"applymentUnionDebitFeeRate","desc":"银联二维码借记卡进件默认费率（%）","type":"text"},{"name":"applymentUnionCreditFeeRateUp","desc":"银联二维码贷记卡1000元以上进件默认费率（%）","type":"text"},{"name":"applymentUnionCreditFeeRateDown","desc":"银联二维码贷记卡1000元及以下进件默认费率（%）","type":"text"}]',
'[{"name":"huifuId","desc":"直属特约商户汇付 ID","type":"text","verify":"required"},{"name":"wxAppId","desc":"微信公众号 AppID（WX_JSAPI 必填）","type":"text"},{"name":"wxAppSecret","desc":"公众号 AppSecret（自有收银台获取 OpenID 必填，须与 wxAppId 配套）","type":"text","star":"1"},{"name":"wxLiteAppId","desc":"微信小程序 AppID（WX_LITE 必填）","type":"text"},{"name":"terminalDeviceData","desc":"已备案终端信息 terminal_device_data（JSON 对象）","type":"textarea"}]',
NULL, '[{"wayCode":"WX_JSAPI"},{"wayCode":"WX_LITE"},{"wayCode":"WX_BAR"},{"wayCode":"ALI_JSAPI"},{"wayCode":"ALI_QR"},{"wayCode":"ALI_BAR"},{"wayCode":"HUIFU_CASHIER"}]', 'https://jeequan.oss-cn-beijing.aliyuncs.com/jeepay/img/dgpay.svg', '#1677FF', 1, '汇付斗拱直属特约商户聚合支付',
1,
_utf8mb4'{
  "ENT": [
    {
      "name": "reg_name",
      "label": "商户名称",
      "required": true,
      "condition": false,
      "maxLength": 64,
      "kind": "text",
      "description": "必须与企业证照上的名称一致；个体工商户的营业执照如没有名称，名称为“\\\\*”或空，则商户名称应填 “个体户XXX”（XXX为营业执照上经营者姓名），如“个体户张三”，汉字以2个字符计算",
      "group": "主体资料"
    },
    {
      "name": "short_name",
      "label": "商户简称",
      "required": true,
      "condition": false,
      "maxLength": 64,
      "kind": "text",
      "description": "最少4个字符；会展示在消费账单上",
      "group": "主体资料"
    },
    {
      "name": "receipt_name",
      "label": "小票名称",
      "required": true,
      "condition": false,
      "maxLength": 50,
      "kind": "text",
      "description": "小票名称展示在POS小票上",
      "group": "主体资料"
    },
    {
      "name": "mer_en_name",
      "label": "商户英文名称",
      "required": false,
      "condition": false,
      "maxLength": 256,
      "kind": "text",
      "description": "",
      "group": "主体资料"
    },
    {
      "name": "ent_type",
      "label": "公司类型",
      "required": true,
      "condition": false,
      "maxLength": 1,
      "kind": "text",
      "description": "当use_head_info_flag=Y时不填；1：政府机构2：国营企业3：私营企业4：外资企业5：个体工商户6：其它组织7：事业单位9：业主委员会",
      "options": [
        {
          "value": "1",
          "label": "政府机构"
        },
        {
          "value": "2",
          "label": "国营企业"
        },
        {
          "value": "3",
          "label": "私营企业"
        },
        {
          "value": "4",
          "label": "外资企业"
        },
        {
          "value": "5",
          "label": "个体工商户"
        },
        {
          "value": "6",
          "label": "其他组织"
        },
        {
          "value": "7",
          "label": "事业单位"
        },
        {
          "value": "9",
          "label": "业主委员会"
        }
      ],
      "group": "主体资料"
    },
    {
      "name": "mcc",
      "label": "所属行业",
      "required": false,
      "condition": true,
      "maxLength": 7,
      "kind": "text",
      "description": "参考[汇付MCC编码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_hfmccbm) ；当use_head_info_flag=Y时不填",
      "group": "经营资料"
    },
    {
      "name": "busi_type",
      "label": "经营类型",
      "required": false,
      "condition": true,
      "maxLength": 1,
      "kind": "text",
      "description": "1：实体，2：虚拟",
      "options": [
        {
          "value": "1",
          "label": "实体"
        },
        {
          "value": "2",
          "label": "虚拟"
        }
      ],
      "group": "经营资料"
    },
    {
      "name": "scene_type",
      "label": "场景类型",
      "required": true,
      "condition": false,
      "maxLength": 8,
      "kind": "text",
      "description": "ONLINE：线上场景；OFFLINE：线下场景；ALL：线上线下",
      "options": [
        {
          "value": "ONLINE",
          "label": "线上经营"
        },
        {
          "value": "OFFLINE",
          "label": "线下经营"
        },
        {
          "value": "ALL",
          "label": "线上及线下"
        }
      ],
      "group": "经营资料"
    },
    {
      "name": "license_pic",
      "label": "证照图片",
      "required": true,
      "condition": false,
      "maxLength": 64,
      "kind": "material",
      "description": "通过[图片上传接口](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)上传材料；文件类型：F07；注意执照不能是过期的",
      "group": "主体资料"
    },
    {
      "name": "license_code",
      "label": "证照编号",
      "required": true,
      "condition": false,
      "maxLength": 18,
      "kind": "text",
      "description": "工商营业执照编号；当use_head_info_flag=Y时不填；公司类型为业主委员会，输入业主委员会备案证明上负责人的身份证号码",
      "group": "主体资料"
    },
    {
      "name": "license_type",
      "label": "证照类型",
      "required": false,
      "condition": false,
      "maxLength": 32,
      "kind": "text",
      "description": "参见[机构证照类型](https://paas.huifu.com/open/doc/api/#/api_ggcsbm?id=%E6%9C%BA%E6%9E%84%E8%AF%81%E7%85%A7%E7%B1%BB%E5%9E%8B)说明；默认NATIONAL_LEGAL_MERGE",
      "options": [
        {
          "value": "NATIONAL_LEGAL",
          "label": "营业执照"
        },
        {
          "value": "NATIONAL_LEGAL_MERGE",
          "label": "营业执照(多证合一)"
        },
        {
          "value": "INST_RGST_CTF",
          "label": "事业单位法人证书"
        },
        {
          "value": "CERTIFICATE_TYPE_0001",
          "label": "社会团体法人登记证书"
        },
        {
          "value": "CERTIFICATE_TYPE_0002",
          "label": "民办非企业单位登记证书"
        },
        {
          "value": "CERTIFICATE_TYPE_0003",
          "label": "基金会法人登记证书"
        },
        {
          "value": "CERTIFICATE_TYPE_0004",
          "label": "宗教活动场所登记证"
        },
        {
          "value": "CERTIFICATE_TYPE_0005",
          "label": "其他证书/批文/证明"
        },
        {
          "value": "CERTIFICATE_TYPE_0006",
          "label": "执业许可证/执业证"
        },
        {
          "value": "CERTIFICATE_TYPE_0007",
          "label": "基层群众性自治组织特别法人统一社会信用代码证"
        },
        {
          "value": "CERTIFICATE_TYPE_0008",
          "label": "农村集体经济组织登记证"
        },
        {
          "value": "OWNERS_COMMITTEE",
          "label": "业主委员会备案证明"
        }
      ],
      "group": "主体资料"
    },
    {
      "name": "license_validity_type",
      "label": "证照有效期类型",
      "required": true,
      "condition": false,
      "maxLength": 1,
      "kind": "text",
      "description": "0：非长期有效,1：长期有效；当use_head_info_flag=Y时不填",
      "options": [
        {
          "value": "0",
          "label": "固定期限"
        },
        {
          "value": "1",
          "label": "长期有效"
        }
      ],
      "group": "主体资料"
    },
    {
      "name": "license_begin_date",
      "label": "证照有效期开始日期",
      "required": true,
      "condition": false,
      "maxLength": 8,
      "kind": "text",
      "description": "格式：yyyyMMdd",
      "group": "主体资料"
    },
    {
      "name": "license_end_date",
      "label": "证照有效期截止日期",
      "required": false,
      "condition": true,
      "maxLength": 8,
      "kind": "text",
      "description": "格式：yyyyMMdd。",
      "group": "主体资料"
    },
    {
      "name": "found_date",
      "label": "成立时间",
      "required": true,
      "condition": false,
      "maxLength": 8,
      "kind": "text",
      "description": "",
      "group": "主体资料"
    },
    {
      "name": "reg_capital",
      "label": "注册资本",
      "required": false,
      "condition": true,
      "maxLength": 16,
      "kind": "text",
      "description": "保留两位小数；条件必填，国营企业、私营企业、外资企业、事业单位、其他、集体经济必填，政府机构、个体工商户可为空",
      "group": "主体资料"
    },
    {
      "name": "business_scope",
      "label": "经营范围",
      "required": false,
      "condition": false,
      "maxLength": 1000,
      "kind": "text",
      "description": "",
      "group": "经营资料"
    },
    {
      "name": "reg_prov_id",
      "label": "注册省",
      "required": false,
      "condition": false,
      "maxLength": 6,
      "kind": "text",
      "description": "参考[地区码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm)",
      "group": "经营资料"
    },
    {
      "name": "reg_area_id",
      "label": "注册市",
      "required": false,
      "condition": false,
      "maxLength": 6,
      "kind": "text",
      "description": "参考[地区码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm)",
      "group": "经营资料"
    },
    {
      "name": "reg_district_id",
      "label": "注册区",
      "required": true,
      "condition": false,
      "maxLength": 6,
      "kind": "text",
      "description": "参考[地区码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm)",
      "group": "经营资料"
    },
    {
      "name": "reg_detail",
      "label": "注册详细地址",
      "required": true,
      "condition": false,
      "maxLength": 255,
      "kind": "text",
      "description": "商户注册地址或营业执照住所，汉字以2个字符计算",
      "group": "主体资料"
    },
    {
      "name": "prov_id",
      "label": "经营省",
      "required": false,
      "condition": false,
      "maxLength": 6,
      "kind": "text",
      "description": "参考[地区编码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm)",
      "group": "经营资料"
    },
    {
      "name": "area_id",
      "label": "经营市",
      "required": false,
      "condition": false,
      "maxLength": 6,
      "kind": "text",
      "description": "参考[地区编码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm)",
      "group": "经营资料"
    },
    {
      "name": "district_id",
      "label": "经营区",
      "required": true,
      "condition": false,
      "maxLength": 6,
      "kind": "text",
      "description": "参考[地区编码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm)",
      "group": "经营资料"
    },
    {
      "name": "detail_addr",
      "label": "经营详细地址",
      "required": false,
      "condition": true,
      "maxLength": 256,
      "kind": "text",
      "description": "scene_type=OFFLINE/ALL时必填",
      "group": "经营资料"
    },
    {
      "name": "legal_name",
      "label": "法人姓名",
      "required": true,
      "condition": false,
      "maxLength": 32,
      "kind": "text",
      "description": "法人或负责人姓名，最大支持16个汉字；注意有名字中有“·”时要与银行账号名一致",
      "group": "法人及联系人"
    },
    {
      "name": "legal_cert_type",
      "label": "法人证件类型",
      "required": true,
      "condition": false,
      "maxLength": 2,
      "kind": "text",
      "description": "参考《[自然人证件类型](https://paas.huifu.com/open/doc/api/#/api_ggcsbm?id=%e8%87%aa%e7%84%b6%e4%ba%ba%e8%af%81%e4%bb%b6%e7%b1%bb%e5%9e%8b)》",
      "options": [
        {
          "value": "00",
          "label": "身份证"
        },
        {
          "value": "01",
          "label": "护照"
        },
        {
          "value": "02",
          "label": "军官证"
        },
        {
          "value": "03",
          "label": "士兵证"
        },
        {
          "value": "04",
          "label": "回乡证"
        },
        {
          "value": "05",
          "label": "户口本"
        },
        {
          "value": "06",
          "label": "外国护照"
        },
        {
          "value": "07",
          "label": "其他"
        },
        {
          "value": "08",
          "label": "暂住证"
        },
        {
          "value": "09",
          "label": "警官证"
        },
        {
          "value": "10",
          "label": "文职干部证"
        },
        {
          "value": "11",
          "label": "港澳台同胞通行证"
        },
        {
          "value": "13",
          "label": "外国人居留证"
        },
        {
          "value": "14",
          "label": "台胞证"
        },
        {
          "value": "15",
          "label": "港澳台居住证"
        }
      ],
      "group": "法人及联系人"
    },
    {
      "name": "legal_cert_no",
      "label": "法人证件号码",
      "required": true,
      "condition": false,
      "maxLength": 32,
      "kind": "text",
      "description": "如法人证件类型为00：身份证，则填写身份证号码；当use_head_info_flag=Y时不填；年龄不能小于18岁且不能大于80岁",
      "group": "法人及联系人"
    },
    {
      "name": "legal_cert_validity_type",
      "label": "法人证件有效期类型",
      "required": true,
      "condition": false,
      "maxLength": 1,
      "kind": "text",
      "description": "1：长期有效；0：非长期有效",
      "options": [
        {
          "value": "0",
          "label": "固定期限"
        },
        {
          "value": "1",
          "label": "长期有效"
        }
      ],
      "group": "法人及联系人"
    },
    {
      "name": "legal_cert_begin_date",
      "label": "法人证件有效期开始日期",
      "required": true,
      "condition": false,
      "maxLength": 8,
      "kind": "text",
      "description": "日期格式：yyyyMMdd，",
      "group": "法人及联系人"
    },
    {
      "name": "legal_cert_end_date",
      "label": "法人证件有效期截止日期",
      "required": false,
      "condition": true,
      "maxLength": 8,
      "kind": "text",
      "description": "日期格式：yyyyMMdd，",
      "group": "法人及联系人"
    },
    {
      "name": "legal_mobile_no",
      "label": "法人手机号",
      "required": false,
      "condition": false,
      "maxLength": 11,
      "kind": "text",
      "description": "",
      "group": "法人及联系人"
    },
    {
      "name": "legal_addr",
      "label": "法人证件地址",
      "required": true,
      "condition": false,
      "maxLength": 256,
      "kind": "text",
      "description": "",
      "group": "法人及联系人"
    },
    {
      "name": "legal_cert_back_pic",
      "label": "法人身份证国徽面",
      "required": true,
      "condition": false,
      "maxLength": 64,
      "kind": "material",
      "description": "通过[图片上传接口](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)上传材料；文件类型：F03",
      "group": "法人及联系人"
    },
    {
      "name": "legal_cert_front_pic",
      "label": "法人身份证人像面",
      "required": true,
      "condition": false,
      "maxLength": 64,
      "kind": "material",
      "description": "通过[图片上传接口](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)上传材料；文件类型：F02",
      "group": "法人及联系人"
    },
    {
      "name": "beneficiary_info",
      "label": "受益人列表",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "jsonArray字符串",
      "jsonType": "array",
      "definition": {
        "label": "受益人列表",
        "type": "array",
        "fields": [
          {
            "name": "bo_name",
            "label": "受益人名称",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 40,
            "description": "示例值：张三"
          },
          {
            "name": "bo_type",
            "label": "受益人证件类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 2,
            "description": "参考《自然人证件类型》以及12:营业执照； 示例值：12",
            "options": [
              {
                "value": "00",
                "label": "身份证"
              },
              {
                "value": "01",
                "label": "护照"
              },
              {
                "value": "02",
                "label": "军官证"
              },
              {
                "value": "03",
                "label": "士兵证"
              },
              {
                "value": "04",
                "label": "回乡证"
              },
              {
                "value": "05",
                "label": "户口本"
              },
              {
                "value": "06",
                "label": "外国护照"
              },
              {
                "value": "07",
                "label": "其他"
              },
              {
                "value": "08",
                "label": "暂住证"
              },
              {
                "value": "09",
                "label": "警官证"
              },
              {
                "value": "10",
                "label": "文职干部证"
              },
              {
                "value": "11",
                "label": "港澳台同胞通行证"
              },
              {
                "value": "12",
                "label": "营业执照"
              }
            ]
          },
          {
            "name": "bo_no",
            "label": "受益人证件号",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 50,
            "description": "示例值：3209219851202732"
          },
          {
            "name": "bo_date_start",
            "label": "受益人证件有效期开始时间",
            "kind": "date",
            "required": true,
            "condition": false,
            "maxLength": 8,
            "description": "示例值：20210606"
          },
          {
            "name": "bo_dead_line",
            "label": "受益人证件有效期结束时间",
            "kind": "date",
            "required": true,
            "condition": false,
            "maxLength": 8,
            "description": "示例值：20290606 ；若证件有效期为长期，请填写：29991231；要求结束时间大于开始时间；"
          },
          {
            "name": "bo_address",
            "label": "受益人证件地址",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 500,
            "description": "示例值：上海徐汇区共富一路55号401室 ；"
          },
          {
            "name": "bo_mobile_no",
            "label": "受益人手机号",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 11,
            "description": "开通全域资金管理业务时必填； 示例值：13911111111"
          },
          {
            "name": "final_beneficiary_mode",
            "label": "最终受益方式",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 3,
            "description": "A01：直接或间接控股25%（含）以上  A02：通过人事、财务等其他方式对公司进行控制  A03：高级管理人员  A04：法人或公司负责人  A05：其他  示例值：A01  开通全域资金管理业务时必填",
            "options": [
              {
                "value": "A01",
                "label": "直接或间接控股 25%（含）以上"
              },
              {
                "value": "A02",
                "label": "通过人事、财务等方式控制公司"
              },
              {
                "value": "A03",
                "label": "高级管理人员"
              },
              {
                "value": "A04",
                "label": "法人或公司负责人"
              },
              {
                "value": "A05",
                "label": "其他"
              }
            ]
          }
        ]
      },
      "group": "主体资料"
    },
    {
      "name": "contact_name",
      "label": "管理员姓名",
      "required": false,
      "condition": false,
      "maxLength": 128,
      "kind": "text",
      "description": "默认法人姓名",
      "group": "法人及联系人"
    },
    {
      "name": "contact_mobile_no",
      "label": "管理员手机号",
      "required": true,
      "condition": false,
      "maxLength": 11,
      "kind": "text",
      "description": "需为11位数字",
      "group": "法人及联系人"
    },
    {
      "name": "contact_email",
      "label": "管理员电子邮箱",
      "required": true,
      "condition": false,
      "maxLength": 32,
      "kind": "text",
      "description": "需要带@，遵循邮箱格式",
      "group": "法人及联系人"
    },
    {
      "name": "sms_send_flag",
      "label": "商户通知标识",
      "required": false,
      "condition": false,
      "maxLength": 1,
      "kind": "text",
      "description": "进件成功后通知商户联系人，M：发送短信通知；E：发送邮件通知；A：短信、邮件都通知；为空：不作通知。",
      "group": "主体资料"
    },
    {
      "name": "login_name",
      "label": "管理员账号",
      "required": true,
      "condition": false,
      "maxLength": 32,
      "kind": "text",
      "description": "用于商户平台登录。全局唯一。支持英文、数字、下划线，区分大小写",
      "group": "主体资料"
    },
    {
      "name": "service_phone",
      "label": "客服电话",
      "required": false,
      "condition": false,
      "maxLength": 32,
      "kind": "text",
      "description": "默认联系人手机号",
      "group": "主体资料"
    },
    {
      "name": "reg_acct_pic",
      "label": "开户许可证",
      "required": false,
      "condition": true,
      "maxLength": 64,
      "kind": "material",
      "description": "企业商户需要，结算账号为对公账户必填；通过[图片上传接口](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)上传材料；文件类型：F08",
      "group": "结算资料"
    },
    {
      "name": "card_info",
      "label": "银行卡信息配置",
      "required": true,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "商户银行账户信息配置，jsonObject字符串 ；开通中信E管家结算的银行卡配置在【elec_acct_config】中",
      "jsonType": "object",
      "definition": {
        "label": "银行卡信息配置",
        "type": "object",
        "fields": [
          {
            "name": "card_type",
            "label": "银行账户类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 1,
            "description": "0：对公账户 1：对私法人账户 2：对私非法人账户  示例值：0",
            "options": [
              {
                "value": "0",
                "label": "对公账户"
              },
              {
                "value": "1",
                "label": "对私法人账户"
              },
              {
                "value": "2",
                "label": "对私非法人账户"
              }
            ]
          },
          {
            "name": "card_name",
            "label": "账户名称",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 128,
            "description": "示例值：上海汇付支付有限公司   当card_type=0时填写企业名称，**企业非同名时，需要在extended_material_list中额外上传非同名结算证明材料，文件枚举：F516**  当card_type=1时填写法人姓名，**对私法人银行账户名与法人姓名必需一致**；  当card_type=2时填写非法人姓名"
          },
          {
            "name": "card_no",
            "label": "银行账号",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 32,
            "description": "示例值：98140008801800008888  注意：**系统会验证卡号所属银行**，请准确填写；"
          },
          {
            "name": "prov_id",
            "label": "银行所在省",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 6,
            "description": "参考地区编码； 示例值：310000 ；如修改省市要级联修改"
          },
          {
            "name": "area_id",
            "label": "银行所在市",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 6,
            "description": "参考地区编码； 示例值：310100 ；如修改省市要级联修改"
          },
          {
            "name": "branch_code",
            "label": "支行联行号",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 12,
            "description": "当card_type=0时必填，参考：银行支行编码 当card_type=0时必填， 当card_type=1或2时非必填   示例值：102290026507"
          },
          {
            "name": "branch_name",
            "label": "支行名称",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 64,
            "description": "开户支行名称。 示例值：中国工商银行上海市中山北路支行"
          },
          {
            "name": "cert_type",
            "label": "证件类型",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 2,
            "description": "持卡人证件类型，参见《自然人证件类型》。  当card_type=0时为空， 当card_type=1或2时必填；  示例值：00  持卡人证件类型04、11需要补充 F101【结算人】港澳台居民来往内地通行证 持卡人证件类型13需要补充 F513【结算人】外国人居留证 持卡人证件类型14、15需要补充 F514【结算人】港澳台居住证 其它持卡人证件类型补充F102【结算人】其它证件材料 补充材料填写在extended_material_list 扩展资料包中",
            "options": [
              {
                "value": "00",
                "label": "身份证"
              },
              {
                "value": "01",
                "label": "护照"
              },
              {
                "value": "02",
                "label": "军官证"
              },
              {
                "value": "03",
                "label": "士兵证"
              },
              {
                "value": "04",
                "label": "回乡证"
              },
              {
                "value": "05",
                "label": "户口本"
              },
              {
                "value": "06",
                "label": "外国护照"
              },
              {
                "value": "07",
                "label": "其他"
              },
              {
                "value": "08",
                "label": "暂住证"
              },
              {
                "value": "09",
                "label": "警官证"
              },
              {
                "value": "10",
                "label": "文职干部证"
              },
              {
                "value": "11",
                "label": "港澳台同胞通行证"
              },
              {
                "value": "13",
                "label": "外国人居留证"
              },
              {
                "value": "14",
                "label": "台胞证"
              },
              {
                "value": "15",
                "label": "港澳台居住证"
              }
            ]
          },
          {
            "name": "cert_no",
            "label": "证件号码",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 32,
            "description": "对私必填；年龄不小于18岁且不能大于80岁；如持卡人证件类型为00：身份证，则填写身份证号码 ；  示例值：310112200001018888"
          },
          {
            "name": "cert_validity_type",
            "label": "持卡人证件有效期类型",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "1:长期有效  0:非长期有效； 示例值：0",
            "options": [
              {
                "value": "0",
                "label": "固定期限"
              },
              {
                "value": "1",
                "label": "长期有效"
              }
            ]
          },
          {
            "name": "cert_begin_date",
            "label": "持卡人证件有效期开始日期",
            "kind": "date",
            "required": false,
            "condition": false,
            "maxLength": 8,
            "description": "日期格式：yyyyMMdd， 示例值：20220125"
          },
          {
            "name": "cert_end_date",
            "label": "证件有效期截止日期",
            "kind": "date",
            "required": false,
            "condition": true,
            "maxLength": 8,
            "description": "日期格式：yyyyMMdd， 示例值：20220125    当cert_validity_type=0时必填；当cert_validity_type=1时为空"
          },
          {
            "name": "mp",
            "label": "银行预留手机号",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 11,
            "description": "11位数字，开通全域资金管理功能必填；  示例值：18611111111"
          },
          {
            "name": "is_settle_default",
            "label": "默认结算卡标志",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "是否为默认结算卡标志；Y:是 N:否(为空默认)； 示例值：Y",
            "options": [
              {
                "value": "Y",
                "label": "是"
              },
              {
                "value": "N",
                "label": "否"
              }
            ]
          }
        ]
      },
      "group": "结算资料"
    },
    {
      "name": "settle_config",
      "label": "结算业务配置",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "商户结算规则配置，jsonObject字符串",
      "jsonType": "object",
      "definition": {
        "label": "结算业务配置",
        "type": "object",
        "fields": [
          {
            "name": "settle_cycle",
            "label": "结算周期",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 2,
            "description": "D1：下个自然日结算， T1：下个工作日结算；TS:笔笔结算；  示例值：T1",
            "options": [
              {
                "value": "D1",
                "label": "下个自然日结算"
              },
              {
                "value": "T1",
                "label": "下个工作日结算"
              },
              {
                "value": "TS",
                "label": "笔笔结算"
              }
            ]
          },
          {
            "name": "min_amt",
            "label": "起结金额",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 14,
            "description": "settle_cycle为TS时不填。账户余额大于等于起结金额才会发起结算； 单位元，需保留小数点后两位，取值范围[0.00，99999999999.99]。  示例值：1000.00"
          },
          {
            "name": "remained_amt",
            "label": "留存金额",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 14,
            "description": "settle_cycle为TS时不填。该部分资金不会结算。 单位元，需保留小数点后两位，取值范围[0.00，99999999999.99]。  示例值：1000.00"
          },
          {
            "name": "settle_abstract",
            "label": "结算摘要",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 128,
            "description": "可自定义结算打款备注，不填默认为空；支持配置格式化摘要内容，参见结算配置示例说明； 示例值：汇付商城业务"
          },
          {
            "name": "out_settle_flag",
            "label": "手续费外扣标记",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "1:外扣，结算时从out_settle_huifuid账户扣手续费  2:内扣，从结算金额中扣手续费，默认为内扣  示例值：2",
            "options": [
              {
                "value": "1",
                "label": "外扣"
              },
              {
                "value": "2",
                "label": "内扣"
              }
            ]
          },
          {
            "name": "out_settle_huifuid",
            "label": "结算手续费承担方 ID",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 18,
            "description": "填写承担手续费的汇付商户号；当out_settle_flag=1时必填，否则非必填； 示例值：6666000123123123"
          },
          {
            "name": "out_settle_acct_type",
            "label": "结算手续费外扣账户类型",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 2,
            "description": "01：基本户（不填默认取值）；02：现金户；05：充值户；09：营销户； 示例值：01",
            "options": [
              {
                "value": "01",
                "label": "基本户"
              },
              {
                "value": "05",
                "label": "充值户"
              },
              {
                "value": "09",
                "label": "营销户"
              }
            ]
          },
          {
            "name": "fixed_ratio",
            "label": "节假日结算手续费率（%）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 6,
            "description": "settle_cycle为D1、TS时必填。单位%，需保留小数点后两位。取值范围[0.00，100.00]，不收费请填写0.00； settle_cycle=T1时，不生效 ；settle_cycle为D1时，遇节假日按此费率结算 ； 示例值：0.05"
          },
          {
            "name": "settle_pattern",
            "label": "结算方式",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 2,
            "description": "settle_cycle为TS时不填。 P0：批次结算 ，~~P1：定时结算~~(建议选P0和P2)，P2:批次定时结算，E1:中信E管家 ， 示例值：P1  批次结算指按照指定结算批次号进行资金结算，自定义时间结算是指按照商户指定到账时间进行资金结算。两种结算方式需二选一，不填默认P0：批次结算；",
            "options": [
              {
                "value": "P0",
                "label": "批次结算"
              },
              {
                "value": "P1",
                "label": "定时结算（旧方式）"
              },
              {
                "value": "P2",
                "label": "批次定时结算"
              },
              {
                "value": "E1",
                "label": "中信 E 管家"
              }
            ]
          },
          {
            "name": "settle_batch_no",
            "label": "结算批次号",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 16,
            "description": "settle_cycle为TS时不填。当settle_pattern=P0批次结算时必填，即将按指定结算批次号进行资金结算； 示例值：100 ；参见结算批次说明"
          },
          {
            "name": "is_priority_receipt",
            "label": "是否优先到账",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "settle_cycle为TS时不填。当settle_pattern=P0时选填，不填默认为N，该值在结算那批次号[0-500]间生效  Y：是，N：否， 示例值：Y",
            "options": [
              {
                "value": "Y",
                "label": "是"
              },
              {
                "value": "N",
                "label": "否"
              }
            ]
          },
          {
            "name": "settle_time",
            "label": "自定义结算时间（HHmmss）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 6,
            "description": "settle_cycle为TS时不填。当settle_pattern=P1/P2自定义时间结算时必填；注意：00:00到00:30不能指定 到账时间，格式：HHmmss； 示例值：103000"
          },
          {
            "name": "constant_amt",
            "label": "节假日结算固定手续费（元）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 15,
            "description": "settle_cycle为D1、TS时必填。单位元，需保留小数点后两位。不收费请填写0.00； settle_cycle结算周期为D1时，遇节假日按此费率结算 ；   示例值：1.00"
          },
          {
            "name": "workday_fixed_ratio",
            "label": "工作日结算手续费率",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 6,
            "description": "settle_cycle为TS时必填。单位%，需保留小数点后两位。取值范围[0.00，100.00]，不填默认为0.00； 示例值：0.05"
          },
          {
            "name": "workday_constant_amt",
            "label": "工作日结算手续费固定金额",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 15,
            "description": "settle_cycle为TS时必填。单位元，需保留小数点后两位。不填默认为0.00； 示例值：1.00"
          }
        ]
      },
      "group": "结算资料"
    },
    {
      "name": "settle_card_front_pic",
      "label": "银行卡卡号面",
      "required": false,
      "condition": true,
      "maxLength": 64,
      "kind": "material",
      "description": "对私必填。通过[图片上传接口](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)上传材料；文件类型：F13",
      "group": "结算资料"
    },
    {
      "name": "settle_cert_back_pic",
      "label": "持卡人身份证国徽面",
      "required": false,
      "condition": true,
      "maxLength": 64,
      "kind": "material",
      "description": "对私必填。通过[图片上传接口](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)上传材料；文件类型：F56",
      "group": "结算资料"
    },
    {
      "name": "settle_cert_front_pic",
      "label": "持卡人身份证人像面",
      "required": false,
      "condition": true,
      "maxLength": 64,
      "kind": "material",
      "description": "对私必填。通过[图片上传接口](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)上传材料；文件类型：F55",
      "group": "结算资料"
    },
    {
      "name": "auth_entrust_pic",
      "label": "授权委托书",
      "required": false,
      "condition": true,
      "maxLength": 64,
      "kind": "material",
      "description": "对私非法人、对公非同名结算必填；通过[图片上传接口](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)上传材料；文件类型：F15；开通银行电子账户（中信E管家）需提供F520",
      "group": "主体资料"
    },
    {
      "name": "cash_config",
      "label": "取现业务配置",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "商户取现信息配置，jsonArray字符串",
      "jsonType": "array",
      "definition": {
        "label": "取现业务配置",
        "type": "array",
        "fields": [
          {
            "name": "cash_type",
            "label": "取现到账类型",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 2,
            "description": "D0：当日到账；可取现资金包括当天的交易资金； T1：下个工作日到账；默认值 D1：下个自然日到账; DM：当日到账；可取现资金不包括当天的交易资金；  示例值：T1",
            "options": [
              {
                "value": "D0",
                "label": "当日到账"
              },
              {
                "value": "T1",
                "label": "下个工作日到账"
              },
              {
                "value": "D1",
                "label": "下个自然日到账"
              },
              {
                "value": "DM",
                "label": "当日到账（不含当天交易）"
              }
            ]
          },
          {
            "name": "fix_amt",
            "label": "取现固定手续费（元）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 6,
            "description": "fix_amt与fee_rate至少填写一项， 需保留小数点后两位，不收费请填写0.00； 示例值：1.00  注：当cash_type=D1时为节假日取现手续费；当cash_type=T1时为工作日取现手续费"
          },
          {
            "name": "fee_rate",
            "label": "取现手续费率（%）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 6,
            "description": "fix_amt与fee_rate至少填写一项，需保留小数点后两位，取值范围[0.00,100.00]，不收费请填写0.00； 示例值：0.05  注：1、如果fix_amt与fee_rate都填写了则手续费=fix_amt+支付金额\\\\*fee_rate 2、当cash_type=D1时为节假日取现手续费；当cash_type=T1时为工作日取现手续费"
          },
          {
            "name": "out_fee_flag",
            "label": "是否取现手续费外扣",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "1:外扣 2:内扣（默认）； 示例值：2",
            "options": [
              {
                "value": "1",
                "label": "外扣"
              },
              {
                "value": "2",
                "label": "内扣"
              }
            ]
          },
          {
            "name": "out_fee_huifu_id",
            "label": "取现手续费承担方 ID",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 18,
            "description": "手续费外扣时必需指定手续费承担方ID ； 示例值：6666000123123123"
          },
          {
            "name": "out_fee_acct_type",
            "label": "手续费外扣的账户类型",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 2,
            "description": "01-基本户，02-现金户，05-充值户，09-营销户； 示例值：01 不填默认01",
            "options": [
              {
                "value": "01",
                "label": "基本户"
              },
              {
                "value": "05",
                "label": "充值户"
              }
            ]
          },
          {
            "name": "weekday_fix_amt",
            "label": "工作日取现固定手续费（元）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 6,
            "description": "单位元，需保留小数点后两位。不收费请填写0.00； 示例值：1.00  cash_type=T1时，不生效 ；cash_type取现类型为D1时，遇工作日按此费率结算，若未配置则默认按照节假日手续费计算"
          },
          {
            "name": "weekday_fee_rate",
            "label": "工作日取现手续费率（%）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 6,
            "description": "单位%，需保留小数点后两位。取值范围[0.00，100.00]，不收费请填写0.00； 示例值：0.05  cash_type=T1时，不生效 ；cash_type取现类型为D1时，遇工作日按此费率结算 ，若未配置则默认按照节假日手续费计算"
          },
          {
            "name": "is_priority_receipt",
            "label": "是否优先到账",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "Y：是 ，N：否。不填，默认值为否。仅在cash_type为D1 和 T1 时生效。 示例值：Y",
            "options": [
              {
                "value": "Y",
                "label": "是"
              },
              {
                "value": "N",
                "label": "否"
              }
            ]
          }
        ]
      },
      "group": "主体资料"
    },
    {
      "name": "mer_url",
      "label": "商户主页URL",
      "required": false,
      "condition": false,
      "maxLength": 256,
      "kind": "text",
      "description": "商户主页URL",
      "group": "主体资料"
    },
    {
      "name": "mer_icp",
      "label": "商户ICP备案编号",
      "required": false,
      "condition": true,
      "maxLength": 50,
      "kind": "text",
      "description": "商户ICP备案编号或网站许可证号",
      "group": "主体资料"
    },
    {
      "name": "store_header_pic",
      "label": "店铺门头照",
      "required": false,
      "condition": true,
      "maxLength": 64,
      "kind": "material",
      "description": "scene_type字段含有线下场景时必填；通过[图片上传接口](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)上传材料；文件类型：F22",
      "group": "经营资料"
    },
    {
      "name": "store_indoor_pic",
      "label": "店铺内景/工作区域照",
      "required": false,
      "condition": true,
      "maxLength": 64,
      "kind": "material",
      "description": "scene_type字段含有线下场景时必填；通过[图片上传接口](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)上传材料；文件类型：F24",
      "group": "经营资料"
    },
    {
      "name": "store_cashier_desk_pic",
      "label": "店铺收银台/公司前台照",
      "required": false,
      "condition": true,
      "maxLength": 64,
      "kind": "material",
      "description": "scene_type字段含有线下场景时必填；通过[图片上传接口](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)上传材料；文件类型：F105",
      "group": "经营资料"
    },
    {
      "name": "remarks",
      "label": "备注",
      "required": false,
      "condition": false,
      "maxLength": 300,
      "kind": "text",
      "description": "备注内容",
      "group": "主体资料"
    },
    {
      "name": "elec_acct_config",
      "label": "斗拱e账户功能配置",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "jsonObject字符串；用于下级商户配置银行电子账户功能",
      "jsonType": "object",
      "definition": {
        "label": "斗拱e账户功能配置",
        "type": "object",
        "fields": [
          {
            "name": "switch_state",
            "label": "电子账户开关",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 1,
            "description": "电子账户开通总开关；0:关闭 1:开通； 示例值：1",
            "options": [
              {
                "value": "0",
                "label": "关闭"
              },
              {
                "value": "1",
                "label": "开通"
              }
            ]
          },
          {
            "name": "acct_type",
            "label": "账户类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 2,
            "description": "01：中信e管家； 示例值：01",
            "options": [
              {
                "value": "01",
                "label": "中信 e 管家"
              }
            ]
          },
          {
            "name": "cash_fee_party",
            "label": "电子账户取现手续费承担方",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 1,
            "description": "1:总部 2:其他； 示例值：1",
            "options": [
              {
                "value": "1",
                "label": "总部"
              },
              {
                "value": "2",
                "label": "其他"
              }
            ]
          },
          {
            "name": "scene",
            "label": "场景类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 3,
            "description": "必填；与角色类型关联，中信定义的资金类型； 示例值：001"
          },
          {
            "name": "role_type",
            "label": "角色类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 6,
            "description": "必填；与场景关联，中信定义的角色类型； 示例值：001001"
          },
          {
            "name": "elec_acct_sign_seq_id",
            "label": "中信签约短信流水号",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 64,
            "description": "示例值：EMSSBPG2504284593690058431260676"
          },
          {
            "name": "sign_success_flag",
            "label": "签约成功标志",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 1,
            "description": "Y：成功",
            "options": [
              {
                "value": "Y",
                "label": "成功"
              }
            ]
          },
          {
            "name": "elec_card_list",
            "label": "银行卡信息",
            "kind": "json",
            "required": false,
            "condition": false,
            "maxLength": 4096,
            "description": "jsonArray字符串，如果开通斗拱E账户但不提供绑卡信息将无法取现，后续绑卡请调用电子账户绑卡接口",
            "jsonType": "array",
            "definition": {
              "label": "银行卡信息",
              "type": "array",
              "fields": [
                {
                  "name": "prov_id",
                  "label": "银行所在省",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 6,
                  "description": "参考省市区编码表；  示例值：310000"
                },
                {
                  "name": "area_id",
                  "label": "银行所在市",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 6,
                  "description": "参考省市区编码表；  示例值：310100"
                },
                {
                  "name": "branch_code",
                  "label": "支行联行号",
                  "kind": "text",
                  "required": true,
                  "condition": false,
                  "maxLength": 12,
                  "description": "参考：银行支行编码； 示例值：102290026507"
                },
                {
                  "name": "branch_name",
                  "label": "支行名称",
                  "kind": "text",
                  "required": true,
                  "condition": false,
                  "maxLength": 64,
                  "description": "参考：银行支行编码； 示例值：102290026507"
                },
                {
                  "name": "card_name",
                  "label": "账户名称",
                  "kind": "text",
                  "required": true,
                  "condition": false,
                  "maxLength": 128,
                  "description": "银行卡对应的户名； 示例值：上海汇付支付有限公司"
                },
                {
                  "name": "card_no",
                  "label": "银行账号",
                  "kind": "text",
                  "required": true,
                  "condition": false,
                  "maxLength": 32,
                  "description": "示例值：98140008801800008888"
                },
                {
                  "name": "card_type",
                  "label": "银行账户类型",
                  "kind": "text",
                  "required": true,
                  "condition": false,
                  "maxLength": 1,
                  "description": "0:对公， 1:对私法人，仅限个体工商户； 示例值：0",
                  "options": [
                    {
                      "value": "0",
                      "label": "对公账户"
                    },
                    {
                      "value": "1",
                      "label": "对私法人账户"
                    }
                  ]
                },
                {
                  "name": "default_cash_flag",
                  "label": "默认卡标识",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 1,
                  "description": "0：非默认卡 1：默认卡(不填，默认为0)； 示例值：0",
                  "options": [
                    {
                      "value": "0",
                      "label": "非默认卡"
                    },
                    {
                      "value": "1",
                      "label": "默认卡"
                    }
                  ]
                }
              ]
            }
          }
        ]
      },
      "group": "结算资料"
    },
    {
      "name": "share_holder_info_list",
      "label": "股东信息",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "jsonArray字符串；全域资金业务新网银行必填",
      "jsonType": "array",
      "definition": {
        "label": "股东信息",
        "type": "array",
        "fields": [
          {
            "name": "name",
            "label": "股东姓名",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 32,
            "description": "示例值：张三"
          },
          {
            "name": "cert_type",
            "label": "证件类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 2,
            "description": "参考《自然人证件类型》；支持00~11，以及12:营业执照； 示例值：12",
            "options": [
              {
                "value": "00",
                "label": "身份证"
              },
              {
                "value": "01",
                "label": "护照"
              },
              {
                "value": "02",
                "label": "军官证"
              },
              {
                "value": "03",
                "label": "士兵证"
              },
              {
                "value": "04",
                "label": "回乡证"
              },
              {
                "value": "05",
                "label": "户口本"
              },
              {
                "value": "06",
                "label": "外国护照"
              },
              {
                "value": "07",
                "label": "其他"
              },
              {
                "value": "08",
                "label": "暂住证"
              },
              {
                "value": "09",
                "label": "警官证"
              },
              {
                "value": "10",
                "label": "文职干部证"
              },
              {
                "value": "11",
                "label": "港澳台同胞通行证"
              },
              {
                "value": "12",
                "label": "营业执照"
              }
            ]
          },
          {
            "name": "cert_no",
            "label": "证件号码",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 32,
            "description": "示例值：320926198512025014"
          },
          {
            "name": "cert_validity_type",
            "label": "股东证件有效期类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 1,
            "description": "1:长期有效 0:非长期有效； 示例值：1",
            "options": [
              {
                "value": "0",
                "label": "固定期限"
              },
              {
                "value": "1",
                "label": "长期有效"
              }
            ]
          },
          {
            "name": "cert_begin_date",
            "label": "股东证件有效期起始日",
            "kind": "date",
            "required": true,
            "condition": false,
            "maxLength": 8,
            "description": "格式yyyyMMdd； 示例值：20201223"
          },
          {
            "name": "cert_end_date",
            "label": "证件有效期截止日期",
            "kind": "date",
            "required": false,
            "condition": false,
            "maxLength": 8,
            "description": "格式yyyyMMdd; 非长期有效时必填； 示例值：20301223"
          },
          {
            "name": "mobile_no",
            "label": "股东手机号",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 11,
            "description": "需为11位数字 ； 示例值：18611111111"
          }
        ]
      },
      "group": "主体资料"
    },
    {
      "name": "extended_material_list",
      "label": "扩展资料包",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "jsonArray字符串；根据要求上传补充相关材料",
      "jsonType": "array",
      "definition": {
        "label": "扩展资料包",
        "type": "array",
        "fields": [
          {
            "name": "file_id",
            "label": "材料图片",
            "kind": "material",
            "required": true,
            "condition": false,
            "maxLength": 64,
            "description": "请填写图片file_id，可通过 商户图片上传 接口获取；  示例值：57cc7f00-600a-33ab-b614-6221bbf2e529"
          },
          {
            "name": "file_type",
            "label": "文件类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 64,
            "description": "参见文件类型说明； 示例值：F01"
          }
        ]
      },
      "group": "主体资料"
    },
    {
      "name": "activated_products",
      "label": "产品大类",
      "required": false,
      "condition": false,
      "maxLength": 32,
      "kind": "text",
      "description": "01：一体化收款产品，02：账户与资金产品，03：业财数通产品；不传为空",
      "group": "主体资料"
    },
    {
      "name": "material_card_info",
      "label": "对公卡信息",
      "required": false,
      "condition": true,
      "maxLength": 4096,
      "kind": "json",
      "description": "jsonObject字符串；商户对公账户信息配置，当非个体工商户的企业商户，card_info选择对私结算（含法人、非法人）时，需补充对公同名账户信息，包括对公账户证明图片信息，通过图片上传接口上传材料；文件类型：F08",
      "jsonType": "object",
      "definition": {
        "label": "对公卡信息",
        "type": "object",
        "fields": [
          {
            "name": "card_name",
            "label": "账户名称",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 128,
            "description": "账户名必须与营业执照名称一致"
          },
          {
            "name": "card_no",
            "label": "银行账号",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 32,
            "description": "对公银行账号"
          },
          {
            "name": "prov_id",
            "label": "银行所在省",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 6,
            "description": "参考省市区编码表；  示例值：310000"
          },
          {
            "name": "area_id",
            "label": "银行所在市",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 6,
            "description": "参考省市区编码表；  示例值：310100"
          },
          {
            "name": "branch_code",
            "label": "支行联行号",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 8,
            "description": "参考：银行支行编码； 示例值：102290026507"
          }
        ]
      },
      "group": "结算资料"
    }
  ],
  "INDV": [
    {
      "name": "reg_name",
      "label": "商户名",
      "required": true,
      "condition": false,
      "maxLength": 32,
      "kind": "text",
      "description": "商户名称，个人类商户为负责人姓名",
      "group": "主体资料"
    },
    {
      "name": "short_name",
      "label": "商户简称",
      "required": false,
      "condition": false,
      "maxLength": 32,
      "kind": "text",
      "description": "最少4个字符；会展示在消费账单上",
      "group": "主体资料"
    },
    {
      "name": "mcc",
      "label": "所属行业",
      "required": true,
      "condition": false,
      "maxLength": 7,
      "kind": "text",
      "description": "参考[汇付MCC编码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_hfmccbm)",
      "group": "经营资料"
    },
    {
      "name": "scene_type",
      "label": "场景类型",
      "required": true,
      "condition": false,
      "maxLength": 8,
      "kind": "text",
      "description": "ONLINE：线上场景，OFFLINE：线下场景，ALL：线上线下",
      "options": [
        {
          "value": "ONLINE",
          "label": "线上经营"
        },
        {
          "value": "OFFLINE",
          "label": "线下经营"
        },
        {
          "value": "ALL",
          "label": "线上及线下"
        }
      ],
      "group": "经营资料"
    },
    {
      "name": "prov_id",
      "label": "经营省",
      "required": false,
      "condition": false,
      "maxLength": 6,
      "kind": "text",
      "description": "参考[地区码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm)，",
      "group": "经营资料"
    },
    {
      "name": "area_id",
      "label": "经营市",
      "required": false,
      "condition": false,
      "maxLength": 6,
      "kind": "text",
      "description": "参考[地区码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm)，",
      "group": "经营资料"
    },
    {
      "name": "district_id",
      "label": "经营区",
      "required": true,
      "condition": false,
      "maxLength": 6,
      "kind": "text",
      "description": "参考[地区码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm)，",
      "group": "经营资料"
    },
    {
      "name": "detail_addr",
      "label": "经营详细地址",
      "required": false,
      "condition": true,
      "maxLength": 256,
      "kind": "text",
      "description": "scene_type字段含有线下场景时必填",
      "group": "经营资料"
    },
    {
      "name": "legal_cert_no",
      "label": "负责人证件号码",
      "required": true,
      "condition": false,
      "maxLength": 32,
      "kind": "text",
      "description": "只支持身份证号",
      "group": "法人及联系人"
    },
    {
      "name": "legal_cert_begin_date",
      "label": "负责人证件有效期开始日期",
      "required": true,
      "condition": false,
      "maxLength": 8,
      "kind": "text",
      "description": "日期格式yyyyMMdd，",
      "group": "法人及联系人"
    },
    {
      "name": "legal_cert_validity_type",
      "label": "负责人证件有效期类型",
      "required": false,
      "condition": false,
      "maxLength": 1,
      "kind": "text",
      "description": "1：长期有效；0：非长期有效",
      "options": [
        {
          "value": "0",
          "label": "固定期限"
        },
        {
          "value": "1",
          "label": "长期有效"
        }
      ],
      "group": "法人及联系人"
    },
    {
      "name": "legal_cert_end_date",
      "label": "负责人证件有效期截止日期",
      "required": true,
      "condition": false,
      "maxLength": 8,
      "kind": "text",
      "description": "日期格式yyyyMMdd",
      "group": "法人及联系人"
    },
    {
      "name": "legal_addr",
      "label": "负责人身份证地址",
      "required": true,
      "condition": false,
      "maxLength": 256,
      "kind": "text",
      "description": "",
      "group": "法人及联系人"
    },
    {
      "name": "legal_cert_back_pic",
      "label": "负责人身份证国徽面",
      "required": true,
      "condition": false,
      "maxLength": 64,
      "kind": "material",
      "description": "涉及文件类型：F41",
      "group": "法人及联系人"
    },
    {
      "name": "legal_cert_front_pic",
      "label": "负责人身份证人像面",
      "required": true,
      "condition": false,
      "maxLength": 64,
      "kind": "material",
      "description": "涉及文件类型：F40",
      "group": "法人及联系人"
    },
    {
      "name": "occupation",
      "label": "负责人职业",
      "required": false,
      "condition": false,
      "maxLength": 2,
      "kind": "text",
      "description": "1A：各类专业,技术人员1B：国家机关,党群组织,企事业单位的负责人1C：办事人员和有关人员1D：商业工作人员，默认1E：服务性工作人员1F：农林牧渔劳动者1G：生产工作,运输工作和部分体力劳动者1H：不便分类的其他劳动者",
      "group": "主体资料"
    },
    {
      "name": "contact_mobile_no",
      "label": "负责人手机号",
      "required": true,
      "condition": false,
      "maxLength": 11,
      "kind": "text",
      "description": "负责人手机号，需为11位数字",
      "group": "法人及联系人"
    },
    {
      "name": "contact_email",
      "label": "负责人电子邮箱",
      "required": true,
      "condition": false,
      "maxLength": 32,
      "kind": "text",
      "description": "负责人电子邮箱，需要带@，遵循邮箱格式",
      "group": "法人及联系人"
    },
    {
      "name": "card_info",
      "label": "结算卡信息配置",
      "required": true,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "商户结算账户信息配置，jsonObject字符串；开通中信E管家结算的银行卡配置在【elec_acct_config】中",
      "jsonType": "object",
      "definition": {
        "label": "结算卡信息配置",
        "type": "object",
        "fields": [
          {
            "name": "card_name",
            "label": "账户名称",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 128,
            "description": "结算账户名，结算银行卡对应的户名； 示例值：张三"
          },
          {
            "name": "card_no",
            "label": "银行账号",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 32,
            "description": "结算银行卡号，不支持贷记卡。为避免资金结算失败，请正确填写；  示例值：98140008801800008888"
          },
          {
            "name": "prov_id",
            "label": "银行所在省",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 6,
            "description": "参考地区码； 示例值：310000"
          },
          {
            "name": "area_id",
            "label": "银行所在市",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 6,
            "description": "参考地区码； 示例值：310100"
          },
          {
            "name": "cert_type",
            "label": "证件类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 2,
            "description": "参见《自然人证件类型》  示例值：00",
            "options": [
              {
                "value": "00",
                "label": "身份证"
              },
              {
                "value": "01",
                "label": "护照"
              },
              {
                "value": "02",
                "label": "军官证"
              },
              {
                "value": "03",
                "label": "士兵证"
              },
              {
                "value": "04",
                "label": "回乡证"
              },
              {
                "value": "05",
                "label": "户口本"
              },
              {
                "value": "06",
                "label": "外国护照"
              },
              {
                "value": "07",
                "label": "其他"
              },
              {
                "value": "08",
                "label": "暂住证"
              },
              {
                "value": "09",
                "label": "警官证"
              },
              {
                "value": "10",
                "label": "文职干部证"
              },
              {
                "value": "11",
                "label": "港澳台同胞通行证"
              },
              {
                "value": "13",
                "label": "外国人居留证"
              },
              {
                "value": "14",
                "label": "台胞证"
              },
              {
                "value": "15",
                "label": "港澳台居住证"
              }
            ]
          },
          {
            "name": "cert_no",
            "label": "证件号码",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 32,
            "description": "如持卡人证件类型为00：身份证，则填写身份证号码； 示例值：310112200001018888 。**系统会做格式校验**；年龄不允许小于18岁且不能大于80岁"
          },
          {
            "name": "cert_validity_type",
            "label": "持卡人证件有效期类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 1,
            "description": "1:长期有效，0:非长期有效； 示例值：0",
            "options": [
              {
                "value": "0",
                "label": "固定期限"
              },
              {
                "value": "1",
                "label": "长期有效"
              }
            ]
          },
          {
            "name": "cert_begin_date",
            "label": "持卡人证件有效期开始",
            "kind": "date",
            "required": true,
            "condition": false,
            "maxLength": 8,
            "description": "日期格式：yyyyMMdd，以北京时间为准； 示例值：20220125"
          },
          {
            "name": "cert_end_date",
            "label": "证件有效期截止日期",
            "kind": "date",
            "required": false,
            "condition": true,
            "maxLength": 8,
            "description": "格式yyyyMMdd，以北京时间为准。 示例值：20220125  当cert_validity_type=0时必填   当cert_validity_type=1时为空"
          },
          {
            "name": "mp",
            "label": "银行预留手机号",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 11,
            "description": "11位数字； 示例值：18611111111"
          },
          {
            "name": "is_settle_default",
            "label": "默认结算卡标志",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "是否为默认结算卡标志；Y:是 N:否(为空默认)； 示例值：Y",
            "options": [
              {
                "value": "Y",
                "label": "是"
              },
              {
                "value": "N",
                "label": "否"
              }
            ]
          }
        ]
      },
      "group": "结算资料"
    },
    {
      "name": "settle_card_front_pic",
      "label": "银行卡卡号面",
      "required": true,
      "condition": false,
      "maxLength": 64,
      "kind": "material",
      "description": "涉及文件类型：F13",
      "group": "结算资料"
    },
    {
      "name": "settle_config",
      "label": "结算规则配置",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "商户结算规则配置，jsonObject格式",
      "jsonType": "object",
      "definition": {
        "label": "结算规则配置",
        "type": "object",
        "fields": [
          {
            "name": "settle_cycle",
            "label": "结算周期",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 2,
            "description": "结算周期； 示例值：T1   D1：下个自然日到账    T1：下个工作日到账  TS:笔笔结算；",
            "options": [
              {
                "value": "D1",
                "label": "下个自然日结算"
              },
              {
                "value": "T1",
                "label": "下个工作日结算"
              },
              {
                "value": "TS",
                "label": "笔笔结算"
              }
            ]
          },
          {
            "name": "min_amt",
            "label": "起结金额",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 14,
            "description": "settle_cycle为TS时不填。账户余额大于等于起结金额才会发起结算。单位元，需保留小数点后两位，取值范围[0.00，99999999999.99]。不设置起结金额请填写0.00； 示例值：1000.00"
          },
          {
            "name": "remained_amt",
            "label": "留存金额",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 14,
            "description": "settle_cycle为TS时不填。该部分资金不会结算。单位元，需保留小数点后两位，取值范围[0.00，99999999999.99]。不设置留存金额请填写0.00； 示例值：1000.00"
          },
          {
            "name": "settle_abstract",
            "label": "结算摘要",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 128,
            "description": "可自定义结算打款备注，不填默认为空；支持配置格式化摘要内容，参见结算配置示例说明； 示例值：汇付商城业务"
          },
          {
            "name": "out_settle_flag",
            "label": "手续费外扣标记",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "手续费外扣标记，外扣时从out_settle_huifuid账户扣手续费，内扣时从结算金额中扣手续费； 1：外扣；2：内扣；不填默认内扣； 示例值：2",
            "options": [
              {
                "value": "1",
                "label": "外扣"
              },
              {
                "value": "2",
                "label": "内扣"
              }
            ]
          },
          {
            "name": "out_settle_huifuid",
            "label": "结算手续费承担方 ID",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 18,
            "description": "结算手续费外扣商户号，填写承担手续费的汇付商户号 当out_settle_flag=1时必填，否则非必填； 示例值：6666000123123123"
          },
          {
            "name": "out_settle_acct_type",
            "label": "结算手续费外扣账户类型",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 2,
            "description": "结算手续费外扣账户类型，不填默认01：基本户 01：基本户，02：现金户，05：充值户 ，09：营销户； 示例值：01",
            "options": [
              {
                "value": "01",
                "label": "基本户"
              },
              {
                "value": "05",
                "label": "充值户"
              },
              {
                "value": "09",
                "label": "营销户"
              }
            ]
          },
          {
            "name": "fixed_ratio",
            "label": "节假日结算手续费率（%）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 6,
            "description": "settle_cycle为D1、TS时必填。单位%，需保留小数点后两位。取值范围[0.00，100.00]，不收费请填写0.00； settle_cycle=T1时，不生效 ；settle_cycle为D1时，遇节假日按此费率结算 ； 示例值：0.05"
          },
          {
            "name": "settle_pattern",
            "label": "结算方式",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 4096,
            "description": "settle_cycle为TS时不填。P0：批次结算 ，P1：定时结算(建议选P0和P2)，P2:批次定时结算，E1:中信E管家 示例值：P1 批次结算指按照指定结算批次号进行资金结算，自定义时间结算是指按照商户指定到账时间进行资金结算。两种结算方式需二选一，不填默认P0：批次结算；",
            "options": [
              {
                "value": "P0",
                "label": "批次结算"
              },
              {
                "value": "P1",
                "label": "定时结算（旧方式）"
              },
              {
                "value": "P2",
                "label": "批次定时结算"
              },
              {
                "value": "E1",
                "label": "中信 E 管家"
              }
            ]
          },
          {
            "name": "settle_batch_no",
            "label": "结算批次号",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 16,
            "description": "settle_cycle为TS时不填。结算方式为P0：批次结算时必填，即将按指定结算批次号进行资金结算； 示例值：100 ；参见结算批次说明"
          },
          {
            "name": "is_priority_receipt",
            "label": "是否优先到账",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "当settle_pattern=P0时选填，不填默认为N，该值在结算那批次号[0-500]间生效  Y：是，N：否， 示例值：Y",
            "options": [
              {
                "value": "Y",
                "label": "是"
              },
              {
                "value": "N",
                "label": "否"
              }
            ]
          },
          {
            "name": "settle_time",
            "label": "自定义结算时间（HHmmss）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 6,
            "description": "settle_cycle为TS时不填。当settle_pattern=P1/P2自定义时间结算时必填；注意：00:00到00:30不能指定； 到账时间，格式：HHmmss； 示例值：103000"
          },
          {
            "name": "constant_amt",
            "label": "节假日结算固定手续费（元）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 15,
            "description": "settle_cycle为D1、TS时必填。单位元，需保留小数点后两位。不收费请填写0.00； settle_cycle结算周期为D1时，遇节假日按此费率结算 ；   示例值：1.00"
          },
          {
            "name": "workday_fixed_ratio",
            "label": "工作日结算手续费率",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 6,
            "description": "settle_cycle为TS时必填。单位%，需保留小数点后两位。取值范围[0.00，100.00]，不填默认为0.00； 示例值：0.05"
          },
          {
            "name": "workday_constant_amt",
            "label": "工作日结算手续费固定金额",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 15,
            "description": "settle_cycle为TS时必填。单位元，需保留小数点后两位。不填默认为0.00； 示例值：1.00"
          }
        ]
      },
      "group": "结算资料"
    },
    {
      "name": "cash_config",
      "label": "取现信息配置",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "商户取现信息配置，jsonArray字符串",
      "jsonType": "array",
      "definition": {
        "label": "取现信息配置",
        "type": "array",
        "fields": [
          {
            "name": "cash_type",
            "label": "取现到账类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 2,
            "description": "T1：下个工作日到账 D1：下个自然日到账  D0：当日到账，当日交易资金当天可取现到账； DM：当日到账，到账资金不包括当天的交易资金；   示例值：T1",
            "options": [
              {
                "value": "D0",
                "label": "当日到账"
              },
              {
                "value": "T1",
                "label": "下个工作日到账"
              },
              {
                "value": "D1",
                "label": "下个自然日到账"
              },
              {
                "value": "DM",
                "label": "当日到账（不含当天交易）"
              }
            ]
          },
          {
            "name": "fix_amt",
            "label": "取现固定手续费（元）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 6,
            "description": "fix_amt与fee_rate至少填写一项， 需保留小数点后两位，不收费请填写0.00； 示例值：1.00  注：当cash_type=D1时为节假日取现手续费"
          },
          {
            "name": "fee_rate",
            "label": "取现手续费率（%）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 6,
            "description": "fix_amt与fee_rate至少填写一项，需保留小数点后两位，取值范围[0.00,100.00]，不收费请填写0.00； 示例值：0.05  注：1、如果fix_amt与fee_rate都填写了则手续费=fix_amt+支付金额\\\\*fee_rate 2、当cash_type=D1时为节假日取现手续费"
          },
          {
            "name": "out_fee_flag",
            "label": "是否交易手续费外扣",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "1:外扣 2:内扣（默认2内扣）；  示例值：2",
            "options": [
              {
                "value": "1",
                "label": "外扣"
              },
              {
                "value": "2",
                "label": "内扣"
              }
            ]
          },
          {
            "name": "out_fee_huifu_id",
            "label": "取现手续费承担方 ID",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 18,
            "description": "手续费外扣时必需指定手续费承担方ID；  示例值：6666000123123123"
          },
          {
            "name": "out_fee_acct_type",
            "label": "交易手续费外扣的账户类型",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 2,
            "description": "01-基本户，02-现金户，05-充值户；不填默认01；  示例值：01",
            "options": [
              {
                "value": "01",
                "label": "基本户"
              },
              {
                "value": "05",
                "label": "充值户"
              }
            ]
          },
          {
            "name": "weekday_fix_amt",
            "label": "工作日取现固定手续费（元）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 6,
            "description": "单位元，需保留小数点后两位。不收费请填写0.00； 示例值：1.00  cash_type=T1时，不生效 ；cash_type取现类型为D1时，遇工作日按此费率结算，若未配置则默认按照节假日手续费计算"
          },
          {
            "name": "weekday_fee_rate",
            "label": "工作日取现手续费率（%）",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 6,
            "description": "单位%，需保留小数点后两位。取值范围[0.00，100.00]，不收费请填写0.00； 示例值：0.05  cash_type=T1时，不生效 ；cash_type取现类型为D1时，遇工作日按此费率结算 ，若未配置则默认按照节假日手续费计算"
          },
          {
            "name": "is_priority_receipt",
            "label": "是否优先到账",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "Y：是 ，N：否。不填，默认值为否。仅在取现类型配置为D1 和 T1 时生效。 示例值：Y",
            "options": [
              {
                "value": "Y",
                "label": "是"
              },
              {
                "value": "N",
                "label": "否"
              }
            ]
          }
        ]
      },
      "group": "主体资料"
    },
    {
      "name": "sms_send_flag",
      "label": "商户通知标识",
      "required": false,
      "condition": false,
      "maxLength": 1,
      "kind": "text",
      "description": "入驻成功后通知商户联系人，M：发送短信通知；E：发送邮件通知；A：短信、邮件都通知；为空：不作通知。",
      "group": "主体资料"
    },
    {
      "name": "login_name",
      "label": "管理员账号",
      "required": false,
      "condition": false,
      "maxLength": 32,
      "kind": "text",
      "description": "管理员账号，用于商户平台登录。全局唯一，支持英文、数字、下划线，区分大小写",
      "group": "主体资料"
    },
    {
      "name": "mer_url",
      "label": "商户主页URL",
      "required": false,
      "condition": false,
      "maxLength": 256,
      "kind": "text",
      "description": "",
      "group": "主体资料"
    },
    {
      "name": "mer_icp",
      "label": "商户ICP备案编号",
      "required": false,
      "condition": true,
      "maxLength": 50,
      "kind": "text",
      "description": "商户ICP备案编号或网站许可证号",
      "group": "主体资料"
    },
    {
      "name": "store_header_pic",
      "label": "店铺门头照",
      "required": false,
      "condition": true,
      "maxLength": 64,
      "kind": "material",
      "description": "scene_type字段含有线下场景时必填；文件类型：F22",
      "group": "经营资料"
    },
    {
      "name": "store_indoor_pic",
      "label": "店铺内景/工作区域照",
      "required": false,
      "condition": true,
      "maxLength": 64,
      "kind": "material",
      "description": "scene_type字段含有线下场景时必填；文件类型：F24",
      "group": "经营资料"
    },
    {
      "name": "store_cashier_desk_pic",
      "label": "店铺收银台/公司前台照",
      "required": false,
      "condition": true,
      "maxLength": 64,
      "kind": "material",
      "description": "scene_type字段含有线下场景时必填；文件类型：F105",
      "group": "经营资料"
    },
    {
      "name": "remarks",
      "label": "备注",
      "required": false,
      "condition": false,
      "maxLength": 300,
      "kind": "text",
      "description": "备注内容",
      "group": "主体资料"
    },
    {
      "name": "elec_acct_config",
      "label": "斗拱e账户功能配置",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "text",
      "description": "用于下级商户开通斗拱E账户功能",
      "definition": {
        "label": "斗拱e账户功能配置",
        "type": "object",
        "fields": [
          {
            "name": "switch_state",
            "label": "电子账户开关",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 1,
            "description": "电子账户开通总开关；0:关闭 1:开通； 示例值：1",
            "options": [
              {
                "value": "0",
                "label": "关闭"
              },
              {
                "value": "1",
                "label": "开通"
              }
            ]
          },
          {
            "name": "acct_type",
            "label": "账户类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 2,
            "description": "01：中信e管家； 示例值：01",
            "options": [
              {
                "value": "01",
                "label": "中信 e 管家"
              }
            ]
          },
          {
            "name": "cash_fee_party",
            "label": "电子账户提现手续费承担方",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 1,
            "description": "1:总部 2:其他； 示例值：1",
            "options": [
              {
                "value": "1",
                "label": "总部"
              },
              {
                "value": "2",
                "label": "其他"
              }
            ]
          },
          {
            "name": "scene",
            "label": "场景类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 3,
            "description": "必填，与角色类型关联，中信定义的资金类型； 示例值：001"
          },
          {
            "name": "role_type",
            "label": "角色类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 6,
            "description": "角色编号必填；与场景关联，中信定义的角色类型； 示例值：001001"
          },
          {
            "name": "elec_card_list",
            "label": "银行卡信息",
            "kind": "json",
            "required": false,
            "condition": false,
            "maxLength": 4096,
            "description": "jsonArray字符串；如果开通斗拱E账户但不提供绑卡信息将无法取现，后续绑卡请调用电子账户绑卡接口",
            "jsonType": "array",
            "definition": {
              "label": "银行卡信息",
              "type": "array",
              "fields": [
                {
                  "name": "prov_id",
                  "label": "银行所在省",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 6,
                  "description": "参考省市区编码表；  示例值：310000"
                },
                {
                  "name": "area_id",
                  "label": "银行所在市",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 6,
                  "description": "参考省市区编码表；  示例值：310100"
                },
                {
                  "name": "branch_code",
                  "label": "支行联行号",
                  "kind": "text",
                  "required": true,
                  "condition": false,
                  "maxLength": 12,
                  "description": "参考：银行支行编码； 示例值：102290026507"
                },
                {
                  "name": "branch_name",
                  "label": "支行名称",
                  "kind": "text",
                  "required": true,
                  "condition": false,
                  "maxLength": 64,
                  "description": "示例值：中国工商银行上海市中山北路支行"
                },
                {
                  "name": "card_name",
                  "label": "账户名称",
                  "kind": "text",
                  "required": true,
                  "condition": false,
                  "maxLength": 128,
                  "description": "银行卡对应的户名； 示例值：上海汇付支付有限公司"
                },
                {
                  "name": "card_no",
                  "label": "银行账号",
                  "kind": "text",
                  "required": true,
                  "condition": false,
                  "maxLength": 32,
                  "description": "示例值：98140008801800008888"
                },
                {
                  "name": "card_type",
                  "label": "卡类型",
                  "kind": "text",
                  "required": true,
                  "condition": false,
                  "maxLength": 1,
                  "description": "0:对公 1:对私法人； 示例值：1",
                  "options": [
                    {
                      "value": "0",
                      "label": "对公账户"
                    },
                    {
                      "value": "1",
                      "label": "对私法人账户"
                    }
                  ]
                },
                {
                  "name": "default_cash_flag",
                  "label": "默认卡标识",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 1,
                  "description": "0：非默认卡 1：默认卡(不填，默认为0)； 示例值：1",
                  "options": [
                    {
                      "value": "0",
                      "label": "非默认卡"
                    },
                    {
                      "value": "1",
                      "label": "默认卡"
                    }
                  ]
                },
                {
                  "name": "mp",
                  "label": "银行预留手机号",
                  "kind": "text",
                  "required": false,
                  "condition": true,
                  "maxLength": 11,
                  "description": "为空取联系人手机号，注意如果联系人非持卡人银行会报错； 示例值:13911111111"
                },
                {
                  "name": "auth_version",
                  "label": "用户授权协议版本号该字段在绑定个人账户时必填",
                  "kind": "text",
                  "required": false,
                  "condition": true,
                  "maxLength": 64,
                  "description": "该字段在绑定个人账户时必填，取值商户自定义。与个人用户签约的电子协议版本号，通过该版本号能够确定协议的具体内容"
                },
                {
                  "name": "auth_no",
                  "label": "用户授权协议号该字段在绑定个人账户时必填",
                  "kind": "text",
                  "required": false,
                  "condition": true,
                  "maxLength": 64,
                  "description": "该字段在绑定个人账户时必填，取值商户自定义。与个人用户签约的授权交易流水号，通过该流水号应能确定电子协议版本号、签约人、签约时间"
                }
              ]
            }
          },
          {
            "name": "elec_acct_sign_seq_id",
            "label": "中信签约短信流水号",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 64,
            "description": "示例值：EMSSBPG2504284593690058431260676"
          },
          {
            "name": "sign_success_flag",
            "label": "签约成功标志",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 1,
            "description": "Y：成功",
            "options": [
              {
                "value": "Y",
                "label": "成功"
              }
            ]
          }
        ]
      },
      "group": "结算资料"
    },
    {
      "name": "extended_material_list",
      "label": "扩展资料包",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "jsonArray字符串；根据要求上传补充相关材料",
      "jsonType": "array",
      "definition": {
        "label": "扩展资料包",
        "type": "array",
        "fields": [
          {
            "name": "file_id",
            "label": "材料图片",
            "kind": "material",
            "required": true,
            "condition": false,
            "maxLength": 64,
            "description": "请填写图片file_id，可通过 商户图片上传 接口获取；  示例值：57cc7f00-600a-33ab-b614-6221bbf2e529"
          },
          {
            "name": "file_type",
            "label": "文件类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 64,
            "description": "参见文件类型说明； 示例值：F01"
          }
        ]
      },
      "group": "主体资料"
    },
    {
      "name": "activated_products",
      "label": "产品大类",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "text",
      "description": "01：一体化收款产品，02：账户与资金产品，03：业财数通产品；不传为空",
      "group": "主体资料"
    }
  ],
  "BUSINESS": [
    {
      "name": "short_name",
      "label": "微信支付宝商户简称",
      "required": false,
      "condition": false,
      "maxLength": 64,
      "kind": "text",
      "description": "企业商户必填，需与商户注册名称全称相关；用于微信、支付宝入驻时上传；注意：微信只支持20个字节，10个汉字",
      "group": "支付业务及协议配置"
    },
    {
      "name": "sign_user_info",
      "label": "签约人",
      "required": false,
      "condition": true,
      "maxLength": 4096,
      "kind": "json",
      "description": "jsonObject字符串；agreement_info中选择电子签约时必填；个人商户填本人信息。",
      "jsonType": "object",
      "definition": {
        "label": "签约人jsonObject字符串",
        "type": "object",
        "fields": [
          {
            "name": "type",
            "label": "签约人类型",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 7,
            "description": "LEGAL-法人，对公结算或对私法人结算时可选法人签约； CONTACT-联系人，对公结算可选联系人（经办人）签约； OTHER-其他，对私非法人结算选“其他”，必须是结算人；  示例值：LEGAL",
            "options": [
              {
                "value": "LEGAL",
                "label": "法人"
              },
              {
                "value": "CONTACT",
                "label": "联系人"
              },
              {
                "value": "OTHER",
                "label": "其他"
              }
            ]
          },
          {
            "name": "name",
            "label": "签约人姓名",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 32,
            "description": "签约人类型=其他，必填； 示例值：张三"
          },
          {
            "name": "cert_no",
            "label": "签约人身份证号",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 32,
            "description": "签约人类型=联系人/其他，必填 ；注意：**签约人会做姓名+身份证+手机号验证，请正确填写**； 示例值：320946195712025082"
          },
          {
            "name": "mobile_no",
            "label": "签约手机号",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 11,
            "description": "签约人类型=法人/其他 ，必填；注意：**签约人会做姓名+身份证+手机号验证，请正确填写**； 示例值：13917463536"
          },
          {
            "name": "email",
            "label": "邮箱",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 32,
            "description": "示例值：example@email.com"
          }
        ]
      },
      "group": "支付业务及协议配置"
    },
    {
      "name": "ali_conf_list",
      "label": "支付宝配置对象",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "jsonArray字符串",
      "jsonType": "array",
      "definition": {
        "label": "支付宝配置对象",
        "type": "array",
        "fields": [
          {
            "name": "pay_scene",
            "label": "支付场景",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 2,
            "description": "1.线下扫码，2.线上扫码，3.非盈利费率（需活动报名）； 示例值：1  如果一次请求配置了多个场景，以第一个类型为默认场景；",
            "options": [
              {
                "value": "1",
                "label": "线下扫码"
              },
              {
                "value": "2",
                "label": "线上扫码"
              }
            ]
          },
          {
            "name": "pay_channel_id",
            "label": "子渠道号",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 32,
            "description": "为空入驻到渠道商默认配置的支付宝渠道号下； 示例值：JP00001"
          },
          {
            "name": "fee_rate",
            "label": "手续费（%）",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 6,
            "description": "数字格式，大于等于0，保留2位小数； 示例值：0.38"
          },
          {
            "name": "fee_min_amt",
            "label": "最低收取手续费（元）",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 6,
            "description": "金额保留2位小数；大于0。需要渠道商开通此功能。 示例值：0.38"
          },
          {
            "name": "is_check_real_name",
            "label": "是否需要实名认证",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "Y-是，业务功能开通成功后使用法人信息发起实名认证申请 ；   N-否；默认为N  示例值：Y",
            "options": [
              {
                "value": "Y",
                "label": "是"
              },
              {
                "value": "N",
                "label": "否"
              }
            ]
          },
          {
            "name": "al_real_name_info",
            "label": "支付宝实名认证资料",
            "kind": "json",
            "required": false,
            "condition": true,
            "maxLength": 4096,
            "description": "is_check_real_name=Y时需要填写；jsonObject字符串  若请求支付宝入驻成功，但实名申请失败需要调用单独的实名接口重新发起实名。",
            "jsonType": "object",
            "definition": {
              "label": "实名认证信息is_check_real_name=Y时需要填写",
              "type": "object",
              "fields": [
                {
                  "name": "finance_institution_flag",
                  "label": "是否金融机构",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 5,
                  "description": "选填，请根据申请主体的实际情况填写 1、若商户主体是金融机构，则填写：true。 2、若商户主体不是金融机构，则填写：false。 若未传入将默认填写：false 3，支付宝实名金融机构需要提供 F236：金融机构许可证图片一 ；F237：金融机构许可证图片二；F238：金融机构许可证图片三；F239：金融机构许可证图片四；F240：金融机构许可证图片五 补充资料填写在extended_material_list对象中； 示例值：true",
                  "options": [
                    {
                      "value": "true",
                      "label": "金融机构"
                    },
                    {
                      "value": "false",
                      "label": "非金融机构"
                    }
                  ]
                },
                {
                  "name": "finance_type",
                  "label": "金融机构类型",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 128,
                  "description": "当主体是金融机构时，必填 金融机构类型需与营业执照/登记证书上一致 BANK_AGENT：银行业, 适用于商业银行、政策性银行、农村合作银行、村镇银行、开发性金融机构等 PAYMENT_AGENT：支付机构, 适用于非银行类支付机构 INSURANCE：保险业, 适用于保险、保险中介、保险代理、保险经纪等保险类业务 TRADE_AND_SETTLE：交易及结算类金融机构, 适用于交易所、登记结算类机构、银行卡清算机构、资金清算中心等 OTHER：其他金融机构, 适用于财务公司、信托公司、金融资产管理公司、金融租赁公司、汽车金融公司、贷款公司、货币经纪公司、消费金融公司、证券业、金融控股公司、股票、期货、货币兑换、小额贷款公司、金融资产管理、担保公司、商业保理公司、典当行、融资租赁公司、财经咨询等其他金融业务；  示例值：BANK_AGENT",
                  "options": [
                    {
                      "value": "BANK_AGENT",
                      "label": "银行业"
                    },
                    {
                      "value": "PAYMENT_AGENT",
                      "label": "支付机构"
                    },
                    {
                      "value": "INSURANCE",
                      "label": "保险业"
                    },
                    {
                      "value": "TRADE_AND_SETTLE",
                      "label": "交易及结算类金融机构"
                    },
                    {
                      "value": "OTHER",
                      "label": "其他金融机构"
                    }
                  ]
                },
                {
                  "name": "cert_type",
                  "label": "主体证书类型",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 64,
                  "description": "企业商户必填 枚举： 统一社会信用代码证书(CERTIFICATE_TYPE_2389) 慈善组织公开募捐资格证书(CERTIFICATE_TYPE_2397) 社会团体法人登记证书(CERTIFICATE_TYPE_2394) 民办非企业单位登记证书(CERTIFICATE_TYPE_2395) 基金会法人登记证书(CERTIFICATE_TYPE_2396) 农民专业合作社法人营业执照(CERTIFICATE_TYPE_2398) 宗教活动场所登记证(CERTIFICATE_TYPE_2399) 其他证书/批文/证明(CERTIFICATE_TYPE_2400) 示例值：CERTIFICATE_TYPE_2389 政府机关/事业单位/其他组织 对应需要补充单位证明函照片 文件类型F46 补充资料填写在extended_material_list对象中； 示例值：CERTIFICATE_TYPE_2395",
                  "options": [
                    {
                      "value": "CERTIFICATE_TYPE_2389",
                      "label": "统一社会信用代码证书"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2397",
                      "label": "慈善组织公开募捐资格证书"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2394",
                      "label": "社会团体法人登记证书"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2395",
                      "label": "民办非企业单位登记证书"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2396",
                      "label": "基金会法人登记证书"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2398",
                      "label": "农民专业合作社法人营业执照"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2399",
                      "label": "宗教活动场所登记证"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2400",
                      "label": "其他证书/批文/证明"
                    }
                  ]
                },
                {
                  "name": "micro_biz_type",
                  "label": "小微经营类型",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 32,
                  "description": "小微经营类型 必填字段 门店场所：MICRO_TYPE_STORE 流动经营/便民服务：MICRO_TYPE_MOBILE 线上商品/服务交易：MICRO_TYPE_ONLINE 个人商户需要填写； 示例值：MICRO_TYPE_STORE  需要提供 F22：店铺门头照图片；F24：店铺内景图片； 补充资料填写在extended_material_list对象中",
                  "options": [
                    {
                      "value": "MICRO_TYPE_STORE",
                      "label": "门店场所"
                    },
                    {
                      "value": "MICRO_TYPE_MOBILE",
                      "label": "流动经营 / 便民服务"
                    },
                    {
                      "value": "MICRO_TYPE_ONLINE",
                      "label": "线上商品 / 服务交易"
                    }
                  ]
                },
                {
                  "name": "special_category_id",
                  "label": "特殊行业id",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 20,
                  "description": "特殊行业必填，参见支付宝商家行业二级类目code 1，支付宝实名特殊行业提供 F150:行业经营许可证资质照片一；F151:行业经营许可证资质照片二；F152:行业经营许可证资质照片三；F153:行业经营许可证资质照片四；F154:行业经营许可证资质照片五；F155:行业经营许可证资质照片六； 补充资料填写在extended_material_list对象中； 示例值：100"
                },
                {
                  "name": "contact_person_info",
                  "label": "联系人信息对象",
                  "kind": "json",
                  "required": false,
                  "condition": false,
                  "maxLength": 4096,
                  "description": "联系人信息对象",
                  "jsonType": "object",
                  "definition": {
                    "label": "联系人信息对象",
                    "type": "object",
                    "fields": [
                      {
                        "name": "name",
                        "label": "联系人姓名",
                        "kind": "text",
                        "required": false,
                        "condition": false,
                        "maxLength": 64,
                        "description": "为空时取企业商户取联系人姓名，个人商户取入驻时填写的名称；示例值：张三"
                      },
                      {
                        "name": "mobile",
                        "label": "联系人手机号",
                        "kind": "text",
                        "required": false,
                        "condition": false,
                        "maxLength": 64,
                        "description": "为空时取企业商户取联系人手机号；示例值：13917353627"
                      },
                      {
                        "name": "id_card_number",
                        "label": "联系人证件号码",
                        "kind": "text",
                        "required": true,
                        "condition": false,
                        "maxLength": 32,
                        "description": "示例值：320926198512053827"
                      }
                    ]
                  }
                },
                {
                  "name": "legal_person_info",
                  "label": "法人身份信息",
                  "kind": "json",
                  "required": false,
                  "condition": false,
                  "maxLength": 4096,
                  "description": "法人身份信息",
                  "jsonType": "object",
                  "definition": {
                    "label": "法人身份信息",
                    "type": "object",
                    "fields": [
                      {
                        "name": "legal_type",
                        "label": "证件持有人类型",
                        "kind": "text",
                        "required": false,
                        "condition": false,
                        "maxLength": 32,
                        "description": "法人：LEGAL，为空时默认选项； 主体类型为企业、个体户、社会组织、小微商户时，必须为经营者/法人。 经办人：SUPER；主体类型为政府机关、事业单位时默认是法人。若因特殊情况，无法提供法人证件时可填经办人类型。 示例值：LEGAL",
                        "options": [
                          {
                            "value": "LEGAL",
                            "label": "法人 / 经营者"
                          },
                          {
                            "value": "SUPER",
                            "label": "经办人"
                          }
                        ]
                      },
                      {
                        "name": "card_type",
                        "label": "证件类型",
                        "kind": "text",
                        "required": false,
                        "condition": false,
                        "maxLength": 32,
                        "description": "枚举值：00:身份证 01:护照 13：港澳居民证 14:台湾居民证； 为空时取开户时法人信息 个体户/企业/事业单位/社会组织：可选择任一证件类型，政府机关、小微商户仅支持身份证类型。 示例值：00",
                        "options": [
                          {
                            "value": "00",
                            "label": "身份证"
                          },
                          {
                            "value": "01",
                            "label": "护照"
                          },
                          {
                            "value": "13",
                            "label": "港澳居民证"
                          },
                          {
                            "value": "14",
                            "label": "台湾居民证"
                          }
                        ]
                      },
                      {
                        "name": "person_name",
                        "label": "姓名",
                        "kind": "text",
                        "required": false,
                        "condition": false,
                        "maxLength": 64,
                        "description": "为空时取开户时法人信息；示例值：李四"
                      },
                      {
                        "name": "card_no",
                        "label": "银行账号",
                        "kind": "text",
                        "required": false,
                        "condition": false,
                        "maxLength": 64,
                        "description": "为空时取开户时法人信息；示例值：233330199001010001"
                      },
                      {
                        "name": "effect_time",
                        "label": "证件生效时间",
                        "kind": "text",
                        "required": false,
                        "condition": false,
                        "maxLength": 32,
                        "description": "为空时取开户时法人信息；示例值：19990101"
                      },
                      {
                        "name": "expire_time",
                        "label": "证件过期时间",
                        "kind": "text",
                        "required": false,
                        "condition": false,
                        "maxLength": 32,
                        "description": "为空时取开户时法人信息；示例值：20001101，长期有效时传“长期”"
                      },
                      {
                        "name": "card_front_img",
                        "label": "证件正面照",
                        "kind": "text",
                        "required": false,
                        "condition": false,
                        "maxLength": 128,
                        "description": "为空时取开户时法人信息，如果开户时未传该字段必填；上送图片上传返回的jfileId；示例值：57cc7f00-600a-33ab-b614-6221bbf2e530"
                      },
                      {
                        "name": "card_back_img",
                        "label": "证件反面照",
                        "kind": "text",
                        "required": false,
                        "condition": false,
                        "maxLength": 128,
                        "description": "为空时取开户时法人信息，如果开户时未传该字段必填；只有身份证类型需要上传反面；上送图片上传返回的jfileId；示例值：57cc7f00-600a-33ab-b614-6221bbf2e530"
                      },
                      {
                        "name": "auth_letter_img",
                        "label": "授权函照片",
                        "kind": "text",
                        "required": false,
                        "condition": false,
                        "maxLength": 128,
                        "description": "上送图片上传返回的jfileId；文件类型F224业务办理授权函；当证件持有人类型为经办人时必须上传。其他情况，无需上传。示例值：57cc7f00-600a-33ab-b614-6221bbf2e530"
                      },
                      {
                        "name": "is_benefit_person",
                        "label": "是否为受益人",
                        "kind": "text",
                        "required": false,
                        "condition": false,
                        "maxLength": 1,
                        "description": "Y-受益人;N-非受益人 默认值：Y；示例值：Y"
                      }
                    ]
                  }
                }
              ]
            }
          },
          {
            "name": "mcc",
            "label": "经营类目（MCC）",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 32,
            "description": "支付宝MCC； 示例值：5411"
          }
        ]
      },
      "group": "支付业务及协议配置"
    },
    {
      "name": "wx_conf_list",
      "label": "微信配置对象",
      "required": false,
      "condition": false,
      "maxLength": 4096,
      "kind": "json",
      "description": "jsonArray格式",
      "jsonType": "array",
      "definition": {
        "label": "微信配置对象",
        "type": "array",
        "fields": [
          {
            "name": "pay_scene",
            "label": "支付场景",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 2,
            "description": "参见《微信支付场景》说明； 示例值：1",
            "options": [
              {
                "value": "2",
                "label": "线下公众号"
              },
              {
                "value": "3",
                "label": "线下小程序"
              },
              {
                "value": "4",
                "label": "线上公众号"
              },
              {
                "value": "5",
                "label": "线上小程序"
              }
            ]
          },
          {
            "name": "mcc",
            "label": "经营类目（MCC）",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 7,
            "description": "参见微信支付宝MCC；个体工商户、小微商户必填；微信暂不支持修改； 示例值：5411  **企业使用fee_rule_id代替原有mcc，mcc可不填**"
          },
          {
            "name": "fee_rule_id",
            "label": "微信费率规则号",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 3,
            "description": "微信费率规则，简称cid。 示例值：758"
          },
          {
            "name": "pay_channel_id",
            "label": "子渠道号",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 32,
            "description": "不填入驻到渠道默认配置的微信渠道号下； 示例值：JP00001"
          },
          {
            "name": "fee_rate",
            "label": "手续费（%）",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 6,
            "description": "数字格式，大于等于0,保留2位小数； 示例值：0.38 ，代表0.38%"
          },
          {
            "name": "fee_min_amt",
            "label": "最低收取手续费（元）",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 6,
            "description": "固定金额保留2位小数；大于0。需要渠道商开通此功能。 示例值：0.38"
          },
          {
            "name": "is_check_real_name",
            "label": "是否需要实名认证",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "Y-是，业务功能开通成功后使用法人信息发起实名认证申请 ； N-否；默认为N ; 示例值：Y",
            "options": [
              {
                "value": "Y",
                "label": "是"
              },
              {
                "value": "N",
                "label": "否"
              }
            ]
          },
          {
            "name": "wx_real_name_info",
            "label": "微信实名认证资料",
            "kind": "json",
            "required": false,
            "condition": true,
            "maxLength": 4096,
            "description": "实名时需要填写 jsonObject字符串  若请求微信入驻成功，但实名申请失败需要调用单独的实名接口重新发起实名。",
            "jsonType": "object",
            "definition": {
              "label": "实名认证信息实名时需要填写 jsonObject字符串 若请求微信入驻成功",
              "type": "object",
              "fields": [
                {
                  "name": "finance_institution_flag",
                  "label": "是否金融机构",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 5,
                  "description": "选填，请根据申请主体的实际情况填写，可参考选择：https://kf.qq.com/faq/220215IrMRZ3220215n6buiU.html 1、若商户主体是金融机构，则填写：true。 2、若商户主体不是金融机构，则填写：false。 若未传入将默认填写：false 3，微信实名金融机构需要提供 F236：金融机构许可证图片一 ；F237：金融机构许可证图片二；F238：金融机构许可证图片三；F239：金融机构许可证图片四；F240：金融机构许可证图片五 补充资料填写在extended_material_list对象中； 示例值：false",
                  "options": [
                    {
                      "value": "true",
                      "label": "金融机构"
                    },
                    {
                      "value": "false",
                      "label": "非金融机构"
                    }
                  ]
                },
                {
                  "name": "finance_type",
                  "label": "金融机构类型",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 128,
                  "description": "当主体是金融机构时，必填 金融机构类型需与营业执照/登记证书上一致，可参考选择金融机构指引： https://kf.qq.com/faq/220215IrMRZ3220215n6buiU.html BANK_AGENT：银行业, 适用于商业银行、政策性银行、农村合作银行、村镇银行、开发性金融机构等 PAYMENT_AGENT：支付机构, 适用于非银行类支付机构 INSURANCE：保险业, 适用于保险、保险中介、保险代理、保险经纪等保险类业务 TRADE_AND_SETTLE：交易及结算类金融机构, 适用于交易所、登记结算类机构、银行卡清算机构、资金清算中心等 OTHER：其他金融机构, 适用于财务公司、信托公司、金融资产管理公司、金融租赁公司、汽车金融公司、贷款公司、货币经纪公司、消费金融公司、证券业、金融控股公司、股票、期货、货币兑换、小额贷款公司、金融资产管理、担保公司、商业保理公司、典当行、融资租赁公司、财经咨询等其他金融业务； 示例值：INSURANCE",
                  "options": [
                    {
                      "value": "BANK_AGENT",
                      "label": "银行业"
                    },
                    {
                      "value": "PAYMENT_AGENT",
                      "label": "支付机构"
                    },
                    {
                      "value": "INSURANCE",
                      "label": "保险业"
                    },
                    {
                      "value": "TRADE_AND_SETTLE",
                      "label": "交易及结算类金融机构"
                    },
                    {
                      "value": "OTHER",
                      "label": "其他金融机构"
                    }
                  ]
                },
                {
                  "name": "cert_type",
                  "label": "主体证书类型",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 64,
                  "description": "企业商户必填 CERTIFICATE_TYPE_2388：事业单位法人证书 CERTIFICATE_TYPE_2389：统一社会信用代码证书 CERTIFICATE_TYPE_2394：社会团体法人登记证书 CERTIFICATE_TYPE_2395：民办非企业单位登记证书 CERTIFICATE_TYPE_2396：基金会法人登记证书 CERTIFICATE_TYPE_2399：宗教活动场所登记证 CERTIFICATE_TYPE_2400：其他证书/批文/证明 CERTIFICATE_TYPE_2520：执业许可证/执业证 CERTIFICATE_TYPE_2521：基层群众性自治组织特别法人统一社会信用代码证 CERTIFICATE_TYPE_2522：农村集体经济组织登记证 主体为政府机关/其他组织/事业单位时,F46：单位证明函照片必填 主体为政府机关/其他组织/事业单位时,F45：登记证书必填 补充资料填写在extended_material_list对象中； 示例值：CERTIFICATE_TYPE_2389",
                  "options": [
                    {
                      "value": "CERTIFICATE_TYPE_2388",
                      "label": "事业单位法人证书"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2389",
                      "label": "统一社会信用代码证书"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2394",
                      "label": "社会团体法人登记证书"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2395",
                      "label": "民办非企业单位登记证书"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2396",
                      "label": "基金会法人登记证书"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2399",
                      "label": "宗教活动场所登记证"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2400",
                      "label": "其他证书/批文/证明"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2520",
                      "label": "执业许可证/执业证"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2521",
                      "label": "基层群众性自治组织特别法人统一社会信用代码证"
                    },
                    {
                      "value": "CERTIFICATE_TYPE_2522",
                      "label": "农村集体经济组织登记证"
                    }
                  ]
                },
                {
                  "name": "micro_biz_type",
                  "label": "小微经营类型",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 32,
                  "description": "小微经营类型 必填字段 门店场所：MICRO_TYPE_STORE 流动经营/便民服务：MICRO_TYPE_MOBILE 线上商品/服务交易：MICRO_TYPE_ONLINE 个人商户需要填写； 示例值：MICRO_TYPE_STORE   需要提供 F22：店铺门头照图片；F24：店铺内景图片； 补充资料填写在extended_material_list对象中",
                  "options": [
                    {
                      "value": "MICRO_TYPE_STORE",
                      "label": "门店场所"
                    },
                    {
                      "value": "MICRO_TYPE_MOBILE",
                      "label": "流动经营 / 便民服务"
                    },
                    {
                      "value": "MICRO_TYPE_ONLINE",
                      "label": "线上商品 / 服务交易"
                    }
                  ]
                },
                {
                  "name": "special_category_id",
                  "label": "特殊行业id",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 3,
                  "description": "特殊行业必填，参看微信支付提供的特殊行业id对照表： https://pay.weixin.qq.com/wiki/doc/apiv3/wxpay/applysubject_new/chapter6_1.shtml 1，微信实名特殊行业提供 F150:行业经营许可证资质照片一；F151:行业经营许可证资质照片二；F152:行业经营许可证资质照片三；F153:行业经营许可证资质照片四；F154:行业经营许可证资质照片五；F155:行业经营许可证资质照片六； 补充资料填写在extended_material_list对象中； 示例值：100 ；"
                },
                {
                  "name": "contact_type",
                  "label": "实名联系人类型",
                  "kind": "text",
                  "required": false,
                  "condition": false,
                  "maxLength": 10,
                  "description": "LEGAL：经营者/法人；SUPER：经办人（经商户授权办理微信支付业务的人员），默认：LEGAL 1、主体为“小微/个人卖家”，可选择：LEGAL 2、主体为“个体工商户/企业/政府机关/事业单位/社会组织”，可选择：LEGAL、SUPER 示例值：LEGAL 联系人类型为SUPER时需在extended_material_list文件列表中上传联系人证件正反面照片； F28：联系人身份证正面照； F29：联系人身份证反面照； F33：联系人**护照**人像面； F241：联系人证件照正面，非身份证与护照类型； F242：联系人证件照反面，非身份证类型；",
                  "options": [
                    {
                      "value": "LEGAL",
                      "label": "经营者 / 法人"
                    },
                    {
                      "value": "SUPER",
                      "label": "经办人"
                    }
                  ]
                },
                {
                  "name": "name",
                  "label": "联系人姓名联系人类型contact_type=SUPER时必填。示例值：张三",
                  "kind": "text",
                  "required": false,
                  "condition": true,
                  "maxLength": 64,
                  "description": "联系人类型contact_type=SUPER时必填。示例值：张三"
                },
                {
                  "name": "mobile",
                  "label": "联系人手机号联系人类型contact_type=SUPER时必填。示例值：13917364538",
                  "kind": "text",
                  "required": false,
                  "condition": true,
                  "maxLength": 11,
                  "description": "联系人类型contact_type=SUPER时必填。示例值：13917364538"
                },
                {
                  "name": "contact_id_doc_type",
                  "label": "联系人证件类型",
                  "kind": "text",
                  "required": false,
                  "condition": true,
                  "maxLength": 10,
                  "description": "联系人类型contact_type=SUPER时必填。 枚举值参见《自然人证件类型》说明，示例值：00 个体户/企业/事业单位/社会组织：可选择任一证件类型，政府机关仅支持身份证类型。",
                  "options": [
                    {
                      "value": "00",
                      "label": "身份证"
                    },
                    {
                      "value": "01",
                      "label": "护照"
                    },
                    {
                      "value": "11",
                      "label": "港澳台同胞通行证"
                    },
                    {
                      "value": "13",
                      "label": "外国人居留证"
                    },
                    {
                      "value": "14",
                      "label": "台胞证"
                    },
                    {
                      "value": "15",
                      "label": "港澳台居住证"
                    }
                  ]
                },
                {
                  "name": "id_card_number",
                  "label": "联系人证件号码",
                  "kind": "text",
                  "required": false,
                  "condition": true,
                  "maxLength": 32,
                  "description": "联系人类型contact_type=SUPER时必填。示例值：320936198512035017"
                },
                {
                  "name": "contact_period_begin",
                  "label": "联系人证件生效日期",
                  "kind": "text",
                  "required": false,
                  "condition": true,
                  "maxLength": 20,
                  "description": "联系人类型contact_type=SUPER时必填 格式：yyyy-MM-dd；示例值：2019-06-06"
                },
                {
                  "name": "contact_period_end",
                  "label": "联系人证件到期日期",
                  "kind": "text",
                  "required": false,
                  "condition": true,
                  "maxLength": 20,
                  "description": "联系人类型contact_type=SUPER时必填 格式：yyyy-MM-dd；示例值：2029-06-06 结束时间大于开始时间;若证件有效期为长期，请填写：长期"
                }
              ]
            }
          }
        ]
      },
      "group": "支付业务及协议配置"
    },
    {
      "name": "agreement_info",
      "label": "协议信息实体",
      "required": false,
      "condition": true,
      "maxLength": 4096,
      "kind": "json",
      "description": "jsonObject字符串；[签约协议材料说明](https://cloudpnrcdn.oss-cn-shanghai.aliyuncs.com/opps/api/prod/download_file/kyc/KYC-%E5%95%86%E6%88%B7%E5%90%88%E5%90%8C%E7%AD%BE%E7%BA%A6%E8%A7%84%E5%88%99.xlsx) 若未签署过协议的情况下，调用该接口时必填；若已签署过纸质或电子协议下，调用该接口时必填，且只可以选择纸质或电子协议；若已签署过挂网协议下，调用该接口时，选填。",
      "jsonType": "object",
      "definition": {
        "label": "*协议信息实体*jsonObject字符串",
        "type": "object",
        "fields": [
          {
            "name": "agreement_type",
            "label": "*协议类型*",
            "kind": "text",
            "required": true,
            "condition": false,
            "maxLength": 1,
            "description": "0-电子协议 1-纸质协议 3-挂网协议； 示例值：3",
            "options": [
              {
                "value": "0",
                "label": "电子协议"
              },
              {
                "value": "1",
                "label": "纸质协议"
              },
              {
                "value": "3",
                "label": "挂网协议"
              }
            ]
          },
          {
            "name": "agreement_url",
            "label": "*挂网协议地址*挂网协议必填",
            "kind": "text",
            "required": false,
            "condition": true,
            "maxLength": 256,
            "description": "挂网协议必填；**必须按示例值填写**， 示例值：https://cloudpnrcdn.oss-cn-shanghai.aliyuncs.com/opps/api/prod/download_file/PaymentServiceAgreement.htm ；"
          },
          {
            "name": "agree_begin_date",
            "label": "纸质协议开始日期",
            "kind": "date",
            "required": false,
            "condition": false,
            "maxLength": 8,
            "description": "示例值：20220606 ；"
          },
          {
            "name": "agree_end_date",
            "label": "纸质协议结束日期",
            "kind": "date",
            "required": false,
            "condition": false,
            "maxLength": 8,
            "description": "示例值：20230606 ；要求结束时间大于开始时间；"
          },
          {
            "name": "message_send_type",
            "label": "电子协议签约短信发送标识",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 1,
            "description": "协议类型为电子，业务开通审核通过后发送协议签约短信； 0：发送，默认； 1：不发送；  示例值：1",
            "options": [
              {
                "value": "0",
                "label": "发送签约短信"
              },
              {
                "value": "1",
                "label": "不发送签约短信"
              }
            ]
          },
          {
            "name": "agreement_async_return_url",
            "label": "电子协议异步通知地址",
            "kind": "text",
            "required": false,
            "condition": false,
            "maxLength": 128,
            "description": "示例值：http://service.example.com/to/path"
          }
        ]
      },
      "group": "支付业务及协议配置"
    }
  ],
  "REALNAME": {
    "WX": [
      {
        "name": "owner",
        "label": "经营者/法人是否为受益人",
        "required": false,
        "maxLength": 1,
        "kind": "text",
        "description": "企业开通微信支付时需要填写；Y：是最终受益人；N：非最终受益人(默认)； 示例值：Y",
        "options": [
          {
            "value": "Y",
            "label": "是"
          },
          {
            "value": "N",
            "label": "否"
          }
        ]
      },
      {
        "name": "identification_address",
        "label": "法人证件居住地址",
        "required": false,
        "maxLength": 256,
        "kind": "text",
        "description": "1、主体类型为企业时，需要填写。其他主体类型，无需上传。 2、请按照证件上住址填写，若证件上无住址则按照实际住址填写， 示例值：广东省深圳市南山区xx路xx号xx室 。"
      },
      {
        "name": "ubo_info_list",
        "label": "受益人信息",
        "required": false,
        "maxLength": 8192,
        "kind": "json",
        "description": "jsonArray格式；受益人仅企业需要填写。 若经营者/法人不是最终受益所有人，则需提填写受益所有人信息，最多上传4个。 若经营者/法人是最终受益所有人之一，可在此填写其他受益所有人信息，最多上传3个。",
        "jsonType": "array",
        "definition": {
          "label": "受益人信息",
          "type": "array",
          "fields": [
            {
              "name": "ubo_id_doc_type",
              "label": "受益人证件类型",
              "required": true,
              "maxLength": 10,
              "kind": "text",
              "description": "企业开通微信业务必填；枚举值00：身份证， 01：护照，11：港澳同胞回乡证，12：外国人居留证，13：港澳居民证，14：台湾居民证； 个体户/企业/事业单位/社会组织：可选择任一证件类型，政府机关仅支持身份证类型。 示例值：00"
            },
            {
              "name": "ubo_id_doc_copy",
              "label": "证件正面照片",
              "required": true,
              "maxLength": 64,
              "kind": "material",
              "description": "1、请上传受益人证件的正面照片；企业开通微信业务必填； 2、若证件类型为身份证，请上传人像面照片; 3、请上传彩色照片or彩色扫描件or复印件; 4、开通微信业务时需加盖公章鲜章，可添加“微信支付”相关水印（如微信支付认证） 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529",
              "fileType": "F03"
            },
            {
              "name": "ubo_id_doc_copy_back",
              "label": "证件反面照片",
              "required": false,
              "maxLength": 64,
              "kind": "material",
              "description": "1、请上传受益人证件的反面照片；企业开通微信业务必填； 2、若证件类型为护照，无需上传反面照片; 3、请上传彩色照片or彩色扫描件or复印件; 4、开通微信业务时需加盖公章鲜章，可添加“微信支付”相关水印（如微信支付认证） 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529",
              "fileType": "F02"
            },
            {
              "name": "ubo_id_doc_name",
              "label": "受益人证件姓名",
              "required": true,
              "maxLength": 128,
              "kind": "text",
              "description": "示例值：张三"
            },
            {
              "name": "ubo_id_doc_number",
              "label": "受益人证件号码",
              "required": true,
              "maxLength": 128,
              "kind": "text",
              "description": "示例值：320936198512045029"
            },
            {
              "name": "ubo_id_doc_address",
              "label": "证件居住地址",
              "required": true,
              "maxLength": 256,
              "kind": "text",
              "description": "请按照证件上住址填写，若证件上无住址则按照实际住址填写 示例值：广东省深圳市南山区xx路xx号xx室 。"
            },
            {
              "name": "ubo_period_begin",
              "label": "证件有效期开始时间",
              "required": true,
              "maxLength": 20,
              "kind": "date",
              "description": "格式：yyyyMMdd； 示例值：20190606",
              "valueFormat": "YYYYMMDD"
            },
            {
              "name": "ubo_period_end",
              "label": "证件有效期结束时间",
              "required": true,
              "maxLength": 20,
              "kind": "text",
              "description": "1、格式：yyyyMMdd； 示例值：20290606 ；若证件有效期为长期，请填写：长期； 2、结束时间大于开始时间"
            }
          ]
        }
      },
      {
        "name": "name",
        "label": "联系人姓名",
        "required": true,
        "maxLength": 64,
        "kind": "text",
        "description": "示例值：张三"
      },
      {
        "name": "mobile",
        "label": "联系人手机号",
        "required": true,
        "maxLength": 11,
        "kind": "text",
        "description": "示例值：13917364538"
      },
      {
        "name": "id_card_number",
        "label": "联系人身份证号码",
        "required": true,
        "maxLength": 32,
        "kind": "text",
        "description": "示例值：320936198512035017"
      },
      {
        "name": "contact_type",
        "label": "联系人类型",
        "required": true,
        "maxLength": 10,
        "kind": "text",
        "description": "LEGAL：经营者/法人；SUPER：经办人（经商户授权办理微信支付业务的人员） 1、主体为“小微/个人卖家”，可选择：LEGAL： 2、主体为“个体工商户/企业/政府机关/事业单位/社会组织”，可选择：LEGAL、SUPER 示例值：LEGAL",
        "options": [
          {
            "value": "LEGAL",
            "label": "经营者／法人"
          },
          {
            "value": "SUPER",
            "label": "经办人"
          }
        ]
      },
      {
        "name": "contact_id_doc_type",
        "label": "联系人证件类型",
        "required": false,
        "maxLength": 10,
        "kind": "text",
        "description": "当联系人类型是经办人时，请上传联系人证件类型； 枚举值参见《[自然人证件类型](https://paas.huifu.com/open/doc/api/#/api_ggcsbm?id=%e8%87%aa%e7%84%b6%e4%ba%ba%e8%af%81%e4%bb%b6%e7%b1%bb%e5%9e%8b)》说明， 示例值：00 个体户/企业/事业单位/社会组织：可选择任一证件类型，政府机关仅支持身份证类型。 另外还需上传证件件，见【special_file_info_list】字段说明；"
      },
      {
        "name": "contact_period_begin",
        "label": "联系人证件有效期开始时间",
        "required": false,
        "maxLength": 20,
        "kind": "date",
        "description": "1、当联系人类型是经办人时，请填写证件有效期开始时间; 2、格式：yyyy-MM-dd； 示例值：2019-06-06",
        "valueFormat": "YYYY-MM-DD"
      },
      {
        "name": "contact_period_end",
        "label": "联系人证件有效期结束时间",
        "required": false,
        "maxLength": 20,
        "kind": "text",
        "description": "1、当联系人类型是经办人时，请填写证件有效期结束时间; 2、格式：yyyy-MM-dd； 示例值：2029-06-06 3、结束时间大于开始时间;若证件有效期为长期，请填写：长期"
      },
      {
        "name": "cert_type",
        "label": "证书类型",
        "required": false,
        "maxLength": 64,
        "kind": "text",
        "description": "CERTIFICATE_TYPE_2388：事业单位法人证书 ；仅支持事业单位 CERTIFICATE_TYPE_2389：统一社会信用代码证书 ；政府机关使用此类型 社会组织使用以下类型： CERTIFICATE_TYPE_2389：统一社会信用代码证书 ； CERTIFICATE_TYPE_2394：社会团体法人登记证书 CERTIFICATE_TYPE_2395：民办非企业单位登记证书 CERTIFICATE_TYPE_2396：基金会法人登记证书 CERTIFICATE_TYPE_2399：宗教活动场所登记证 CERTIFICATE_TYPE_2400：其他证书/批文/证明 CERTIFICATE_TYPE_2520：执业许可证/执业证 CERTIFICATE_TYPE_2521：基层群众性自治组织特别法人统一社会信用代码证 CERTIFICATE_TYPE_2522：农村集体经济组织登记证 示例值：CERTIFICATE_TYPE_2389",
        "options": [
          {
            "value": "CERTIFICATE_TYPE_2388",
            "label": "事业单位法人证书"
          },
          {
            "value": "CERTIFICATE_TYPE_2389",
            "label": "统一社会信用代码证书"
          },
          {
            "value": "CERTIFICATE_TYPE_2394",
            "label": "社会团体法人登记证书"
          },
          {
            "value": "CERTIFICATE_TYPE_2395",
            "label": "民办非企业单位登记证书"
          },
          {
            "value": "CERTIFICATE_TYPE_2396",
            "label": "基金会法人登记证书"
          },
          {
            "value": "CERTIFICATE_TYPE_2399",
            "label": "宗教活动场所登记证"
          },
          {
            "value": "CERTIFICATE_TYPE_2400",
            "label": "其他证书/批文/证明"
          },
          {
            "value": "CERTIFICATE_TYPE_2520",
            "label": "执业许可证/执业证"
          },
          {
            "value": "CERTIFICATE_TYPE_2521",
            "label": "基层群众性自治组织特别法人统一社会信用代码证"
          },
          {
            "value": "CERTIFICATE_TYPE_2522",
            "label": "农村集体经济组织登记证"
          }
        ]
      },
      {
        "name": "cert_number",
        "label": "证书编号",
        "required": false,
        "maxLength": 32,
        "kind": "text",
        "description": "各类证书编号，如营业执照编号、事业部单位法人证书等； 示例值：91310230MA1JTWAK00"
      },
      {
        "name": "cert_copy",
        "label": "证书照片",
        "required": false,
        "maxLength": 64,
        "kind": "material",
        "description": "**事业单位**填写，图片上传接口生成的file_id； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529",
        "fileType": "F45"
      },
      {
        "name": "micro_biz_type",
        "label": "小微经营类型",
        "required": false,
        "maxLength": 32,
        "kind": "text",
        "description": "门店场所：MICRO_TYPE_STORE 流动经营/便民服务：MICRO_TYPE_MOBILE 线上商品/服务交易：MICRO_TYPE_ONLINE 示例值：MICRO_TYPE_STORE",
        "options": [
          {
            "value": "MICRO_TYPE_STORE",
            "label": "门店场所"
          },
          {
            "value": "MICRO_TYPE_MOBILE",
            "label": "流动经营／便民服务"
          },
          {
            "value": "MICRO_TYPE_ONLINE",
            "label": "线上商品／服务交易"
          }
        ]
      },
      {
        "name": "store_name",
        "label": "门店名称",
        "required": false,
        "maxLength": 32,
        "kind": "text",
        "description": "32个字符，16个汉字； 示例值：肯德基共富新村店"
      },
      {
        "name": "store_header_copy",
        "label": "门店门头照片",
        "required": false,
        "maxLength": 64,
        "kind": "material",
        "description": "小微商户填写，图片上传接口生成的fileId； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529",
        "fileType": "F22"
      },
      {
        "name": "store_indoor_copy",
        "label": "店内环境照片",
        "required": false,
        "maxLength": 64,
        "kind": "material",
        "description": "小微商户填写，图片上传接口生成的fileId； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529",
        "fileType": "F24"
      },
      {
        "name": "store_address_code",
        "label": "门店省市编码",
        "required": false,
        "maxLength": 16,
        "kind": "text",
        "description": "小微商户填写，请参考[省市区编码表](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm)； 示例值：360400"
      },
      {
        "name": "store_address",
        "label": "门店地址",
        "required": false,
        "maxLength": 128,
        "kind": "text",
        "description": "小微商户填写； 示例值：上海宝山区共富路512号"
      },
      {
        "name": "identification_front_copy",
        "label": "身份证件人像面",
        "required": false,
        "maxLength": 64,
        "kind": "material",
        "description": "小微商户填写，图片上传接口生成的fileId； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529",
        "fileType": "F03"
      },
      {
        "name": "identification_back_copy",
        "label": "身份证件国徽面",
        "required": false,
        "maxLength": 64,
        "kind": "material",
        "description": "小微商户填写，图片上传接口生成的fileId； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529",
        "fileType": "F02"
      },
      {
        "name": "company_prove_copy",
        "label": "单位证明函照片",
        "required": false,
        "maxLength": 64,
        "kind": "material",
        "description": "事业单位填写，图片上传接口生成的fileId； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529",
        "fileType": "F46"
      },
      {
        "name": "finance_institution_flag",
        "label": "是否金融机构",
        "required": false,
        "maxLength": 1,
        "kind": "text",
        "description": "选填，Y/N；默认N； 示例值：N 请根据申请主体的实际情况填写，可参见[微信金融机构接入指引](https://kf.qq.com/faq/220215IrMRZ3220215n6buiU.html)",
        "options": [
          {
            "value": "Y",
            "label": "是"
          },
          {
            "value": "N",
            "label": "否"
          }
        ]
      },
      {
        "name": "finance_type",
        "label": "金融机构类型",
        "required": false,
        "maxLength": 128,
        "kind": "text",
        "description": "当主体是金融机构时，必填；金融机构类型需与营业执照/登记证书上一致，可参见[微信金融机构接入指引](https://kf.qq.com/faq/220215IrMRZ3220215n6buiU.html)。 BANK_AGENT：银行业, 适用于商业银行、政策性银行、农村合作银行、村镇银行、开发性金融机构等； PAYMENT_AGENT：支付机构, 适用于非银行类支付机构； INSURANCE：保险业, 适用于保险、保险中介、保险代理、保险经纪等保险类业务； TRADE_AND_SETTLE：交易及结算类金融机构, 适用于交易所、登记结算类机构、银行卡清算机构、资金清算中心等； OTHER：其他金融机构, 适用于财务公司、信托公司、金融资产管理公司、金融租赁公司、汽车金融公司、贷款公司、货币经纪公司、消费金融公司、证券业、金融控股公司、股票、期货、货币兑换、小额贷款公司、金融资产管理、担保公司、商业保理公司、典当行、融资租赁公司、财经咨询等其他金融业务 示例值：INSURANCE ； 金融机构需上传许可证图片，见【special_file_info_list】字段说明；"
      },
      {
        "name": "category_id",
        "label": "特殊行业Id",
        "required": false,
        "maxLength": 3,
        "kind": "text",
        "description": "特殊行业填写，参看微信支付提供的[特殊行业id对照表](https://pay.weixin.qq.com/wiki/doc/apiv3/wxpay/applysubject_new/chapter6_1.shtml)； 示例值：100"
      },
      {
        "name": "special_file_info_list",
        "label": "文件列表",
        "required": false,
        "maxLength": 8192,
        "kind": "json",
        "description": "jsonArray格式",
        "jsonType": "array",
        "definition": {
          "label": "文件列表",
          "type": "array",
          "fields": [
            {
              "name": "file_type",
              "label": "文件类型",
              "required": true,
              "maxLength": 8,
              "kind": "text",
              "description": "F28：联系人身份证人像面；（联系人是经办人时需要提供，参见下文说明） F29：联系人身份证国徽面；（联系人是经办人时需要提供，参见下文说明） F33：联系人护照人像面；（联系人是经办人时需要提供，参见下文说明） F241：联系人证件照正面，非身份证与护照类型；（联系人是经办人时需要提供，参见下文说明） F242：联系人证件照反面，非身份证类型；（联系人是经办人时需要提供，参见下文说明） F227：微信业务办理授权函；（联系人是经办人时必需提供，参见下文说明） F236：金融机构许可证图片一；（金融机构需提供） F237：金融机构许可证图片二 F238：金融机构许可证图片三 F239：金融机构许可证图片四 F240：金融机构许可证图片五； F150:行业经营许可证资质照片一（特殊行业选填） F151:行业经营许可证资质照片二 F152:行业经营许可证资质照片三 F153:行业经营许可证资质照片四 F154:行业经营许可证资质照片五 F155:行业经营许可证资质照片六 示例值：F28",
              "options": [
                {
                  "value": "F28",
                  "label": "联系人身份证人像面"
                },
                {
                  "value": "F29",
                  "label": "联系人身份证国徽面"
                },
                {
                  "value": "F33",
                  "label": "联系人护照人像面"
                },
                {
                  "value": "F241",
                  "label": "联系人其他证件正面"
                },
                {
                  "value": "F242",
                  "label": "联系人其他证件反面"
                },
                {
                  "value": "F227",
                  "label": "微信业务办理授权函"
                },
                {
                  "value": "F236",
                  "label": "金融机构许可证照片 1"
                },
                {
                  "value": "F237",
                  "label": "金融机构许可证照片 2"
                },
                {
                  "value": "F238",
                  "label": "金融机构许可证照片 3"
                },
                {
                  "value": "F239",
                  "label": "金融机构许可证照片 4"
                },
                {
                  "value": "F240",
                  "label": "金融机构许可证照片 5"
                },
                {
                  "value": "F150",
                  "label": "行业经营资质照片 1"
                },
                {
                  "value": "F151",
                  "label": "行业经营资质照片 2"
                },
                {
                  "value": "F152",
                  "label": "行业经营资质照片 3"
                },
                {
                  "value": "F153",
                  "label": "行业经营资质照片 4"
                },
                {
                  "value": "F154",
                  "label": "行业经营资质照片 5"
                },
                {
                  "value": "F155",
                  "label": "行业经营资质照片 6"
                }
              ]
            },
            {
              "name": "file_id",
              "label": "文件jfileID",
              "required": true,
              "maxLength": 64,
              "kind": "material",
              "description": "图片上传接口生成的fileId； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529"
            }
          ]
        }
      }
    ],
    "ALI": [
      {
        "name": "auth_identity_info",
        "label": "主体信息",
        "required": false,
        "maxLength": 8192,
        "kind": "json",
        "description": "jsonObject字符串",
        "jsonType": "object",
        "definition": {
          "label": "主体信息",
          "type": "object",
          "fields": [
            {
              "name": "business_type",
              "label": "主体类型",
              "required": true,
              "maxLength": 32,
              "kind": "text",
              "description": "枚举定义： 0 - 个人/小微 1 - 政府机构 2 - 国营企业 3 - 私营企业 4 - 外资企业 5 - 个体工商户 6 - 社会组织 7 - 事业单位 示例值：3 ；",
              "options": [
                {
                  "value": "0",
                  "label": "个人／小微"
                },
                {
                  "value": "1",
                  "label": "政府机构"
                },
                {
                  "value": "2",
                  "label": "国营企业"
                },
                {
                  "value": "3",
                  "label": "私营企业"
                },
                {
                  "value": "4",
                  "label": "外资企业"
                },
                {
                  "value": "5",
                  "label": "个体工商户"
                },
                {
                  "value": "6",
                  "label": "社会组织"
                },
                {
                  "value": "7",
                  "label": "事业单位"
                }
              ]
            },
            {
              "name": "finance_institution_flag",
              "label": "是否金融机构",
              "required": false,
              "maxLength": 1,
              "kind": "text",
              "description": "Y-金融机构，N-非金融机构；默认值：N； 示例值：N",
              "options": [
                {
                  "value": "Y",
                  "label": "是"
                },
                {
                  "value": "N",
                  "label": "否"
                }
              ]
            },
            {
              "name": "financial_type",
              "label": "金融机构类型",
              "required": false,
              "maxLength": 32,
              "kind": "text",
              "description": "当主体是金融机构时，必填； 金融机构类型需与营业执照/登记证书上一致。 BANK_AGENT：银行业, 适用于商业银行、政策性银行、农村合作银行、村镇银行、开发性金融机构等； PAYMENT_AGENT：支付机构, 适用于非银行类支付机构； INSURANCE：保险业, 适用于保险、保险中介、保险代理、保险经纪等保险类业务； TRADE_AND_SETTLE：交易及结算类金融机构, 适用于交易所、登记结算类机构、银行卡清算机构、资金清算中心等； OTHER：其他金融机构, 适用于财务公司、信托公司、金融资产管理公司、金融租赁公司、汽车金融公司、贷款公司、货币经纪公司、消费金融公司、证券业、金融控股公司、股票、期货、货币兑换、小额贷款公司、金融资产管理、担保公司、商业保理公司、典当行、融资租赁公司、财经咨询等其他金融业务； 示例值：BANK_AGENT"
            },
            {
              "name": "finance_license_pics",
              "label": "金融机构许可证图片",
              "required": false,
              "maxLength": 350,
              "kind": "text",
              "description": "当主体是金融机构时，必填 上送图片上传返回的jfileId，文件类型F236~F240。最多五张图片使用“,”分隔； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529,57cc7f00-600a-33ab-b614-6221bbf2e530"
            },
            {
              "name": "certificate_type",
              "label": "证照类型",
              "required": false,
              "maxLength": 32,
              "kind": "text",
              "description": "营业执照(BUSINESS_CERT)；登记证书(REGISTER_CERT)； 示例值：BUSINESS_CERT 主体类型为企业/个体户/政府机关/事业单位/社会组织时（1/2/3/4/5/6/7），必填； 主体为政府机关/事业单位/社会组织时（1/6/7），填登记证书； 主体类型为企业/个体户时（2/3/4/5），填营业执照；",
              "options": [
                {
                  "value": "BUSINESS_CERT",
                  "label": "营业执照"
                },
                {
                  "value": "REGISTER_CERT",
                  "label": "登记证书"
                }
              ]
            },
            {
              "name": "certificate_info",
              "label": "登记证书信息",
              "required": false,
              "maxLength": 8192,
              "kind": "json",
              "description": "jsonObject字符串； 主体类型为企业/个体户/政府机关/事业单位/社会组织（1/2/3/4/5/6/7）时必填，**小微商户切勿填写**",
              "jsonType": "object",
              "definition": {
                "label": "登记证书信息",
                "type": "object",
                "fields": [
                  {
                    "name": "cert_type",
                    "label": "登记证书类型**证照类型为登记证书时(certificate_type=REGISTER_CERT)必填**。枚举：统一社会信用代码证书(CERTIFICATE_TYPE_2389)慈善组织公开募捐资格证书(CERTIFICATE_TYPE_2397)社会团体法人登记证书(CERTIFICATE_TYPE_2394)民办非企业单位登记证书(CERTIFICATE_TYPE_2395)基金会法人登记证书(CERTIFICATE_TYPE_2396)农民专业合作社法人营业执照(CERTIFICATE_TYPE_2398)宗教活动场所登记证(CERTIFICATE_TYPE_2399)其他证书/批文/证明(CERTIFICATE_TYPE_2400)示例值：CERTIFICATE_TYPE_2389",
                    "required": true,
                    "maxLength": 32,
                    "kind": "text",
                    "description": "**证照类型为登记证书时(certificate_type=REGISTER_CERT)必填**。枚举： 统一社会信用代码证书(CERTIFICATE_TYPE_2389) 慈善组织公开募捐资格证书(CERTIFICATE_TYPE_2397) 社会团体法人登记证书(CERTIFICATE_TYPE_2394) 民办非企业单位登记证书(CERTIFICATE_TYPE_2395) 基金会法人登记证书(CERTIFICATE_TYPE_2396) 农民专业合作社法人营业执照(CERTIFICATE_TYPE_2398) 宗教活动场所登记证(CERTIFICATE_TYPE_2399) 其他证书/批文/证明(CERTIFICATE_TYPE_2400) 示例值：CERTIFICATE_TYPE_2389",
                    "options": [
                      {
                        "value": "CERTIFICATE_TYPE_2389",
                        "label": "统一社会信用代码证书"
                      },
                      {
                        "value": "CERTIFICATE_TYPE_2397",
                        "label": "慈善组织公开募捐资格证书"
                      },
                      {
                        "value": "CERTIFICATE_TYPE_2394",
                        "label": "社会团体法人登记证书"
                      },
                      {
                        "value": "CERTIFICATE_TYPE_2395",
                        "label": "民办非企业单位登记证书"
                      },
                      {
                        "value": "CERTIFICATE_TYPE_2396",
                        "label": "基金会法人登记证书"
                      },
                      {
                        "value": "CERTIFICATE_TYPE_2398",
                        "label": "农民专业合作社法人营业执照"
                      },
                      {
                        "value": "CERTIFICATE_TYPE_2399",
                        "label": "宗教活动场所登记证"
                      },
                      {
                        "value": "CERTIFICATE_TYPE_2400",
                        "label": "其他证书/批文/证明"
                      }
                    ]
                  },
                  {
                    "name": "cert_number",
                    "label": "证照编号",
                    "required": false,
                    "maxLength": 64,
                    "kind": "text",
                    "description": "示例值：92650109MA79R8E308"
                  },
                  {
                    "name": "cert_copy",
                    "label": "证照图片",
                    "required": false,
                    "maxLength": 128,
                    "kind": "material",
                    "description": "上送图片上传返回的jfileId； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e530",
                    "fileTypeByField": {
                      "name": "cert_type",
                      "whenPresent": "F45",
                      "otherwise": "F07"
                    }
                  },
                  {
                    "name": "cert_merchant_name",
                    "label": "证照商户名称",
                    "required": false,
                    "maxLength": 64,
                    "kind": "text",
                    "description": "示例值：新新饭店"
                  },
                  {
                    "name": "cert_legal_person",
                    "label": "证照法人姓名",
                    "required": false,
                    "maxLength": 64,
                    "kind": "text",
                    "description": "示例值：李四"
                  },
                  {
                    "name": "cert_company_address",
                    "label": "证照注册地址",
                    "required": false,
                    "maxLength": 128,
                    "kind": "text",
                    "description": "示例值：浙江省杭州市西湖区xxx街道xxx门牌号"
                  },
                  {
                    "name": "effect_time",
                    "label": "证照生效时间",
                    "required": false,
                    "maxLength": 32,
                    "kind": "date",
                    "description": "示例值：19990101",
                    "valueFormat": "YYYYMMDD"
                  },
                  {
                    "name": "expire_time",
                    "label": "证照过期时间",
                    "required": false,
                    "maxLength": 32,
                    "kind": "text",
                    "description": "示例值：20201101 ，若证件有效期为长期，请填写：长期"
                  }
                ]
              }
            },
            {
              "name": "company_prove_copy",
              "label": "单位证明函照片",
              "required": false,
              "maxLength": 128,
              "kind": "material",
              "description": "上送图片上传返回的jfileId，文件类型F46。主体类型为政府机关/事业单位时必填； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529",
              "fileType": "F46"
            },
            {
              "name": "support_credentials",
              "label": "辅助证明材料信息",
              "required": false,
              "maxLength": 8192,
              "kind": "json",
              "description": "jsonObject字符串 主体类型为小微商户时，辅助证明材料信息必填",
              "jsonType": "object",
              "definition": {
                "label": "辅助证明材料信息",
                "type": "object",
                "fields": [
                  {
                    "name": "micro_biz_type",
                    "label": "小微经营类型",
                    "required": true,
                    "maxLength": 32,
                    "kind": "text",
                    "description": "门店场所：MICRO_TYPE_STORE 流动经营/便民服务：MICRO_TYPE_MOBILE 示例值：MICRO_TYPE_STORE",
                    "options": [
                      {
                        "value": "MICRO_TYPE_STORE",
                        "label": "门店场所"
                      },
                      {
                        "value": "MICRO_TYPE_MOBILE",
                        "label": "流动经营／便民服务"
                      },
                      {
                        "value": "MICRO_TYPE_ONLINE",
                        "label": "线上商品／服务交易"
                      }
                    ]
                  },
                  {
                    "name": "store_name",
                    "label": "门店名称",
                    "required": true,
                    "maxLength": 64,
                    "kind": "text",
                    "description": "示例值：肯德基共富新村店"
                  },
                  {
                    "name": "province_code",
                    "label": "门店省市编码",
                    "required": true,
                    "maxLength": 32,
                    "kind": "text",
                    "description": "[参考地区码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm) ； 示例值：310000"
                  },
                  {
                    "name": "province",
                    "label": "门店省份",
                    "required": true,
                    "maxLength": 32,
                    "kind": "text",
                    "description": "示例值：浙江省"
                  },
                  {
                    "name": "city_code",
                    "label": "门店市行政区号",
                    "required": true,
                    "maxLength": 32,
                    "kind": "text",
                    "description": "[参考地区码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm) ； 示例值：310100"
                  },
                  {
                    "name": "city",
                    "label": "门店城市",
                    "required": true,
                    "maxLength": 32,
                    "kind": "text",
                    "description": "示例值：杭州市"
                  },
                  {
                    "name": "district_code",
                    "label": "门店街道区号",
                    "required": true,
                    "maxLength": 32,
                    "kind": "text",
                    "description": "[参考地区码](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_dqbm) ； 示例值：310101"
                  },
                  {
                    "name": "district",
                    "label": "门店街道",
                    "required": true,
                    "maxLength": 32,
                    "kind": "text",
                    "description": "最长16个汉字； 示例值：西湖区留下街道"
                  },
                  {
                    "name": "store_address",
                    "label": "门店场所填写门店详细地址",
                    "required": true,
                    "maxLength": 128,
                    "kind": "text",
                    "description": "门店场所填写门店详细地址，流动经营类型填“无”； 示例值：上海宝山区共富路512号"
                  },
                  {
                    "name": "store_door_img",
                    "label": "门店门头照信息或摊位照",
                    "required": false,
                    "maxLength": 128,
                    "kind": "material",
                    "description": "为空时取开户或开业务时上送的门头照片，文件类型F22 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529",
                    "fileType": "F22"
                  },
                  {
                    "name": "store_inner_img",
                    "label": "门店店内照片或者摊位照侧面",
                    "required": false,
                    "maxLength": 128,
                    "kind": "material",
                    "description": "为空时取开户或开业务时上送的店铺内景图片，文件类型F24 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529",
                    "fileType": "F24"
                  }
                ]
              }
            },
            {
              "name": "qualification_info_list",
              "label": "经营许可证",
              "required": false,
              "maxLength": 8192,
              "kind": "json",
              "description": "jsonArray字符串 1、填写特殊行业的经营许可证信息 2、最多填写支持5个行业",
              "jsonType": "array",
              "definition": {
                "label": "经营许可证",
                "type": "array",
                "fields": [
                  {
                    "name": "mcc_code",
                    "label": "行业类目id",
                    "required": true,
                    "maxLength": 20,
                    "kind": "text",
                    "description": "参见[支付宝商家行业二级类目code](https://paas.huifu.com/open/doc/api/#/csfl/api_csfl_zfbmcc)； 示例值：5411"
                  },
                  {
                    "name": "image_list",
                    "label": "行业经营许可证资质照片",
                    "required": true,
                    "maxLength": 400,
                    "kind": "text",
                    "description": "上送图片上传返回的jfileId，一个行业类目下最多上传6张资质照片，文件类型F150~F155。使用“,”分隔 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529,57cc7f00-600a-33ab-b614-6221bbf2e534"
                  }
                ]
              }
            }
          ]
        }
      },
      {
        "name": "legal_person_info",
        "label": "法人身份信息",
        "required": false,
        "maxLength": 8192,
        "kind": "json",
        "description": "jsonObject字符串；为空时取开户时法人信息；",
        "jsonType": "object",
        "definition": {
          "label": "法人身份信息",
          "type": "object",
          "fields": [
            {
              "name": "legal_type",
              "label": "证件持有人类型",
              "required": false,
              "maxLength": 32,
              "kind": "text",
              "description": "法人：LEGAL，为空时默认选项； 主体类型为企业、个体户、社会组织、小微商户时，必须为经营者/法人。 经办人：SUPER；主体类型为政府机关、事业单位时默认是法人。若因特殊情况，无法提供法人证件时可填经办人类型。 示例值：LEGAL ；",
              "options": [
                {
                  "value": "LEGAL",
                  "label": "法人"
                },
                {
                  "value": "SUPER",
                  "label": "经办人"
                }
              ]
            },
            {
              "name": "card_type",
              "label": "证件类型",
              "required": false,
              "maxLength": 2,
              "kind": "text",
              "description": "枚举值： 00:身份证 01:护照 13：港澳居民证 14:台湾居民证； 为空时取开户时法人信息 个体户/企业/事业单位/社会组织：可选择任一证件类型，政府机关、小微商户仅支持身份证类型。 示例值：00",
              "options": [
                {
                  "value": "00",
                  "label": "身份证"
                },
                {
                  "value": "01",
                  "label": "护照"
                },
                {
                  "value": "13",
                  "label": "港澳居民证"
                },
                {
                  "value": "14",
                  "label": "台湾居民证"
                }
              ]
            },
            {
              "name": "person_name",
              "label": "法人姓名",
              "required": false,
              "maxLength": 64,
              "kind": "text",
              "description": "为空时取开户时法人信息； 示例值：李四"
            },
            {
              "name": "card_no",
              "label": "证件号码",
              "required": false,
              "maxLength": 64,
              "kind": "text",
              "description": "为空时取开户时法人信息； 示例值：233330199001010001"
            },
            {
              "name": "effect_time",
              "label": "证件生效时间",
              "required": false,
              "maxLength": 32,
              "kind": "date",
              "description": "为空时取开户时法人信息； 示例值：19990101",
              "valueFormat": "YYYYMMDD"
            },
            {
              "name": "expire_time",
              "label": "证件过期时间",
              "required": false,
              "maxLength": 32,
              "kind": "text",
              "description": "为空时取开户时法人信息； 示例值：20001101 ，长期有效时传“长期”"
            },
            {
              "name": "card_front_img",
              "label": "证件人像面",
              "required": false,
              "maxLength": 128,
              "kind": "material",
              "description": "为空时取开户时法人信息，如果开户时未传该字段必填； 上送[图片上传](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)返回的jfileId； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e530",
              "fileType": "F03"
            },
            {
              "name": "card_back_img",
              "label": "证件国徽面",
              "required": false,
              "maxLength": 128,
              "kind": "material",
              "description": "为空时取开户时法人信息，如果开户时未传该字段必填；只有身份证类型需要上传反面； 上送[图片上传](https://paas.huifu.com/open/doc/api/#/shgl/shjj/api_shjj_shtpsc)返回的jfileId， 示例值：57cc7f00-600a-33ab-b614-6221bbf2e530",
              "fileType": "F02"
            },
            {
              "name": "auth_letter_img",
              "label": "授权函照片",
              "required": false,
              "maxLength": 128,
              "kind": "material",
              "description": "上送图片上传返回的jfileId；文件类型F224业务办理授权函； 当证件持有人类型为经办人时必须上传。其他情况，无需上传。 示例值：57cc7f00-600a-33ab-b614-6221bbf2e530",
              "fileType": "F224"
            },
            {
              "name": "is_benefit_person",
              "label": "是否为受益人",
              "required": false,
              "maxLength": 1,
              "kind": "text",
              "description": "Y-受益人;N-非受益人 默认值：Y； 示例值：Y",
              "options": [
                {
                  "value": "Y",
                  "label": "是"
                },
                {
                  "value": "N",
                  "label": "否"
                }
              ]
            }
          ]
        }
      },
      {
        "name": "contact_person_info",
        "label": "联系人信息",
        "required": true,
        "maxLength": 8192,
        "kind": "json",
        "description": "jsonObject字符串",
        "jsonType": "object",
        "definition": {
          "label": "联系人信息",
          "type": "object",
          "fields": [
            {
              "name": "name",
              "label": "联系人姓名",
              "required": false,
              "maxLength": 64,
              "kind": "text",
              "description": "为空时取企业商户取联系人姓名，个人商户取入驻时填写的名称； 示例值：张三"
            },
            {
              "name": "mobile",
              "label": "联系人手机号",
              "required": false,
              "maxLength": 11,
              "kind": "text",
              "description": "为空时取企业商户取联系人手机号； 示例值：13917353627"
            },
            {
              "name": "id_card_number",
              "label": "联系人身份证号码",
              "required": true,
              "maxLength": 32,
              "kind": "text",
              "description": "示例值：320926198512053827"
            }
          ]
        }
      },
      {
        "name": "ubo_info",
        "label": "受益人信息",
        "required": false,
        "maxLength": 8192,
        "kind": "json",
        "description": "jsonObject字符串；主体为企业，且经营者/法人不是最终受益人，因为受益人是第三方所以必需填写",
        "jsonType": "object",
        "definition": {
          "label": "受益人信息",
          "type": "object",
          "fields": [
            {
              "name": "ubo_id_doc_name",
              "label": "证件姓名",
              "required": true,
              "maxLength": 128,
              "kind": "text",
              "description": "示例值：李四"
            },
            {
              "name": "ubo_id_doc_type",
              "label": "证件类型",
              "required": true,
              "maxLength": 10,
              "kind": "text",
              "description": "枚举值： 00:身份证； 01:护照； 13：港澳居民证； 14:台湾居民证； 示例值：00 个体户/企业/事业单位/社会组织：可选择任一证件类型，政府机关、小微商户仅支持身份证类型。"
            },
            {
              "name": "ubo_id_doc_number",
              "label": "证件号码",
              "required": true,
              "maxLength": 128,
              "kind": "text",
              "description": "示例值：320936198512045029"
            },
            {
              "name": "ubo_period_begin",
              "label": "证件有效期开始时间",
              "required": true,
              "maxLength": 20,
              "kind": "date",
              "description": "格式：yyyyMMdd； 示例值：20190606",
              "valueFormat": "YYYYMMDD"
            },
            {
              "name": "ubo_period_end",
              "label": "证件有效期结束时间",
              "required": true,
              "maxLength": 20,
              "kind": "text",
              "description": "1、格式：yyyyMMdd； 示例值：20290606 ；若证件有效期为长期，请填写：长期； 2、结束时间大于开始时间"
            },
            {
              "name": "ubo_id_doc_copy",
              "label": "证件人像面",
              "required": true,
              "maxLength": 64,
              "kind": "material",
              "description": "上送图片上传返回的jfileId； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e529",
              "fileType": "F03"
            },
            {
              "name": "ubo_id_doc_copy_back",
              "label": "证件国徽面",
              "required": false,
              "maxLength": 64,
              "kind": "material",
              "description": "上送图片上传返回的jfileId，只有身份证类型需要上传反面； 示例值：57cc7f00-600a-33ab-b614-6221bbf2e530",
              "fileType": "F02"
            }
          ]
        }
      }
    ]
  },
  "WX_MERCHANT": [
    {
      "name": "wx_woa_app_id",
      "label": "微信公众号 AppID",
      "required": true,
      "maxLength": 20,
      "kind": "text",
      "scenes": [
        "2",
        "4"
      ]
    },
    {
      "name": "wx_woa_path",
      "label": "微信公众号授权目录（以 / 结尾）",
      "required": true,
      "maxLength": 512,
      "kind": "text",
      "scenes": [
        "2",
        "4"
      ]
    },
    {
      "name": "wx_woa_secret",
      "label": "微信公众号 AppSecret（选填）",
      "required": false,
      "maxLength": 64,
      "kind": "password",
      "scenes": [
        "2",
        "4"
      ]
    },
    {
      "name": "wx_applet_app_id",
      "label": "微信小程序 AppID",
      "required": true,
      "maxLength": 20,
      "kind": "text",
      "scenes": [
        "3",
        "5"
      ]
    },
    {
      "name": "wx_applet_secret",
      "label": "微信小程序 AppSecret（选填）",
      "required": false,
      "maxLength": 64,
      "kind": "password",
      "scenes": [
        "3",
        "5"
      ]
    },
    {
      "name": "bank_channel_no",
      "label": "微信渠道号（选填；须与场景子渠道一致，多子渠道时留空）",
      "required": false,
      "maxLength": 32,
      "kind": "text",
      "scenes": [
        "2",
        "3",
        "4",
        "5"
      ]
    }
  ],
  "version": "huifupay-form-v1"
}',
'huifupay-form-v1', '开户通过后自动办理支付业务、实名与协议，并同步至选定应用');
