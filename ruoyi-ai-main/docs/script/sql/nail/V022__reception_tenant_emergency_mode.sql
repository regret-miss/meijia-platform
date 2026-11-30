-- Per-tenant emergency model degradation. Automatic recovery is intentionally forbidden.
CREATE TABLE `nail_reception_tenant_mode` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `mode` varchar(24) NOT NULL DEFAULT 'NORMAL',
  `reason` varchar(500) NOT NULL DEFAULT '',
  `automatic` tinyint(1) NOT NULL DEFAULT 0,
  `consecutive_model_failures` int NOT NULL DEFAULT 0,
  `failure_window_start` datetime NULL,
  `triggered_time` datetime NULL,
  `recovered_time` datetime NULL,
  `version` int NOT NULL DEFAULT 1,
  `create_dept` bigint NULL,
  `create_by` bigint NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_reception_tenant_mode` (`tenant_id`),
  KEY `idx_nail_reception_tenant_mode_status` (`mode`,`update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户接待紧急降级状态';

CREATE TABLE `nail_reception_tenant_mode_transition` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `request_hash` char(64) NOT NULL,
  `from_mode` varchar(24) NOT NULL,
  `to_mode` varchar(24) NOT NULL,
  `reason` varchar(500) NOT NULL,
  `automatic` tinyint(1) NOT NULL DEFAULT 0,
  `operator_id` bigint NULL,
  `create_dept` bigint NULL,
  `create_by` bigint NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_reception_mode_transition_request` (`tenant_id`,`request_id`),
  KEY `idx_nail_reception_mode_transition` (`tenant_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户接待降级审计';

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000000914,'接待模式查询',2061000000000000900,14,'','','',1,0,'F','0','0','nail:reception-mode:query','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000915,'接待模式切换',2061000000000000900,15,'','','',1,0,'F','0','0','nail:reception-mode:edit','#',NULL,1,NOW(),NULL,NULL,'人工恢复模型必须记录原因');
