-- Batch 2: MiniProgram Banners, Real AI Artworks, Community Pinning

CREATE TABLE IF NOT EXISTS `nail_mp_banner` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL DEFAULT '000000',
  `slot` varchar(32) NOT NULL DEFAULT 'SHOP_BANNER',
  `title` varchar(120) NOT NULL,
  `subtitle` varchar(200) NOT NULL DEFAULT '',
  `cta_text` varchar(40) NOT NULL DEFAULT '去看看',
  `image_url` varchar(512) NOT NULL DEFAULT '',
  `link_url` varchar(255) NOT NULL DEFAULT '',
  `linked_product_id` bigint NULL,
  `sort` int NOT NULL DEFAULT 0,
  `status` char(1) NOT NULL DEFAULT '0',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_mp_banner_slot` (`tenant_id`, `slot`, `status`, `sort`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `nail_consumer_ai_artwork` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL DEFAULT '000000',
  `consumer_id` bigint NOT NULL,
  `consumer_name` varchar(80) NOT NULL DEFAULT '',
  `prompt` varchar(1000) NOT NULL,
  `compiled_prompt` text,
  `ref_image_url` varchar(512) NOT NULL DEFAULT '',
  `result_image_url` varchar(512) NOT NULL DEFAULT '',
  `model_used` varchar(100) NOT NULL DEFAULT '',
  `shape` varchar(64) NOT NULL DEFAULT '杏仁甲 · 16mm',
  `status` varchar(20) NOT NULL DEFAULT 'DONE',
  `featured` tinyint(1) NOT NULL DEFAULT 0,
  `error_msg` varchar(500) NOT NULL DEFAULT '',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_ai_artwork_consumer` (`tenant_id`, `consumer_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE `nail_community_post`
  ADD COLUMN `pinned` tinyint(1) NOT NULL DEFAULT 0 AFTER `status`;

ALTER TABLE `nail_notification`
  DROP CHECK `ck_notification_biz`,
  ADD CONSTRAINT `ck_notification_biz` CHECK (`biz_type` IN ('ORDER','AFTERSALE','AFTER_SALE','PAYMENT','SHIPMENT','HAND_PROFILE','DESIGN','ACTIVITY','NEW_ARRIVAL','SYSTEM'));

INSERT INTO `nail_mp_banner`
(`id`, `tenant_id`, `slot`, `title`, `subtitle`, `cta_text`, `image_url`, `link_url`, `linked_product_id`, `sort`, `status`)
VALUES
(8001, '000000', 'SHOP_BANNER', '当季非遗鲜甲', '湘绣缠枝手工定制 · 清透显白', '立即选购', 'https://images.unsplash.com/photo-1604654894610-df63bc536371?w=900&auto=format&fit=crop&q=80', '/pages/product-detail/product-detail?id=8100000000000000001', 8100000000000000001, 1, '0'),
(8002, '000000', 'SHOP_BANNER', '苗银细雕高定', '非遗银纹光泽 · 复用手部档案', '去看看', 'https://images.unsplash.com/photo-1607779097040-26e80aa78e66?w=900&auto=format&fit=crop&q=85', '/pages/product-detail/product-detail?id=8100000000000000002', 8100000000000000002, 2, '0'),
(8003, '000000', 'SHOP_BANNER', 'AI 灵感工坊上线', 'Seedream 5.0 Pro 2K 专属美甲生成', '去生成', 'https://images.unsplash.com/photo-1519014816548-bf5fe059798b?w=900&auto=format&fit=crop&q=80', '/pages/ai/ai', NULL, 3, '0')
ON DUPLICATE KEY UPDATE `title` = VALUES(`title`);
