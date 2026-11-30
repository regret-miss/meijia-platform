-- Make creation result review and adoption database-idempotent.
ALTER TABLE `nail_creation_result`
  ADD COLUMN `review_request_id` varchar(64) NULL AFTER `review_time`,
  ADD COLUMN `review_request_hash` char(64) NOT NULL DEFAULT '' AFTER `review_request_id`,
  ADD UNIQUE KEY `uk_creation_result_review_request` (`tenant_id`,`review_request_id`),
  ADD UNIQUE KEY `uk_creation_result_adopted_asset` (`tenant_id`,`adopted_style_asset_id`);

ALTER TABLE `nail_style_asset`
  ADD COLUMN `source_creation_result_id` bigint DEFAULT NULL AFTER `source_creation_task_id`,
  ADD UNIQUE KEY `uk_style_asset_creation_result` (`tenant_id`,`source_creation_result_id`);

ALTER TABLE `nail_style_asset_audit`
  ADD COLUMN `request_hash` char(64) NOT NULL DEFAULT '' AFTER `request_id`;

