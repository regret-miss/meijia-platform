-- Reviewed knowledge lifecycle. Existing active data remains available but receives explicit lineage.
ALTER TABLE `nail_knowledge_entry`
  ADD COLUMN `owner_id` bigint NULL AFTER `status`,
  ADD COLUMN `reviewer_id` bigint NULL AFTER `owner_id`,
  ADD COLUMN `submitted_time` datetime NULL AFTER `reviewer_id`,
  ADD COLUMN `approved_time` datetime NULL AFTER `submitted_time`,
  ADD COLUMN `effective_time` datetime NULL AFTER `approved_time`,
  ADD COLUMN `expires_time` datetime NULL AFTER `effective_time`,
  ADD COLUMN `revoke_reason` varchar(500) NOT NULL DEFAULT '' AFTER `expires_time`,
  ADD KEY `idx_nail_knowledge_lifecycle` (`tenant_id`,`status`,`effective_time`,`expires_time`);

UPDATE `nail_knowledge_entry`
SET `owner_id` = `create_by`,
    `reviewer_id` = `create_by`,
    `submitted_time` = `create_time`,
    `approved_time` = `create_time`,
    `effective_time` = `create_time`,
    `revoke_reason` = ''
WHERE `del_flag` = '0' AND `status` = 'ACTIVE';

UPDATE `nail_knowledge_entry`
SET `owner_id` = `create_by`,
    `status` = 'REVOKED',
    `revoke_reason` = '迁移原停用知识'
WHERE `del_flag` = '0' AND `status` = 'DISABLED';

ALTER TABLE `nail_knowledge_entry`
  MODIFY COLUMN `status` varchar(24) NOT NULL DEFAULT 'DRAFT';

ALTER TABLE `nail_knowledge_document`
  ADD COLUMN `version` int NOT NULL DEFAULT 1 AFTER `failure_reason`,
  ADD COLUMN `owner_id` bigint NULL AFTER `version`,
  ADD COLUMN `reviewer_id` bigint NULL AFTER `owner_id`,
  ADD COLUMN `submitted_time` datetime NULL AFTER `reviewer_id`,
  ADD COLUMN `approved_time` datetime NULL AFTER `submitted_time`,
  ADD COLUMN `effective_time` datetime NULL AFTER `approved_time`,
  ADD COLUMN `expires_time` datetime NULL AFTER `effective_time`,
  ADD COLUMN `revoke_reason` varchar(500) NOT NULL DEFAULT '' AFTER `expires_time`,
  ADD KEY `idx_nail_knowledge_document_lifecycle` (`tenant_id`,`status`,`effective_time`,`expires_time`);

UPDATE `nail_knowledge_document`
SET `owner_id` = `create_by`,
    `reviewer_id` = `create_by`,
    `submitted_time` = `create_time`,
    `approved_time` = `create_time`,
    `effective_time` = `create_time`,
    `status` = 'ACTIVE',
    `revoke_reason` = ''
WHERE `del_flag` = '0' AND `status` = 'IMPORTED';

UPDATE `nail_knowledge_document`
SET `owner_id` = `create_by`,
    `status` = 'REVOKED',
    `revoke_reason` = '迁移非正常文档'
WHERE `del_flag` = '0' AND `status` <> 'IMPORTED';

ALTER TABLE `nail_knowledge_document`
  MODIFY COLUMN `status` varchar(24) NOT NULL DEFAULT 'DRAFT';

CREATE TABLE `nail_knowledge_governance_transition` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `resource_type` varchar(16) NOT NULL,
  `resource_id` bigint NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `request_hash` char(64) NOT NULL,
  `action` varchar(32) NOT NULL,
  `from_status` varchar(24) NOT NULL,
  `to_status` varchar(24) NOT NULL,
  `resource_version` int NOT NULL,
  `operator_id` bigint NULL,
  `reviewer_id` bigint NULL,
  `expires_time` datetime NULL,
  `reason` varchar(500) NOT NULL DEFAULT '',
  `create_dept` bigint NULL,
  `create_by` bigint NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_knowledge_governance_request` (`tenant_id`,`request_id`),
  KEY `idx_nail_knowledge_governance_resource` (`tenant_id`,`resource_type`,`resource_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识审核与向量治理审计';

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000001005,'知识提交审核',2061000000000001000,5,'','','',1,0,'F','0','0','nail:knowledge:submit','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000001006,'知识审核发布',2061000000000001000,6,'','','',1,0,'F','0','0','nail:knowledge:review','#',NULL,1,NOW(),NULL,NULL,'与知识编辑权限分离'),
(2061000000000001007,'知识向量重建',2061000000000001000,7,'','','',1,0,'F','0','0','nail:knowledge:reindex','#',NULL,1,NOW(),NULL,NULL,'');
