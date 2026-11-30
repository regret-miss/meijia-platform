-- Normalize legacy contacts and persist only confirmed, revocable customer preferences.
SET NAMES utf8mb4;

UPDATE `nail_channel_user` cu
JOIN `nail_customer_channel_binding` binding
  ON binding.tenant_id = cu.tenant_id
 AND binding.channel_user_id = cu.id
 AND binding.status = 'ACTIVE'
 AND binding.del_flag = '0'
SET cu.status = 'CUSTOMER', cu.update_time = NOW()
WHERE cu.status = 'ACTIVE' AND cu.del_flag = '0';

UPDATE `nail_channel_user` cu
LEFT JOIN `nail_customer_channel_binding` binding
  ON binding.tenant_id = cu.tenant_id
 AND binding.channel_user_id = cu.id
 AND binding.status = 'ACTIVE'
 AND binding.del_flag = '0'
SET cu.status = 'CONTACT', cu.update_time = NOW()
WHERE cu.status = 'ACTIVE' AND cu.del_flag = '0' AND binding.id IS NULL;

UPDATE `nail_channel_user`
SET status = 'BLOCKED', update_time = NOW()
WHERE status = 'INACTIVE' AND del_flag = '0';

CREATE TABLE IF NOT EXISTS `nail_customer_preference` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `customer_id` bigint NOT NULL,
  `preference_key` varchar(64) NOT NULL,
  `preference_value` varchar(500) NOT NULL,
  `source_type` varchar(32) NOT NULL,
  `source_channel` varchar(32) NOT NULL DEFAULT '',
  `source_reference` varchar(128) NOT NULL DEFAULT '',
  `status` varchar(16) NOT NULL DEFAULT 'CONFIRMED',
  `confirmed_by` bigint NOT NULL,
  `confirmed_time` datetime NOT NULL,
  `revoked_by` bigint DEFAULT NULL,
  `revoked_time` datetime DEFAULT NULL,
  `revoke_reason` varchar(500) NOT NULL DEFAULT '',
  `create_request_id` varchar(64) NOT NULL,
  `create_request_hash` char(64) NOT NULL,
  `revoke_request_id` varchar(64) DEFAULT NULL,
  `revoke_request_hash` char(64) DEFAULT NULL,
  `version` int NOT NULL DEFAULT 0,
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL,
  `create_by` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_nail_preference_create_request` (`tenant_id`,`create_request_id`),
  UNIQUE KEY `uk_nail_preference_revoke_request` (`tenant_id`,`revoke_request_id`),
  KEY `idx_nail_preference_customer` (`tenant_id`,`customer_id`,`status`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户明确确认或店员录入的可撤销偏好';

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000000407,'客户偏好查询',2061000000000000400,7,'','','',1,0,'F','0','0','nail:customer:preference:list','#',NULL,1,NOW(),NULL,NULL,''),
(2061000000000000408,'客户偏好管理',2061000000000000400,8,'','','',1,0,'F','0','0','nail:customer:preference:manage','#',NULL,1,NOW(),NULL,NULL,'');
