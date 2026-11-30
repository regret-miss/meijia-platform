-- Additive migration. No existing creative or order data is changed.
CREATE TABLE IF NOT EXISTS nail_experience_3d_task (
 id VARCHAR(36) PRIMARY KEY, tenant_id VARCHAR(20) NOT NULL, consumer_id BIGINT NULL,
 design_id BIGINT NOT NULL, request_id VARCHAR(100) NOT NULL, request_hash CHAR(64) NOT NULL,
 status VARCHAR(32) NOT NULL, version INT NOT NULL DEFAULT 0, progress INT NOT NULL DEFAULT 0,
 config_json JSON NOT NULL, source_key VARCHAR(600) NOT NULL, source_sha256 CHAR(64) NOT NULL,
 quick_asset_id VARCHAR(36), enhanced_asset_id VARCHAR(36), provider_task_id VARCHAR(100),
 error_code VARCHAR(64), retry_count INT NOT NULL DEFAULT 0, lease_until DATETIME(3) NULL,
 next_run_at DATETIME(3) NOT NULL, started_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL,
 UNIQUE KEY uk_experience_request (tenant_id,request_id), KEY ix_experience_work (status,next_run_at,lease_until),
 KEY ix_experience_owner (tenant_id,consumer_id,started_at), KEY ix_experience_design (tenant_id,design_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS nail_experience_3d_asset (
 id VARCHAR(36) PRIMARY KEY, tenant_id VARCHAR(20) NOT NULL, task_id VARCHAR(36) NOT NULL,
 asset_type VARCHAR(32) NOT NULL, review_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
 manifest_json JSON NOT NULL, reviewer_id BIGINT NULL, review_note VARCHAR(500),
 created_at DATETIME(3) NOT NULL, reviewed_at DATETIME(3), KEY ix_experience_assets (tenant_id,task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS nail_experience_3d_event (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id VARCHAR(20) NOT NULL, asset_id VARCHAR(36) NOT NULL,
 event_type VARCHAR(32) NOT NULL, mode VARCHAR(16) NOT NULL, quality_tier VARCHAR(16) NOT NULL,
 duration_ms INT NOT NULL, created_at DATETIME(3) NOT NULL, KEY ix_experience_event (tenant_id,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS nail_experience_3d_audit (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id VARCHAR(20) NOT NULL, task_id VARCHAR(36) NOT NULL,
 action VARCHAR(40) NOT NULL, detail VARCHAR(500) NOT NULL, operator_id BIGINT NULL,
 credits DECIMAL(12,4) NULL, created_at DATETIME(3) NOT NULL, KEY ix_experience_audit (tenant_id,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- Explicit owner grants: an administrator may attach a confirmed design to an existing customer.
CREATE TABLE IF NOT EXISTS nail_experience_3d_design_grant (
 tenant_id VARCHAR(20) NOT NULL, design_id BIGINT NOT NULL, consumer_id BIGINT NOT NULL,
 created_at DATETIME(3) NOT NULL, PRIMARY KEY(tenant_id,design_id,consumer_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS nail_experience_3d_artifact (
 id VARCHAR(36) PRIMARY KEY, tenant_id VARCHAR(20) NOT NULL, task_id VARCHAR(36) NOT NULL,
 role VARCHAR(32) NOT NULL, object_key VARCHAR(600) NOT NULL, sha256 CHAR(64) NOT NULL,
 bytes BIGINT NOT NULL, created_at DATETIME(3) NOT NULL,
 KEY ix_experience_artifact (tenant_id,task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
