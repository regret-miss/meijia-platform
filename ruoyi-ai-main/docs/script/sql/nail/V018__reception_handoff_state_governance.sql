-- Auditable handoff ownership, SLA, and explicit conversation state transitions.
ALTER TABLE `nail_handoff_task`
  ADD COLUMN `first_response_deadline` datetime NULL AFTER `assignee_id`,
  ADD COLUMN `assigned_time` datetime NULL AFTER `first_response_deadline`,
  ADD COLUMN `escalation_level` int NOT NULL DEFAULT 0 AFTER `assigned_time`,
  ADD COLUMN `escalated_time` datetime NULL AFTER `escalation_level`,
  ADD COLUMN `close_reason` varchar(500) NOT NULL DEFAULT '' AFTER `resolution_note`,
  ADD KEY `idx_nail_handoff_sla` (`tenant_id`,`status`,`first_response_deadline`);

CREATE TABLE `nail_conversation_transition` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `conversation_id` bigint NOT NULL,
  `handoff_task_id` bigint NULL,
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
  UNIQUE KEY `uk_nail_conversation_transition_request` (`tenant_id`,`request_id`),
  KEY `idx_nail_conversation_transition` (`tenant_id`,`conversation_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接待会话状态转换审计';

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000000907,'恢复AI',2061000000000000900,7,'','','',1,0,'F','0','0','nail:conversation:resume','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000908,'关闭会话',2061000000000000900,8,'','','',1,0,'F','0','0','nail:conversation:close','#',NULL,1,NOW(),NULL,NULL,'');
