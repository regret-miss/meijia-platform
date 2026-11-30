-- Consumer profile extension, cart, favorites, browse/try-on history, and community (美甲墙) tables.

CREATE TABLE IF NOT EXISTS `nail_consumer_profile_ext` (
  `consumer_id` bigint NOT NULL,
  `tenant_id` varchar(20) NOT NULL DEFAULT '000000',
  `avatar_url` varchar(512) NOT NULL DEFAULT '',
  `gender` varchar(16) NOT NULL DEFAULT '女',
  `bio` varchar(255) NOT NULL DEFAULT '',
  `nail_size` varchar(64) NOT NULL DEFAULT 'M码 (16/12/13/12/9mm)',
  `preferred_shape` varchar(32) NOT NULL DEFAULT '杏仁甲',
  `skin_tone` varchar(32) NOT NULL DEFAULT '黄一白',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`consumer_id`),
  KEY `idx_profile_ext_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `nail_consumer_cart_item` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `consumer_id` bigint NOT NULL,
  `product_id` bigint NOT NULL,
  `sku_id` bigint NOT NULL,
  `product_name` varchar(120) NOT NULL,
  `sku_name` varchar(120) NOT NULL DEFAULT '',
  `price_cent` bigint NOT NULL DEFAULT 0,
  `image_url` varchar(512) NOT NULL DEFAULT '',
  `qty` int NOT NULL DEFAULT 1,
  `checked` tinyint(1) NOT NULL DEFAULT 1,
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cart_consumer_sku` (`tenant_id`, `consumer_id`, `sku_id`),
  KEY `idx_cart_consumer` (`tenant_id`, `consumer_id`, `update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `nail_consumer_favorite` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `consumer_id` bigint NOT NULL,
  `target_type` varchar(16) NOT NULL DEFAULT 'PRODUCT',
  `target_id` bigint NOT NULL,
  `title` varchar(160) NOT NULL DEFAULT '',
  `subtitle` varchar(255) NOT NULL DEFAULT '',
  `cover_url` varchar(512) NOT NULL DEFAULT '',
  `price_cent` bigint NOT NULL DEFAULT 0,
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fav_consumer_target` (`tenant_id`, `consumer_id`, `target_type`, `target_id`),
  KEY `idx_fav_consumer` (`tenant_id`, `consumer_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `nail_consumer_browse_history` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL,
  `consumer_id` bigint NOT NULL,
  `history_type` varchar(16) NOT NULL DEFAULT 'VIEW',
  `product_id` bigint NOT NULL,
  `title` varchar(160) NOT NULL DEFAULT '',
  `cover_url` varchar(512) NOT NULL DEFAULT '',
  `price_cent` bigint NOT NULL DEFAULT 0,
  `shape_label` varchar(64) NOT NULL DEFAULT '',
  `last_viewed_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_history_consumer_prod` (`tenant_id`, `consumer_id`, `history_type`, `product_id`),
  KEY `idx_history_consumer_time` (`tenant_id`, `consumer_id`, `last_viewed_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `nail_community_post` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL DEFAULT '000000',
  `consumer_id` bigint NOT NULL DEFAULT 0,
  `author_name` varchar(80) NOT NULL,
  `author_avatar` varchar(512) NOT NULL DEFAULT '',
  `category` varchar(32) NOT NULL DEFAULT 'daily',
  `post_type` varchar(16) NOT NULL DEFAULT 'photo',
  `title` varchar(160) NOT NULL,
  `content` text NOT NULL,
  `topic_tag` varchar(64) NOT NULL DEFAULT '#穿戴甲日常',
  `images_json` text,
  `linked_product_id` bigint NULL,
  `linked_product_name` varchar(120) NOT NULL DEFAULT '',
  `linked_product_price_cent` bigint NOT NULL DEFAULT 0,
  `linked_product_thumb` varchar(512) NOT NULL DEFAULT '',
  `like_count` int NOT NULL DEFAULT 0,
  `star_count` int NOT NULL DEFAULT 0,
  `comment_count` int NOT NULL DEFAULT 0,
  `view_count` int NOT NULL DEFAULT 0,
  `status` char(1) NOT NULL DEFAULT '0',
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_post_tenant_cat` (`tenant_id`, `status`, `category`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `nail_community_comment` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL DEFAULT '000000',
  `post_id` bigint NOT NULL,
  `parent_id` bigint NOT NULL DEFAULT 0,
  `consumer_id` bigint NOT NULL DEFAULT 0,
  `author_name` varchar(80) NOT NULL,
  `author_avatar` varchar(512) NOT NULL DEFAULT '',
  `role_tag` varchar(64) NOT NULL DEFAULT '',
  `location` varchar(32) NOT NULL DEFAULT '湖南',
  `is_author` tinyint(1) NOT NULL DEFAULT 0,
  `like_count` int NOT NULL DEFAULT 0,
  `content` varchar(1000) NOT NULL,
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_comment_post` (`post_id`, `parent_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `nail_community_reaction` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` varchar(20) NOT NULL DEFAULT '000000',
  `consumer_id` bigint NOT NULL,
  `target_type` varchar(16) NOT NULL,
  `target_id` bigint NOT NULL,
  `reaction_type` varchar(16) NOT NULL,
  `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_reaction` (`tenant_id`, `consumer_id`, `target_type`, `target_id`, `reaction_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO `nail_community_post`
(`id`, `tenant_id`, `consumer_id`, `author_name`, `author_avatar`, `category`, `post_type`, `title`, `content`, `topic_tag`, `images_json`, `linked_product_id`, `linked_product_name`, `linked_product_price_cent`, `linked_product_thumb`, `like_count`, `star_count`, `comment_count`, `view_count`, `status`)
VALUES
(9001, '000000', 0, '风也温柔', 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=120&auto=format&fit=crop&q=80', 'daily', 'photo', '湘绣缠枝在自然光下也太显白了吧！附拍照机位', '在窗边自然光下拍的上手图，清透底色搭配细密缠枝刺绣纹样，黄一白姐妹闭眼冲！', '#非遗缠枝', '["https://images.unsplash.com/photo-1604654894610-df63bc536371?w=700&auto=format&fit=crop&q=80","https://images.unsplash.com/photo-1519014816548-bf5fe059798b?w=700&auto=format&fit=crop&q=80"]', 8100000000000000001, '湘绣缠枝定制穿戴甲', 19800, 'https://images.unsplash.com/photo-1604654894610-df63bc536371?w=700&auto=format&fit=crop&q=80', 126, 38, 2, 1240, '0'),
(9002, '000000', 0, '芝士奶盖', 'https://images.unsplash.com/photo-1517841905240-472988babdf9?w=120&auto=format&fit=crop&q=80', 'match', 'photo', '苗银纹样拼单搭子集合！M码杏仁甲实测超贴合', '刚用 AI 手部建档量好甲床尺寸，苗银细雕银线质感绝了，有没有姐妹一起拼单定制款？', '#苗银穿戴甲', '["https://images.unsplash.com/photo-1607779097040-26e80aa78e66?w=800&auto=format&fit=crop&q=85"]', 8100000000000000002, '苗银纹样定制穿戴甲', 22800, 'https://images.unsplash.com/photo-1607779097040-26e80aa78e66?w=800&auto=format&fit=crop&q=85', 89, 24, 1, 860, '0'),
(9003, '000000', 0, '月光海盐', 'https://images.unsplash.com/photo-1544005313-94ddf0286df2?w=120&auto=format&fit=crop&q=80', 'qa', 'debate', '短甲星人更适合杏仁甲还是短方圆？在线等建议', '平时需要打字办公，手部建档测出来甲床偏短，想选一款既显手长又不影响敲键盘的甲型~', '#甲型选择', '["https://images.unsplash.com/photo-1632345031435-8727f6897d53?w=700&auto=format&fit=crop&q=80"]', 8100000000000000001, '湘绣缠枝定制穿戴甲', 19800, 'https://images.unsplash.com/photo-1632345031435-8727f6897d53?w=700&auto=format&fit=crop&q=80', 64, 19, 0, 530, '0')
ON DUPLICATE KEY UPDATE `title` = VALUES(`title`);

INSERT INTO `nail_community_comment`
(`id`, `tenant_id`, `post_id`, `parent_id`, `consumer_id`, `author_name`, `author_avatar`, `role_tag`, `location`, `is_author`, `like_count`, `content`)
VALUES
(9101, '000000', 9001, 0, 0, '抹茶三分糖', 'https://images.unsplash.com/photo-1517841905240-472988babdf9?w=120&auto=format&fit=crop&q=80', '黄一白 · M码', '长沙', 0, 28, '我也超想要这款湘绣缠枝！自然光下光泽太温柔了，已加入购物车！'),
(9102, '000000', 9001, 9101, 0, '风也温柔', 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=120&auto=format&fit=crop&q=80', '作者', '长沙', 1, 12, '黄一白闭眼冲！记得先做一下手部建档选对甲宽会非常服帖~'),
(9103, '000000', 9002, 0, 0, '星光碎钻', 'https://images.unsplash.com/photo-1524504388940-b1c1722653e1?w=120&auto=format&fit=crop&q=80', '冷白皮 · S码', '武汉', 0, 15, '举手拼单！先去3D试戴看了一下效果，银线太精致了。')
ON DUPLICATE KEY UPDATE `content` = VALUES(`content`);
