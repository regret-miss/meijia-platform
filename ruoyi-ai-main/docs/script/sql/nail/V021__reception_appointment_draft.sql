-- Controlled appointment drafts with optimistic concurrency, confirmation binding, expiry, and audit.
CREATE TABLE `nail_appointment_draft` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `conversation_id` bigint NOT NULL,
  `customer_id` bigint NULL,
  `service_variant_id` bigint NULL,
  `technician_id` bigint NULL,
  `slot_id` bigint NULL,
  `remark` varchar(500) NOT NULL DEFAULT '',
  `status` varchar(24) NOT NULL,
  `version` int NOT NULL DEFAULT 1,
  `confirmation_hash` char(64) NOT NULL DEFAULT '',
  `expires_time` datetime NOT NULL,
  `appointment_id` bigint NULL,
  `abandon_reason` varchar(500) NOT NULL DEFAULT '',
  `create_dept` bigint NULL,
  `create_by` bigint NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_appointment_draft_conversation` (`tenant_id`,`conversation_id`),
  KEY `idx_nail_appointment_draft_expiry` (`status`,`expires_time`),
  KEY `idx_nail_appointment_draft_appointment` (`tenant_id`,`appointment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接待预约草稿';

CREATE TABLE `nail_appointment_draft_transition` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `draft_id` bigint NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `request_hash` char(64) NOT NULL,
  `action` varchar(32) NOT NULL,
  `from_status` varchar(24) NOT NULL DEFAULT '',
  `to_status` varchar(24) NOT NULL,
  `draft_version` int NOT NULL,
  `confirmation_hash` char(64) NOT NULL DEFAULT '',
  `operator_id` bigint NULL,
  `reason` varchar(500) NOT NULL DEFAULT '',
  `create_dept` bigint NULL,
  `create_by` bigint NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_appointment_draft_transition_request` (`tenant_id`,`request_id`),
  KEY `idx_nail_appointment_draft_transition` (`tenant_id`,`draft_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='预约草稿状态转换审计';

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000000910,'预约草稿查询',2061000000000000900,10,'','','',1,0,'F','0','0','nail:appointment-draft:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000911,'预约草稿编辑',2061000000000000900,11,'','','',1,0,'F','0','0','nail:appointment-draft:edit','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000912,'预约草稿确认',2061000000000000900,12,'','','',1,0,'F','0','0','nail:appointment-draft:confirm','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000913,'预约草稿放弃',2061000000000000900,13,'','','',1,0,'F','0','0','nail:appointment-draft:abandon','#',NULL,1,NOW(),NULL,NULL,'');
