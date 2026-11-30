-- AI Nail P0 schema for nail_platform.
-- Run through the versioned migration pipeline against an empty nail_platform database.
-- IDs are supplied by RuoYi ASSIGN_ID. All business tables participate in tenant filtering.
SET NAMES utf8mb4;

CREATE TABLE `nail_service` (
  `id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL,
  `service_code` varchar(64) NOT NULL,
  `name` varchar(100) NOT NULL,
  `description` varchar(1000) NOT NULL DEFAULT '',
  `status` char(1) NOT NULL DEFAULT '0',
  `sort` int NOT NULL DEFAULT 0,
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_service_code` (`tenant_id`,`service_code`), KEY `idx_nail_service_status` (`tenant_id`,`status`,`sort`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='美甲到店服务';

CREATE TABLE `nail_service_variant` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `service_id` bigint NOT NULL,
  `name` varchar(100) NOT NULL, `price_cent` int NOT NULL, `duration_minute` int NOT NULL,
  `technician_ids_json` json DEFAULT NULL, `status` char(1) NOT NULL DEFAULT '0', `sort` int NOT NULL DEFAULT 0,
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), KEY `idx_nail_variant_service` (`tenant_id`,`service_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='美甲服务价格与时长变体';

CREATE TABLE `nail_product` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `product_code` varchar(64) NOT NULL,
  `name` varchar(100) NOT NULL, `product_type` varchar(32) NOT NULL, `description` varchar(1000) NOT NULL DEFAULT '',
  `cover_asset_id` bigint DEFAULT NULL, `status` char(1) NOT NULL DEFAULT '0', `sort` int NOT NULL DEFAULT 0,
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_product_code` (`tenant_id`,`product_code`),
  KEY `idx_nail_product_list` (`tenant_id`,`status`,`sort`,`create_time`),
  KEY `idx_nail_product_cover` (`tenant_id`,`cover_asset_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='穿戴甲或零售商品模型';

CREATE TABLE `nail_product_sku` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `product_id` bigint NOT NULL, `sku_code` varchar(64) NOT NULL,
  `name` varchar(100) NOT NULL, `price_cent` int NOT NULL, `stock_quantity` int NOT NULL DEFAULT 0,
  `status` char(1) NOT NULL DEFAULT '0', `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_sku_code` (`tenant_id`,`sku_code`), KEY `idx_nail_sku_product` (`tenant_id`,`product_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='零售商品SKU';

CREATE TABLE `nail_style_asset` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `name` varchar(160) NOT NULL,
  `source_type` varchar(32) NOT NULL, `object_key` varchar(500) NOT NULL, `thumbnail_object_key` varchar(500) NOT NULL DEFAULT '',
  `mime_type` varchar(80) NOT NULL, `file_size` bigint NOT NULL DEFAULT 0, `width` int NOT NULL DEFAULT 0, `height` int NOT NULL DEFAULT 0,
  `category` varchar(64) NOT NULL DEFAULT '', `style` varchar(64) NOT NULL DEFAULT '', `color_family` varchar(64) NOT NULL DEFAULT '',
  `nail_shape` varchar(32) NOT NULL DEFAULT '', `craft` varchar(32) NOT NULL DEFAULT '', `tags_json` json DEFAULT NULL,
  `copyright_status` varchar(32) NOT NULL, `ai_usable` tinyint NOT NULL DEFAULT 0, `source_creation_task_id` varchar(64) NOT NULL DEFAULT '',
  `status` varchar(24) NOT NULL DEFAULT 'ACTIVE', `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_style_object` (`tenant_id`,`object_key`), KEY `idx_nail_style_filter` (`tenant_id`,`status`,`category`,`style`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='RuoYi权威美甲款式资产';

CREATE TABLE `nail_channel_user` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `channel_code` varchar(32) NOT NULL,
  `external_user_id` varchar(128) NOT NULL, `union_id` varchar(128) NOT NULL DEFAULT '', `nickname` varchar(128) NOT NULL DEFAULT '',
  `avatar_url` varchar(500) NOT NULL DEFAULT '', `phone_masked` varchar(64) NOT NULL DEFAULT '', `status` varchar(24) NOT NULL DEFAULT 'ACTIVE',
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_channel_user` (`tenant_id`,`channel_code`,`external_user_id`), KEY `idx_nail_channel_union` (`tenant_id`,`union_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='渠道客户，归属租户';

CREATE TABLE `nail_customer_profile` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `channel_user_id` bigint NOT NULL,
  `name` varchar(100) NOT NULL DEFAULT '', `phone_masked` varchar(64) NOT NULL DEFAULT '', `tags_json` json DEFAULT NULL,
  `preference_json` json DEFAULT NULL, `visit_count` int NOT NULL DEFAULT 0, `consume_total_cent` bigint NOT NULL DEFAULT 0,
  `last_visit_time` datetime DEFAULT NULL, `next_refill_date` date DEFAULT NULL, `dormant_flag` tinyint NOT NULL DEFAULT 0,
  `status` varchar(24) NOT NULL DEFAULT 'ACTIVE', `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_customer_channel` (`tenant_id`,`channel_user_id`), KEY `idx_nail_customer_refill` (`tenant_id`,`next_refill_date`,`dormant_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户经营档案';

CREATE TABLE `nail_schedule_slot` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `technician_id` bigint NOT NULL,
  `start_time` datetime NOT NULL, `end_time` datetime NOT NULL, `capacity` int NOT NULL DEFAULT 1, `booked_count` int NOT NULL DEFAULT 0,
  `status` varchar(24) NOT NULL DEFAULT 'OPEN', `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_slot` (`tenant_id`,`technician_id`,`start_time`), KEY `idx_nail_slot_available` (`tenant_id`,`status`,`start_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技师可预约时段';

CREATE TABLE `nail_appointment` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `request_id` varchar(64) NOT NULL,
  `customer_id` bigint NOT NULL, `technician_id` bigint NOT NULL, `slot_id` bigint NOT NULL, `service_variant_id` bigint NOT NULL,
  `status` varchar(24) NOT NULL, `appointment_time` datetime NOT NULL, `remark` varchar(500) NOT NULL DEFAULT '',
  `cancel_reason` varchar(500) NOT NULL DEFAULT '', `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_appointment_request` (`tenant_id`,`request_id`), KEY `idx_nail_appointment_customer` (`tenant_id`,`customer_id`,`appointment_time`), KEY `idx_nail_appointment_slot` (`tenant_id`,`slot_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='预约订单';

CREATE TABLE `nail_appointment_transition` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `appointment_id` bigint NOT NULL,
  `from_status` varchar(24) NOT NULL, `to_status` varchar(24) NOT NULL, `reason` varchar(500) NOT NULL DEFAULT '',
  `request_id` varchar(64) NOT NULL, `operator_id` bigint NOT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), KEY `idx_nail_appointment_transition` (`tenant_id`,`appointment_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='预约状态转换审计';

CREATE TABLE `nail_waitlist` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `customer_id` bigint NOT NULL, `service_variant_id` bigint NOT NULL,
  `preferred_start_time` datetime DEFAULT NULL, `preferred_end_time` datetime DEFAULT NULL, `status` varchar(24) NOT NULL DEFAULT 'WAITING',
  `notified_time` datetime DEFAULT NULL, `expire_time` datetime DEFAULT NULL, `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), KEY `idx_nail_waitlist_match` (`tenant_id`,`status`,`preferred_start_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='预约候补队列';

CREATE TABLE `nail_checkin` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `appointment_id` bigint NOT NULL, `customer_id` bigint NOT NULL,
  `checkin_time` datetime NOT NULL, `operator_id` bigint NOT NULL, `request_id` varchar(64) NOT NULL, `remark` varchar(500) NOT NULL DEFAULT '',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_checkin_appointment` (`tenant_id`,`appointment_id`), UNIQUE KEY `uk_nail_checkin_request` (`tenant_id`,`request_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='到店核销记录';

CREATE TABLE `nail_consume_log` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `checkin_id` bigint NOT NULL, `appointment_id` bigint NOT NULL, `customer_id` bigint NOT NULL,
  `service_variant_id` bigint DEFAULT NULL, `amount_cent` int NOT NULL, `consumed_time` datetime NOT NULL, `refill_cycle_days` int DEFAULT NULL,
  `operator_id` bigint NOT NULL, `request_id` varchar(64) NOT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_consume_checkin` (`tenant_id`,`checkin_id`), UNIQUE KEY `uk_nail_consume_request` (`tenant_id`,`request_id`), KEY `idx_nail_consume_customer` (`tenant_id`,`customer_id`,`consumed_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消费流水';

CREATE TABLE `nail_touch_task` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `idempotency_key` varchar(128) NOT NULL,
  `customer_id` bigint NOT NULL, `channel_code` varchar(32) NOT NULL, `task_type` varchar(32) NOT NULL, `scheduled_time` datetime NOT NULL,
  `status` varchar(24) NOT NULL DEFAULT 'PENDING', `attempt_count` int NOT NULL DEFAULT 0, `max_attempts` int NOT NULL DEFAULT 3,
  `next_attempt_time` datetime DEFAULT NULL, `delivered_time` datetime DEFAULT NULL, `failure_reason` varchar(500) NOT NULL DEFAULT '',
  `payload_json` json DEFAULT NULL, `cancel_reason` varchar(500) NOT NULL DEFAULT '',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_touch_idempotency` (`tenant_id`,`idempotency_key`), KEY `idx_nail_touch_dispatch` (`tenant_id`,`status`,`next_attempt_time`,`scheduled_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户触达任务';

CREATE TABLE `nail_knowledge_entry` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `title` varchar(200) NOT NULL, `entry_type` varchar(32) NOT NULL,
  `content` text NOT NULL, `tags_json` json DEFAULT NULL, `vector_status` varchar(24) NOT NULL DEFAULT 'PENDING', `version` int NOT NULL DEFAULT 1,
  `status` varchar(24) NOT NULL DEFAULT 'ACTIVE', `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), KEY `idx_nail_knowledge_index` (`tenant_id`,`status`,`vector_status`,`update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='美甲知识库条目';

CREATE TABLE `nail_coupon` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `customer_id` bigint NOT NULL, `coupon_code` varchar(64) NOT NULL,
  `coupon_type` varchar(32) NOT NULL, `amount_cent` int NOT NULL DEFAULT 0, `status` varchar(24) NOT NULL DEFAULT 'ISSUED',
  `issued_time` datetime NOT NULL, `expire_time` datetime DEFAULT NULL, `used_time` datetime DEFAULT NULL, `appointment_id` bigint DEFAULT NULL,
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_coupon_code` (`tenant_id`,`coupon_code`), KEY `idx_nail_coupon_customer` (`tenant_id`,`customer_id`,`status`,`expire_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='优惠券生命周期';

CREATE TABLE `nail_channel_message` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `channel_code` varchar(32) NOT NULL, `external_message_id` varchar(128) NOT NULL,
  `channel_user_id` bigint DEFAULT NULL, `direction` varchar(16) NOT NULL, `message_type` varchar(32) NOT NULL, `content` text NOT NULL,
  `raw_payload` json DEFAULT NULL, `received_time` datetime NOT NULL, `processed_status` varchar(24) NOT NULL DEFAULT 'PENDING',
  `request_id` varchar(64) NOT NULL, `failure_reason` varchar(500) NOT NULL DEFAULT '', `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_channel_message` (`tenant_id`,`channel_code`,`external_message_id`), KEY `idx_nail_message_process` (`tenant_id`,`processed_status`,`received_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='渠道原始消息审计';

CREATE TABLE `nail_conversation` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `channel_user_id` bigint NOT NULL, `channel_code` varchar(32) NOT NULL,
  `status` varchar(24) NOT NULL DEFAULT 'AI_ACTIVE', `last_message_time` datetime DEFAULT NULL, `last_response_time` datetime DEFAULT NULL,
  `unresolved_count` int NOT NULL DEFAULT 0, `handoff_task_id` bigint DEFAULT NULL,
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_conversation_channel` (`tenant_id`,`channel_user_id`,`channel_code`), KEY `idx_nail_conversation_inbox` (`tenant_id`,`status`,`last_message_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='渠道会话';

CREATE TABLE `nail_handoff_task` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `conversation_id` bigint NOT NULL, `customer_id` bigint DEFAULT NULL,
  `trigger_type` varchar(32) NOT NULL, `reason` varchar(500) NOT NULL, `status` varchar(24) NOT NULL DEFAULT 'OPEN',
  `assignee_id` bigint DEFAULT NULL, `resolved_by` bigint DEFAULT NULL, `resolved_time` datetime DEFAULT NULL, `resolution_note` varchar(500) NOT NULL DEFAULT '',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), KEY `idx_nail_handoff_inbox` (`tenant_id`,`status`,`assignee_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='人工接管任务';

CREATE TABLE `nail_creation_task` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `request_id` varchar(64) NOT NULL, `source_task_id` varchar(64) NOT NULL,
  `operator_id` bigint NOT NULL, `status` varchar(24) NOT NULL, `prompt_summary` varchar(500) NOT NULL DEFAULT '', `result_count` int NOT NULL DEFAULT 0,
  `failure_reason` varchar(500) NOT NULL DEFAULT '', `last_synced_time` datetime DEFAULT NULL,
  `create_dept` bigint DEFAULT NULL, `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_creation_request` (`tenant_id`,`request_id`), UNIQUE KEY `uk_nail_creation_source` (`tenant_id`,`source_task_id`), KEY `idx_nail_creation_status` (`tenant_id`,`status`,`update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='创建服务任务投影';

CREATE TABLE `nail_tenant_feature` (
  `id` bigint NOT NULL, `tenant_id` varchar(20) NOT NULL, `feature_code` varchar(64) NOT NULL, `enabled` tinyint NOT NULL DEFAULT 0,
  `effective_from` datetime DEFAULT NULL, `effective_to` datetime DEFAULT NULL, `remark` varchar(500) NOT NULL DEFAULT '',
  `create_by` bigint DEFAULT NULL, `create_time` datetime DEFAULT CURRENT_TIMESTAMP, `update_by` bigint DEFAULT NULL, `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_nail_tenant_feature` (`tenant_id`,`feature_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户功能特性开关';
