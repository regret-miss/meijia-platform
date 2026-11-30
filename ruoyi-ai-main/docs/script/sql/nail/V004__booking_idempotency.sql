-- Add payload fingerprints and final database idempotency constraints for booking writes.
ALTER TABLE `nail_schedule_slot`
  ADD COLUMN `request_id` varchar(64) NULL AFTER `tenant_id`,
  ADD COLUMN `request_hash` char(64) NOT NULL DEFAULT '' AFTER `request_id`;

UPDATE `nail_schedule_slot` SET `request_id` = CONCAT('legacy-slot-', `id`) WHERE `request_id` IS NULL;

ALTER TABLE `nail_schedule_slot`
  MODIFY COLUMN `request_id` varchar(64) NOT NULL,
  ADD UNIQUE KEY `uk_nail_slot_request` (`tenant_id`, `request_id`);

ALTER TABLE `nail_appointment`
  ADD COLUMN `request_hash` char(64) NOT NULL DEFAULT '' AFTER `request_id`;

ALTER TABLE `nail_appointment_transition`
  ADD COLUMN `request_hash` char(64) NOT NULL DEFAULT '' AFTER `request_id`,
  ADD UNIQUE KEY `uk_nail_transition_request` (`tenant_id`, `request_id`);

ALTER TABLE `nail_checkin`
  ADD COLUMN `request_hash` char(64) NOT NULL DEFAULT '' AFTER `request_id`;
