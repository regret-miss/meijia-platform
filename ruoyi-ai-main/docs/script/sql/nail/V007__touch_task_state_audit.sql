-- Add durable state-transition audit for customer touch tasks.
CREATE TABLE `nail_touch_task_transition` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `task_id` bigint NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `request_hash` char(64) NOT NULL,
  `operation` varchar(32) NOT NULL,
  `from_status` varchar(24) NOT NULL,
  `to_status` varchar(24) NOT NULL,
  `reason` varchar(500) NOT NULL DEFAULT '',
  `operator_id` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_touch_transition_request` (`tenant_id`,`request_id`),
  KEY `idx_nail_touch_transition_task` (`tenant_id`,`task_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户触达任务状态审计';

