-- Durable reception inbox, reply idempotency, handoff evidence, and vector lineage.
ALTER TABLE `nail_channel_message`
  ADD COLUMN `external_user_id` varchar(128) NOT NULL DEFAULT '' AFTER `external_message_id`,
  ADD COLUMN `sender_nickname` varchar(128) NOT NULL DEFAULT '' AFTER `external_user_id`,
  ADD COLUMN `conversation_id` bigint NULL AFTER `channel_user_id`,
  ADD COLUMN `reply_to_message_id` bigint NULL AFTER `conversation_id`,
  ADD COLUMN `request_hash` char(64) NOT NULL DEFAULT '' AFTER `request_id`,
  ADD COLUMN `attempt_count` int NOT NULL DEFAULT 0 AFTER `request_hash`,
  ADD COLUMN `max_attempts` int NOT NULL DEFAULT 3 AFTER `attempt_count`,
  ADD COLUMN `next_attempt_time` datetime NULL AFTER `max_attempts`,
  ADD COLUMN `processing_started_time` datetime NULL AFTER `next_attempt_time`,
  ADD COLUMN `processed_time` datetime NULL AFTER `processing_started_time`,
  ADD COLUMN `sent_time` datetime NULL AFTER `processed_time`,
  ADD COLUMN `create_dept` bigint NULL AFTER `failure_reason`,
  ADD COLUMN `create_by` bigint NULL AFTER `create_dept`,
  ADD COLUMN `update_by` bigint NULL AFTER `create_by`,
  ADD COLUMN `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP AFTER `create_time`,
  ADD UNIQUE KEY `uk_nail_channel_reply` (`tenant_id`,`direction`,`reply_to_message_id`),
  ADD UNIQUE KEY `uk_nail_channel_request` (`tenant_id`,`request_id`),
  ADD KEY `idx_nail_message_recovery` (`processed_status`,`next_attempt_time`,`update_time`),
  ADD KEY `idx_nail_message_conversation` (`tenant_id`,`conversation_id`,`create_time`);

ALTER TABLE `nail_handoff_task`
  ADD COLUMN `source_message_id` bigint NULL AFTER `customer_id`,
  ADD COLUMN `request_id` varchar(64) NULL AFTER `source_message_id`,
  ADD COLUMN `request_hash` char(64) NOT NULL DEFAULT '' AFTER `request_id`,
  ADD COLUMN `summary_json` json NULL AFTER `reason`,
  ADD COLUMN `recent_messages_json` json NULL AFTER `summary_json`,
  ADD COLUMN `tools_json` json NULL AFTER `recent_messages_json`,
  ADD COLUMN `create_dept` bigint NULL AFTER `resolution_note`,
  ADD COLUMN `create_by` bigint NULL AFTER `create_dept`,
  ADD COLUMN `update_by` bigint NULL AFTER `create_by`,
  ADD UNIQUE KEY `uk_nail_handoff_source` (`tenant_id`,`conversation_id`,`source_message_id`),
  ADD UNIQUE KEY `uk_nail_handoff_request` (`tenant_id`,`request_id`);

ALTER TABLE `nail_knowledge_entry`
  ADD COLUMN `request_id` varchar(64) NULL AFTER `tenant_id`,
  ADD COLUMN `request_hash` char(64) NOT NULL DEFAULT '' AFTER `request_id`,
  ADD COLUMN `embedding_model` varchar(128) NOT NULL DEFAULT '' AFTER `vector_status`,
  ADD COLUMN `embedding_dimension` int NULL AFTER `embedding_model`,
  ADD COLUMN `indexed_version` int NULL AFTER `embedding_dimension`,
  ADD COLUMN `indexed_time` datetime NULL AFTER `indexed_version`,
  ADD UNIQUE KEY `uk_nail_knowledge_request` (`tenant_id`,`request_id`);
