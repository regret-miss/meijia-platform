-- Tenant-scoped reception run and step audit. Raw prompts and full customer text are intentionally excluded.
CREATE TABLE `nail_reception_run` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `conversation_id` bigint NOT NULL,
  `inbound_message_id` bigint NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `status` varchar(24) NOT NULL,
  `route` varchar(32) NOT NULL DEFAULT '',
  `model_code` varchar(128) NOT NULL DEFAULT '',
  `prompt_version` varchar(64) NOT NULL DEFAULT '',
  `started_time` datetime NOT NULL,
  `finished_time` datetime NULL,
  `latency_ms` bigint NULL,
  `input_token` int NOT NULL DEFAULT 0,
  `output_token` int NOT NULL DEFAULT 0,
  `estimated_cost_cent` int NOT NULL DEFAULT 0,
  `handoff_task_id` bigint NULL,
  `failure_code` varchar(64) NOT NULL DEFAULT '',
  `failure_reason` varchar(500) NOT NULL DEFAULT '',
  `trace_id` varchar(64) NOT NULL DEFAULT '',
  `create_dept` bigint NULL,
  `create_by` bigint NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_reception_run_message` (`tenant_id`,`inbound_message_id`),
  UNIQUE KEY `uk_nail_reception_run_request` (`tenant_id`,`request_id`),
  KEY `idx_nail_reception_run_conversation` (`tenant_id`,`conversation_id`,`create_time`),
  KEY `idx_nail_reception_run_status` (`tenant_id`,`status`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接待Agent运行审计';

CREATE TABLE `nail_reception_run_step` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `run_id` bigint NOT NULL,
  `step_no` int NOT NULL,
  `step_type` varchar(32) NOT NULL,
  `capability` varchar(64) NOT NULL DEFAULT '',
  `tool_name` varchar(255) NOT NULL DEFAULT '',
  `input_summary` varchar(255) NOT NULL DEFAULT '',
  `output_summary` varchar(255) NOT NULL DEFAULT '',
  `evidence_json` json NULL,
  `status` varchar(24) NOT NULL,
  `latency_ms` bigint NULL,
  `failure_code` varchar(64) NOT NULL DEFAULT '',
  `create_dept` bigint NULL,
  `create_by` bigint NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_reception_run_step` (`tenant_id`,`run_id`,`step_no`),
  KEY `idx_nail_reception_step_run` (`tenant_id`,`run_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接待Agent运行步骤审计';

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000000909,'运行审计',2061000000000000900,9,'','','',1,0,'F','0','0','nail:reception-run:query','#',NULL,1,NOW(),NULL,NULL,'');
