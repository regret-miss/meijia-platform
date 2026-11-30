-- Message processing leases and terminal dead-letter state for reliable reception delivery.
ALTER TABLE `nail_channel_message`
  ADD COLUMN `processing_owner` varchar(64) NULL AFTER `processing_started_time`,
  ADD COLUMN `lease_expires_time` datetime NULL AFTER `processing_owner`,
  ADD COLUMN `dead_letter_time` datetime NULL AFTER `processed_time`,
  ADD KEY `idx_nail_message_lease` (`processed_status`,`lease_expires_time`),
  ADD KEY `idx_nail_message_dead_letter` (`tenant_id`,`dead_letter_time`);
