-- CreationResult inherits BaseEntity.createDept with INSERT fill. V002 omitted the column.
-- Without this migration, the real Worker cannot persist generated images via MyBatis-Plus.
-- Additive correction for existing installs; no old result bytes or review evidence are changed.
ALTER TABLE nail_creation_result
  ADD COLUMN create_dept BIGINT NULL COMMENT 'RuoYi creation department audit field' AFTER del_flag;
