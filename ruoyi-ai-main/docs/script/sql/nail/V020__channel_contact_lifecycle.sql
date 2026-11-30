-- Channel identities start as contacts; only explicit leads/customers own customer profiles.
UPDATE `nail_channel_user` cu
LEFT JOIN `nail_customer_profile` cp
  ON cp.tenant_id = cu.tenant_id AND cp.channel_user_id = cu.id AND cp.del_flag = '0'
SET cu.status = CASE WHEN cp.id IS NULL THEN 'CONTACT' ELSE 'CUSTOMER' END
WHERE cu.status = 'ACTIVE';

ALTER TABLE `nail_channel_user`
  MODIFY COLUMN `status` varchar(24) NOT NULL DEFAULT 'CONTACT',
  ADD KEY `idx_nail_channel_contact_status` (`tenant_id`,`status`,`create_time`);
