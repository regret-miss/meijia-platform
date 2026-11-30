CREATE TABLE IF NOT EXISTS nail_report_share (
  id BIGINT NOT NULL AUTO_INCREMENT,
  share_code VARCHAR(32) NOT NULL,
  tenant_id VARCHAR(32) NOT NULL DEFAULT '000000',
  consumer_id BIGINT NOT NULL,
  period VARCHAR(16) NOT NULL DEFAULT 'month',
  snapshot_json TEXT NOT NULL,
  view_count INT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_share_code (share_code),
  KEY idx_consumer_time (consumer_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
