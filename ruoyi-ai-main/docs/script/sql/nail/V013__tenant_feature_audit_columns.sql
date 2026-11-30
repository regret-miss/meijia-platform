-- Align nail_tenant_feature with the RuoYi TenantEntity audit contract.
ALTER TABLE `nail_tenant_feature`
  ADD COLUMN `create_dept` bigint DEFAULT NULL AFTER `remark`;
