-- Source documents and chunk lineage for tenant-scoped RAG ingestion.
CREATE TABLE `nail_knowledge_document` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `request_hash` char(64) NOT NULL,
  `file_name` varchar(255) NOT NULL,
  `mime_type` varchar(120) NOT NULL,
  `file_size` bigint NOT NULL,
  `sha256` char(64) NOT NULL,
  `object_key` varchar(500) NOT NULL,
  `entry_type` varchar(32) NOT NULL,
  `tags_json` json DEFAULT NULL,
  `chunk_count` int NOT NULL DEFAULT 0,
  `character_count` int NOT NULL DEFAULT 0,
  `status` varchar(24) NOT NULL DEFAULT 'IMPORTED',
  `failure_reason` varchar(500) NOT NULL DEFAULT '',
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL,
  `create_by` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_knowledge_document_request` (`tenant_id`,`request_id`),
  KEY `idx_nail_knowledge_document_sha` (`tenant_id`,`sha256`,`del_flag`),
  KEY `idx_nail_knowledge_document_list` (`tenant_id`,`del_flag`,`update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接待知识库源文档';

ALTER TABLE `nail_knowledge_entry`
  ADD COLUMN `document_id` bigint NULL AFTER `request_hash`,
  ADD COLUMN `chunk_index` int NULL AFTER `document_id`,
  ADD COLUMN `chunk_count` int NULL AFTER `chunk_index`,
  ADD COLUMN `source_name` varchar(255) NOT NULL DEFAULT '' AFTER `chunk_count`,
  ADD KEY `idx_nail_knowledge_document_chunks` (`tenant_id`,`document_id`,`chunk_index`);
