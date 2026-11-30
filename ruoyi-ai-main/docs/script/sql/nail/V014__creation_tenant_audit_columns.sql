-- Align creation-domain tables with the RuoYi TenantEntity audit contract.
-- Apply after V013__tenant_feature_audit_columns.sql.

ALTER TABLE `nail_creation_result`
  ADD COLUMN `create_dept` bigint DEFAULT NULL AFTER `del_flag`;

ALTER TABLE `nail_creation_reference`
  ADD COLUMN `create_dept` bigint DEFAULT NULL AFTER `sort`,
  ADD COLUMN `update_by` bigint DEFAULT NULL AFTER `create_time`,
  ADD COLUMN `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP AFTER `update_by`;

ALTER TABLE `nail_style_reference`
  ADD COLUMN `create_dept` bigint DEFAULT NULL AFTER `del_flag`;
