-- Auditable, reversible channel-identity governance for customer contacts.
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `nail_customer_channel_binding` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `channel_user_id` bigint NOT NULL,
  `customer_id` bigint NOT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'ACTIVE',
  `version` int NOT NULL DEFAULT 0,
  `bound_reason` varchar(500) NOT NULL DEFAULT '',
  `bound_by` bigint DEFAULT NULL,
  `bound_time` datetime DEFAULT NULL,
  `unbound_reason` varchar(500) NOT NULL DEFAULT '',
  `unbound_by` bigint DEFAULT NULL,
  `unbound_time` datetime DEFAULT NULL,
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL,
  `create_by` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_customer_channel_binding` (`tenant_id`,`channel_user_id`),
  KEY `idx_nail_customer_channel_customer` (`tenant_id`,`customer_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户多渠道身份绑定';

CREATE TABLE IF NOT EXISTS `nail_contact_operation` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `request_hash` char(64) NOT NULL,
  `operation` varchar(32) NOT NULL,
  `channel_user_id` bigint NOT NULL,
  `from_status` varchar(24) NOT NULL,
  `to_status` varchar(24) NOT NULL,
  `source_customer_id` bigint DEFAULT NULL,
  `target_customer_id` bigint DEFAULT NULL,
  `reason` varchar(500) NOT NULL,
  `operator_id` bigint DEFAULT NULL,
  `rollback_of_id` bigint DEFAULT NULL,
  `rolled_back_by_id` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_contact_operation_request` (`tenant_id`,`request_id`),
  UNIQUE KEY `uk_nail_contact_operation_rollback` (`tenant_id`,`rollback_of_id`),
  KEY `idx_nail_contact_operation_contact` (`tenant_id`,`channel_user_id`,`create_time`),
  KEY `idx_nail_contact_operation_customer` (`tenant_id`,`target_customer_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='联系人状态与身份绑定审计';

-- Existing customer profiles retain their original channel identity as the primary binding.
INSERT IGNORE INTO `nail_customer_channel_binding`
(`id`,`tenant_id`,`channel_user_id`,`customer_id`,`status`,`version`,`bound_reason`,`bound_by`,`bound_time`,
 `unbound_reason`,`del_flag`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`)
SELECT cp.channel_user_id, cp.tenant_id, cp.channel_user_id, cp.id, 'ACTIVE', 0,
       '历史客户档案迁移', cp.create_by, COALESCE(cp.create_time, NOW()), '', '0',
       cp.create_dept, cp.create_by, cp.create_time, cp.update_by, cp.update_time
FROM `nail_customer_profile` cp
JOIN `nail_channel_user` cu
  ON cu.tenant_id = cp.tenant_id AND cu.id = cp.channel_user_id AND cu.del_flag = '0'
WHERE cp.del_flag = '0';

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000000403,'联系人列表',2061000000000000400,3,'','','',1,0,'F','0','0','nail:contact:list','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000404,'联系人查询',2061000000000000400,4,'','','',1,0,'F','0','0','nail:contact:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000405,'联系人治理',2061000000000000400,5,'','','',1,0,'F','0','0','nail:contact:manage','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000406,'联系人回滚',2061000000000000400,6,'','','',1,0,'F','0','0','nail:contact:rollback','#',NULL,1,NOW(),NULL,NULL,'');
