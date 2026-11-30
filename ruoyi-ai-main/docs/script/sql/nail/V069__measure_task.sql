-- Additive migration. No existing data is changed.
-- 测量任务链（方案 §5.3）：复用 experience 的轮询/租约/幂等形态，AI 结果 advisory，
-- 用户 confirm 才落确认态（写入订单仍走订单域，本表不做任何订单写入）。
CREATE TABLE IF NOT EXISTS nail_measure_task (
 id VARCHAR(36) PRIMARY KEY, tenant_id VARCHAR(20) NOT NULL, consumer_id BIGINT NOT NULL,
 photo_id BIGINT NOT NULL, request_id VARCHAR(100) NOT NULL, request_hash CHAR(64) NOT NULL,
 mode VARCHAR(20) NOT NULL, status VARCHAR(20) NOT NULL, version INT NOT NULL DEFAULT 0,
 progress INT NOT NULL DEFAULT 0, retry_count INT NOT NULL DEFAULT 0,
 config_json JSON NOT NULL, result_json JSON NULL, confirmed_json JSON NULL, confirmed_at DATETIME(3) NULL,
 error_code VARCHAR(64) NULL, lease_until DATETIME(3) NULL, next_run_at DATETIME(3) NOT NULL,
 started_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL,
 UNIQUE KEY uk_measure_request (tenant_id,request_id), KEY ix_measure_work (status,next_run_at,lease_until),
 KEY ix_measure_owner (tenant_id,consumer_id,started_at), KEY ix_measure_photo (tenant_id,photo_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS nail_measure_audit (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id VARCHAR(20) NOT NULL, task_id VARCHAR(36) NOT NULL,
 action VARCHAR(40) NOT NULL, detail VARCHAR(500) NOT NULL, created_at DATETIME(3) NOT NULL,
 KEY ix_measure_audit (tenant_id,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
