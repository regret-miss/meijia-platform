-- §4 L2 独立定格任务；仅新增表，不修改手部档案、测量、订单或既有任务。
CREATE TABLE IF NOT EXISTS nail_tryon_freeze_quota (
 tenant_id VARCHAR(20) PRIMARY KEY
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS nail_tryon_freeze_task (
 id VARCHAR(36) PRIMARY KEY, tenant_id VARCHAR(20) NOT NULL, consumer_id BIGINT NOT NULL,
 object_id BIGINT NOT NULL, asset_id VARCHAR(36) NOT NULL,
 request_id VARCHAR(100) NOT NULL, request_hash CHAR(64) NOT NULL,
 source_sha256 CHAR(64) NOT NULL, stored_sha256 CHAR(64) NOT NULL,
 image_width INT NOT NULL, image_height INT NOT NULL,
 status VARCHAR(20) NOT NULL, progress INT NOT NULL DEFAULT 0,
 version INT NOT NULL DEFAULT 0, retry_count INT NOT NULL DEFAULT 0,
 result_json JSON NULL, error_code VARCHAR(64) NULL,
 lease_until DATETIME(3) NULL, next_run_at DATETIME(3) NOT NULL,
 expires_at DATETIME(3) NOT NULL, created_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL,
 UNIQUE KEY uk_tryon_freeze_request (tenant_id,consumer_id,request_id),
 KEY ix_tryon_freeze_work (status,next_run_at,lease_until),
 KEY ix_tryon_freeze_owner (tenant_id,consumer_id,created_at),
 KEY ix_tryon_freeze_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
