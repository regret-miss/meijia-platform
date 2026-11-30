-- Idempotency keys for manual customer onboarding and waitlist creation.
ALTER TABLE `nail_channel_user`
  ADD COLUMN `request_id` varchar(64) NULL AFTER `tenant_id`,
  ADD COLUMN `request_hash` char(64) NOT NULL DEFAULT '' AFTER `request_id`;

UPDATE `nail_channel_user` SET `request_id` = CONCAT('legacy-channel-', `id`) WHERE `request_id` IS NULL;

ALTER TABLE `nail_channel_user`
  MODIFY COLUMN `request_id` varchar(64) NOT NULL,
  ADD UNIQUE KEY `uk_nail_channel_request` (`tenant_id`, `request_id`);

ALTER TABLE `nail_waitlist`
  ADD COLUMN `request_id` varchar(64) NULL AFTER `tenant_id`,
  ADD COLUMN `request_hash` char(64) NOT NULL DEFAULT '' AFTER `request_id`;

UPDATE `nail_waitlist` SET `request_id` = CONCAT('legacy-waitlist-', `id`) WHERE `request_id` IS NULL;

ALTER TABLE `nail_waitlist`
  MODIFY COLUMN `request_id` varchar(64) NOT NULL,
  ADD UNIQUE KEY `uk_nail_waitlist_request` (`tenant_id`, `request_id`);
