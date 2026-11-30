-- Purpose: replace the V001 external creation projection with the RuoYi monolith model.
-- Prerequisite: V001__nail_p0_schema.sql has been applied exactly once.
-- Locking: RENAME/CREATE/INSERT acquire metadata and write locks; run during maintenance.
-- Rollback: stop the application, drop the new creation tables, and rename
--           nail_creation_task_legacy_v001 back to nail_creation_task.
-- Expected duration: under one minute for an empty pilot database; rehearse with production volume.

SET NAMES utf8mb4;

RENAME TABLE `nail_creation_task` TO `nail_creation_task_legacy_v001`;

CREATE TABLE `nail_creation_task` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `request_hash` char(64) NOT NULL,
  `title` varchar(160) NOT NULL DEFAULT '',
  `task_type` varchar(24) NOT NULL,
  `status` varchar(24) NOT NULL,
  `provider_code` varchar(64) NOT NULL,
  `model_code` varchar(128) NOT NULL DEFAULT '',
  `prompt_raw` text NOT NULL,
  `prompt_compiled` text NOT NULL,
  `prompt_template_version` varchar(64) NOT NULL,
  `aspect_ratio` varchar(16) NOT NULL,
  `resolution` varchar(16) NOT NULL,
  `output_count` int NOT NULL,
  `seed` bigint DEFAULT NULL,
  `creative_mode` varchar(32) NOT NULL,
  `nail_shape` varchar(32) NOT NULL DEFAULT '',
  `finish` varchar(32) NOT NULL DEFAULT '',
  `design_style` varchar(32) NOT NULL DEFAULT '',
  `layout_style` varchar(32) NOT NULL DEFAULT '',
  `trend_preset` varchar(32) NOT NULL DEFAULT '',
  `reference_strategy` varchar(32) NOT NULL DEFAULT '',
  `color_palette` varchar(120) NOT NULL DEFAULT '',
  `operator_id` bigint NOT NULL,
  `started_time` datetime DEFAULT NULL,
  `finished_time` datetime DEFAULT NULL,
  `error_code` varchar(64) NOT NULL DEFAULT '',
  `error_message` varchar(500) NOT NULL DEFAULT '',
  `token_usage` int NOT NULL DEFAULT 0,
  `estimated_cost_cent` int NOT NULL DEFAULT 0,
  `retry_count` int NOT NULL DEFAULT 0,
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL,
  `create_by` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_creation_request` (`tenant_id`, `request_id`),
  KEY `idx_nail_creation_status` (`tenant_id`, `status`, `create_time`),
  KEY `idx_nail_creation_operator` (`tenant_id`, `operator_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='美甲AI创作任务';

INSERT INTO `nail_creation_task` (
  `id`, `tenant_id`, `request_id`, `request_hash`, `title`, `task_type`, `status`,
  `provider_code`, `model_code`, `prompt_raw`, `prompt_compiled`, `prompt_template_version`,
  `aspect_ratio`, `resolution`, `output_count`, `creative_mode`, `operator_id`,
  `error_code`, `error_message`, `create_dept`, `create_by`, `create_time`, `update_by`, `update_time`
)
SELECT
  `id`, `tenant_id`, `request_id`, SHA2(CONCAT('legacy:', `request_id`), 256),
  CONCAT('Migrated creation task ', `id`), 'TEXT_TO_IMAGE',
  CASE WHEN `status` IN ('QUEUED', 'RUNNING', 'SUCCEEDED', 'PARTIAL_SUCCEEDED', 'FAILED', 'CANCELLED')
       THEN `status` ELSE 'FAILED' END,
  'legacy', '', `prompt_summary`, '', 'legacy-v001', '1:1', '2K',
  CASE WHEN `result_count` > 0 THEN LEAST(`result_count`, 2) ELSE 1 END,
  'DESIGN_BOARD', `operator_id`,
  CASE WHEN `failure_reason` = '' THEN '' ELSE 'NAIL_CREATION_LEGACY_FAILURE' END,
  LEFT(`failure_reason`, 500), `create_dept`, `create_by`, `create_time`, `update_by`, `update_time`
FROM `nail_creation_task_legacy_v001`;

CREATE TABLE `nail_creation_result` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `task_id` bigint NOT NULL,
  `object_key` varchar(500) NOT NULL,
  `thumbnail_object_key` varchar(500) NOT NULL DEFAULT '',
  `sha256` char(64) NOT NULL,
  `mime_type` varchar(80) NOT NULL,
  `file_size` bigint NOT NULL DEFAULT 0,
  `width` int NOT NULL DEFAULT 0,
  `height` int NOT NULL DEFAULT 0,
  `score` decimal(5,3) DEFAULT NULL,
  `review_status` varchar(24) NOT NULL DEFAULT 'PENDING',
  `review_note` varchar(500) NOT NULL DEFAULT '',
  `reviewer_id` bigint DEFAULT NULL,
  `review_time` datetime DEFAULT NULL,
  `adopted_style_asset_id` bigint DEFAULT NULL,
  `sort` int NOT NULL DEFAULT 0,
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_by` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_creation_result_sort` (`tenant_id`, `task_id`, `sort`),
  KEY `idx_creation_result_review` (`tenant_id`, `task_id`, `review_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='美甲AI创作逐图结果';

CREATE TABLE `nail_creation_reference` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `task_id` bigint NOT NULL,
  `reference_type` varchar(24) NOT NULL,
  `asset_id` bigint NOT NULL,
  `object_key_snapshot` varchar(500) NOT NULL,
  `copyright_status_snapshot` varchar(32) NOT NULL,
  `sort` int NOT NULL DEFAULT 0,
  `create_by` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_creation_reference` (`tenant_id`, `task_id`, `reference_type`, `asset_id`),
  KEY `idx_creation_reference_task` (`tenant_id`, `task_id`, `sort`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='创作参考资产及版权快照';

CREATE TABLE `nail_style_reference` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `name` varchar(160) NOT NULL,
  `object_key` varchar(500) NOT NULL,
  `copyright_status` varchar(32) NOT NULL,
  `status` varchar(24) NOT NULL DEFAULT 'ACTIVE',
  `sort` int NOT NULL DEFAULT 0,
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_by` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_style_reference_object` (`tenant_id`, `object_key`),
  KEY `idx_style_reference_status` (`tenant_id`, `status`, `sort`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI创作风格母版';

CREATE TABLE `nail_style_asset_audit` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `asset_id` bigint NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `operation` varchar(32) NOT NULL,
  `operator_id` bigint NOT NULL,
  `before_snapshot` json DEFAULT NULL,
  `after_snapshot` json DEFAULT NULL,
  `failure_code` varchar(64) NOT NULL DEFAULT '',
  `failure_reason` varchar(500) NOT NULL DEFAULT '',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_style_asset_audit_request` (`tenant_id`, `request_id`, `operation`),
  KEY `idx_style_asset_audit_asset` (`tenant_id`, `asset_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='款式资产变更审计';

-- Verification (run by the migration pipeline and archive the output):
-- SHOW CREATE TABLE nail_creation_task;
-- SHOW CREATE TABLE nail_creation_result;
-- SHOW INDEX FROM nail_creation_task;
-- SHOW INDEX FROM nail_creation_result;
