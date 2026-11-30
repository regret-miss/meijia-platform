-- F05: immutable candidate snapshots, independent cultural/craft decisions and owner confirmation.
-- Requires V002, V031, V032, V045, V046, V047. Apply before enabling consumer design endpoints.
SET NAMES utf8mb4;
ALTER TABLE nail_creation_task ADD UNIQUE KEY uk_creation_task_tenant_id(tenant_id,id);
ALTER TABLE nail_creation_result ADD UNIQUE KEY uk_creation_result_tenant_id(tenant_id,id);
ALTER TABLE nail_consumer_design_session
  ADD COLUMN site_key VARCHAR(64) NULL COMMENT 'Validated entry site; legacy sessions without a site cannot be confirmed',
  ADD COLUMN confirmed_version_id BIGINT NULL COMMENT 'Explicitly selected approved result',
  ADD UNIQUE KEY uk_design_session_task(tenant_id,task_id),
  ADD CONSTRAINT fk_design_session_task FOREIGN KEY(tenant_id,task_id) REFERENCES nail_creation_task(tenant_id,id);

CREATE TABLE nail_design_version (
  id BIGINT NOT NULL COMMENT 'Same id as immutable generation result',
  tenant_id VARCHAR(20) NOT NULL,
  session_id BIGINT NOT NULL,
  task_id BIGINT NOT NULL,
  result_snapshot JSON NOT NULL COMMENT 'Frozen result integrity and generation metadata',
  snapshot_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  culture_review VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  craft_review VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  lock_version INT NOT NULL DEFAULT 0,
  confirmed_time DATETIME(3) NULL,
  create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY(id), UNIQUE KEY uk_design_version_tenant(tenant_id,id),
  KEY idx_design_version_session(tenant_id,session_id,id),
  CONSTRAINT fk_design_version_session FOREIGN KEY(tenant_id,session_id) REFERENCES nail_consumer_design_session(tenant_id,id),
  CONSTRAINT fk_design_version_result FOREIGN KEY(tenant_id,id) REFERENCES nail_creation_result(tenant_id,id),
  CONSTRAINT fk_design_version_task FOREIGN KEY(tenant_id,task_id) REFERENCES nail_creation_task(tenant_id,id),
  CONSTRAINT ck_design_culture_review CHECK(culture_review IN ('PENDING','APPROVE','REJECT')),
  CONSTRAINT ck_design_craft_review CHECK(craft_review IN ('PENDING','APPROVE','REJECT')),
  CONSTRAINT ck_design_confirm_review CHECK(confirmed_time IS NULL OR (culture_review='APPROVE' AND craft_review='APPROVE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Consumer design candidate version; rejected versions require a new candidate';

CREATE TABLE nail_design_review (
  id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, version_id BIGINT NOT NULL,
  actor_id BIGINT NOT NULL, request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  request_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  review_kind VARCHAR(16) NOT NULL, decision VARCHAR(16) NOT NULL, reason VARCHAR(500) NOT NULL,
  create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY(id), UNIQUE KEY uk_design_review_request(tenant_id,actor_id,request_id),
  UNIQUE KEY uk_design_review_kind(tenant_id,version_id,review_kind),
  CONSTRAINT fk_design_review_version FOREIGN KEY(tenant_id,version_id) REFERENCES nail_design_version(tenant_id,id),
  CONSTRAINT ck_design_review_kind CHECK(review_kind IN ('CULTURE','CRAFT')),
  CONSTRAINT ck_design_review_decision CHECK(decision IN ('APPROVE','REJECT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Append-only independent design audit decisions';
