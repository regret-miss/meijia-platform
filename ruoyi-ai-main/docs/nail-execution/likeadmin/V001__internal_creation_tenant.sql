-- Apply only to the isolated nail_creation database after MySQL 8 compatibility regression.
-- Existing LikeAdmin tasks remain legacy rows with tenant_id = NULL and are not imported into RuoYi.
ALTER TABLE `la_nail_ai_task`
  ADD COLUMN `tenant_id` varchar(20) NULL COMMENT 'RuoYi tenant identifier' AFTER `id`,
  ADD COLUMN `request_id` varchar(64) NULL COMMENT 'RuoYi idempotency request ID' AFTER `tenant_id`,
  ADD COLUMN `operator_id` bigint NULL COMMENT 'RuoYi operator user ID' AFTER `creator_id`;

ALTER TABLE `la_nail_ai_task`
  ADD UNIQUE KEY `uk_nail_task_tenant_request` (`tenant_id`, `request_id`),
  ADD KEY `idx_nail_task_tenant_status_time` (`tenant_id`, `status`, `create_time`);

ALTER TABLE `la_nail_ai_result`
  ADD COLUMN `ruoyi_asset_id` bigint NULL COMMENT 'Accepted nail_platform nail_style_asset ID' AFTER `adopted_asset_id`,
  ADD KEY `idx_nail_result_ruoyi_asset` (`ruoyi_asset_id`);
