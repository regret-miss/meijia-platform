-- Read-only dashboard permissions and supporting indexes for tenant-scoped metric queries.
SET NAMES utf8mb4;

ALTER TABLE `nail_channel_message`
  ADD KEY `idx_nail_message_dashboard` (`tenant_id`,`direction`,`received_time`,`conversation_id`);

ALTER TABLE `nail_appointment`
  ADD KEY `idx_nail_appointment_dashboard` (`tenant_id`,`appointment_time`,`status`);

ALTER TABLE `nail_checkin`
  ADD KEY `idx_nail_checkin_customer_time` (`tenant_id`,`customer_id`,`checkin_time`);

ALTER TABLE `nail_consume_log`
  ADD KEY `idx_nail_consume_dashboard` (`tenant_id`,`consumed_time`,`customer_id`);

ALTER TABLE `nail_creation_result`
  ADD KEY `idx_creation_result_dashboard` (`tenant_id`,`create_time`,`review_status`,`del_flag`);

INSERT IGNORE INTO `sys_menu`
(`menu_id`,`menu_name`,`parent_id`,`order_num`,`path`,`component`,`query_param`,`is_frame`,`is_cache`,
 `menu_type`,`visible`,`status`,`perms`,`icon`,`create_dept`,`create_by`,`create_time`,`update_by`,`update_time`,`remark`)
VALUES
(2061000000000001100,'经营工作台',2061000000000000000,11,'dashboard','nail/dashboard/index','',1,0,
 'C','1','0','nail:dashboard:overview','solar:chart-2-outline',NULL,1,NOW(),NULL,NULL,
 '经营指标、任务失败和人工待办，官方管理端页面就绪后显示');
