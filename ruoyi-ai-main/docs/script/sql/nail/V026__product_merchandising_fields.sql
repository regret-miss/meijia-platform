-- Product merchandising fields backed by the authoritative style asset library and SKU aggregates.
ALTER TABLE `nail_product`
  ADD COLUMN `cover_asset_id` bigint NULL AFTER `description`,
  ADD COLUMN `sort` int NOT NULL DEFAULT 0 AFTER `status`,
  ADD KEY `idx_nail_product_list` (`tenant_id`,`status`,`sort`,`create_time`),
  ADD KEY `idx_nail_product_cover` (`tenant_id`,`cover_asset_id`);
