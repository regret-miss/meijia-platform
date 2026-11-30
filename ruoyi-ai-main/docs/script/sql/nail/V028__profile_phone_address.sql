ALTER TABLE `nail_consumer_profile_ext`
  ADD COLUMN `phone` varchar(32) NOT NULL DEFAULT '' AFTER `gender`,
  ADD COLUMN `address` varchar(255) NOT NULL DEFAULT '' AFTER `phone`;
