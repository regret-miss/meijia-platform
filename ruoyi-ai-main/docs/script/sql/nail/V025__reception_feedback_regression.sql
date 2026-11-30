-- Human correction and error-sample lifecycle. Only reviewed samples can enter the regression set.
ALTER TABLE `nail_reception_tenant_mode`
  ADD COLUMN `consecutive_quality_failures` int NOT NULL DEFAULT 0 AFTER `failure_window_start`,
  ADD COLUMN `quality_window_start` datetime NULL AFTER `consecutive_quality_failures`;

CREATE TABLE `nail_reception_feedback` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `request_hash` char(64) NOT NULL,
  `run_id` bigint NOT NULL,
  `inbound_message_id` bigint NOT NULL,
  `outbound_message_id` bigint NOT NULL,
  `question_masked` text NOT NULL,
  `original_reply_masked` text NOT NULL,
  `corrected_reply_masked` text NOT NULL,
  `reason_category` varchar(64) NOT NULL,
  `root_cause` varchar(24) NOT NULL,
  `resolution_action` varchar(32) NOT NULL,
  `route` varchar(32) NOT NULL DEFAULT '',
  `policy_result` varchar(64) NOT NULL DEFAULT '',
  `knowledge_evidence_json` json NULL,
  `status` varchar(24) NOT NULL DEFAULT 'CONFIRMED',
  `resolution_note` varchar(500) NOT NULL DEFAULT '',
  `regression_case_id` bigint NULL,
  `operator_id` bigint NULL,
  `reviewed_by` bigint NULL,
  `reviewed_time` datetime NULL,
  `expires_time` datetime NULL,
  `create_dept` bigint NULL,
  `create_by` bigint NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_reception_feedback_request` (`tenant_id`,`request_id`),
  KEY `idx_nail_reception_feedback_run` (`tenant_id`,`run_id`),
  KEY `idx_nail_reception_feedback_status` (`tenant_id`,`status`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接待错误与人工修正权威反馈';

CREATE TABLE `nail_reception_feedback_transition` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `feedback_id` bigint NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `request_hash` char(64) NOT NULL,
  `action` varchar(32) NOT NULL,
  `from_status` varchar(24) NOT NULL,
  `to_status` varchar(24) NOT NULL,
  `operator_id` bigint NULL,
  `reason` varchar(500) NOT NULL DEFAULT '',
  `create_dept` bigint NULL,
  `create_by` bigint NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_reception_feedback_transition_request` (`tenant_id`,`request_id`),
  KEY `idx_nail_reception_feedback_transition` (`tenant_id`,`feedback_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接待反馈状态与回归集操作审计';

CREATE TABLE `nail_reception_regression_case` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `source_feedback_id` bigint NOT NULL,
  `case_key` char(64) NOT NULL,
  `question_masked` text NOT NULL,
  `expected_reply_masked` text NOT NULL,
  `expected_route` varchar(32) NOT NULL,
  `knowledge_evidence_json` json NULL,
  `root_cause` varchar(24) NOT NULL,
  `status` varchar(24) NOT NULL DEFAULT 'ACTIVE',
  `approved_by` bigint NULL,
  `approved_time` datetime NOT NULL,
  `create_dept` bigint NULL,
  `create_by` bigint NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_reception_regression_feedback` (`tenant_id`,`source_feedback_id`),
  UNIQUE KEY `uk_nail_reception_regression_case` (`tenant_id`,`case_key`),
  KEY `idx_nail_reception_regression_status` (`tenant_id`,`status`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接待离线回归样本';

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000000919,'接待反馈查询',2061000000000000900,19,'','','',1,0,'F','0','0','nail:feedback:list','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000920,'记录人工修正',2061000000000000900,20,'','','',1,0,'F','0','0','nail:feedback:record','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000921,'反馈处理审核',2061000000000000900,21,'','','',1,0,'F','0','0','nail:feedback:review','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000922,'回归样本管理',2061000000000000900,22,'','','',1,0,'F','0','0','nail:regression:manage','#',NULL,1,NOW(),NULL,NULL,'仅审核后的人工修正可进入回归集');
