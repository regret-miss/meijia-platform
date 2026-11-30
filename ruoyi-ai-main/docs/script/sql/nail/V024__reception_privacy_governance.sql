-- Auditable data-subject export/erasure. Export payloads are short-lived; compliance evidence is irreversible.
CREATE TABLE `nail_data_subject_request` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `request_id` varchar(64) NOT NULL,
  `request_hash` char(64) NOT NULL,
  `channel_user_id` bigint NOT NULL,
  `request_type` varchar(16) NOT NULL,
  `status` varchar(24) NOT NULL,
  `subject_hash` char(64) NOT NULL,
  `reason` varchar(80) NOT NULL DEFAULT '',
  `result_json` mediumtext NULL,
  `resource_counts_json` json NOT NULL,
  `evidence_hash` char(64) NOT NULL,
  `requested_by` bigint NULL,
  `completed_time` datetime NOT NULL,
  `expires_time` datetime NULL,
  `create_dept` bigint NULL,
  `create_by` bigint NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_data_subject_request` (`tenant_id`,`request_id`),
  KEY `idx_nail_data_subject` (`tenant_id`,`channel_user_id`,`create_time`),
  KEY `idx_nail_data_export_expiry` (`request_type`,`status`,`expires_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户数据导出删除与不可逆合规摘要';

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000000916,'客户数据导出',2061000000000000900,16,'','','',1,0,'F','0','0','nail:privacy:export','#',NULL,1,NOW(),NULL,NULL,'不得与删除和审计权限默认捆绑'),
(2061000000000000917,'客户数据删除',2061000000000000900,17,'','','',1,0,'F','0','0','nail:privacy:erase','#',NULL,1,NOW(),NULL,NULL,'高风险操作，必须使用幂等请求标识'),
(2061000000000000918,'隐私合规审计',2061000000000000900,18,'','','',1,0,'F','0','0','nail:privacy:audit','#',NULL,1,NOW(),NULL,NULL,'仅查看不可逆摘要');
