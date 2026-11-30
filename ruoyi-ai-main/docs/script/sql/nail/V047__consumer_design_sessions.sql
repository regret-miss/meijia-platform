-- F05: consumer design session and immutable input snapshot. Depends on V032, V045 and V046.
SET NAMES utf8mb4;
-- V046 indexes tenant/profile/id; this FK needs the exact tenant/id prefix.
ALTER TABLE nail_hand_profile_version ADD UNIQUE KEY uk_hand_version_tenant_id(tenant_id,id);
CREATE TABLE nail_consumer_design_session (
 id BIGINT NOT NULL COMMENT 'Design session id', tenant_id VARCHAR(20) NOT NULL COMMENT 'Tenant', consumer_id BIGINT NOT NULL COMMENT 'Owner',
 hand_profile_version_id BIGINT NOT NULL COMMENT 'Confirmed sizing version', culture_element_version_id BIGINT NULL COMMENT 'Optional published culture revision',
 prompt_text VARCHAR(1000) NOT NULL COMMENT 'User creative brief', input_snapshot JSON NOT NULL COMMENT 'Immutable profile/culture references', input_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Snapshot SHA256',
 status VARCHAR(24) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/QUEUED/RUNNING/REVIEW/CONFIRMED/FAILED/CANCELLED', task_id BIGINT NULL COMMENT 'Async creation task id',
 version INT NOT NULL DEFAULT 0 COMMENT 'Optimistic version', create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT 'Created UTC', update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_design_session_tenant(tenant_id,id), KEY idx_design_session_owner(tenant_id,consumer_id,id), KEY idx_design_session_status(tenant_id,status,id),
 CONSTRAINT fk_design_session_hand FOREIGN KEY(tenant_id,hand_profile_version_id) REFERENCES nail_hand_profile_version(tenant_id,id),
 CONSTRAINT fk_design_session_culture FOREIGN KEY(tenant_id,culture_element_version_id) REFERENCES nail_culture_element_version(tenant_id,id),
 CONSTRAINT ck_design_session_status CHECK(status IN ('DRAFT','QUEUED','RUNNING','REVIEW','CONFIRMED','FAILED','CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Consumer AI design session; order later snapshots this record';
-- Consumer commands reuse nail_consumer_mutation, committed with the session/task changes.
