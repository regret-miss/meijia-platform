-- Reception eval run persistence: replay results per regression case for trend review.
-- Applied manually like V058; the app degrades gracefully (skips persistence) when this table is absent.
CREATE TABLE `nail_reception_eval_result` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `case_id` bigint NOT NULL,
  `question_masked` text NOT NULL,
  `expected_route` varchar(32) NOT NULL DEFAULT '',
  `actual_route` varchar(32) NULL,
  `route_matched` tinyint(1) NOT NULL DEFAULT 0,
  `reply_similarity` decimal(5,4) NOT NULL DEFAULT 0,
  `passed` tinyint(1) NOT NULL DEFAULT 0,
  `trajectory_violations_json` json NULL,
  `actual_reply_masked` varchar(400) NOT NULL DEFAULT '',
  `latency_ms` bigint NOT NULL DEFAULT 0,
  `error` varchar(100) NOT NULL DEFAULT '',
  `eval_time` datetime NOT NULL,
  `create_dept` bigint NULL,
  `create_by` bigint NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_nail_reception_eval_result_tenant_time` (`tenant_id`,`eval_time`,`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接待回归评测执行结果（路由/相似度/轨迹断言）';