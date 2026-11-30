-- F04, unpublished migration. Requires V031. All times UTC.
-- Rollback: disable hand-profile endpoints/workers, back up tables and private objects,
-- restore the pre-release backup; never remove versions referenced by orders.
SET NAMES utf8mb4;
CREATE TABLE nail_hand_profile (
 id BIGINT NOT NULL COMMENT 'Profile id', tenant_id VARCHAR(20) NOT NULL COMMENT 'Tenant', consumer_id BIGINT NOT NULL COMMENT 'Owner',
 status VARCHAR(24) NOT NULL DEFAULT 'DRAFT' COMMENT 'Editorial state', version INT NOT NULL DEFAULT 0 COMMENT 'Optimistic version',
 measurement_id BIGINT NULL COMMENT 'Current immutable measurement', candidate_version_id BIGINT NULL COMMENT 'Version awaiting owner confirmation',
 confirmed_version_id BIGINT NULL COMMENT 'Latest consumer-confirmed production version',
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT 'Created UTC',
 PRIMARY KEY(id), UNIQUE KEY uk_hand_profile_tenant(tenant_id,id), UNIQUE KEY uk_hand_profile_owner(tenant_id,consumer_id),
 KEY idx_hand_profile_queue(tenant_id,status,id), KEY idx_hand_profile_owner(consumer_id,id),
 CONSTRAINT ck_hand_profile_status CHECK(status IN ('DRAFT','SUBMITTED','RETAKE_PHOTO','REMEASURE','AWAITING_CONFIRMATION','CONFIRMED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Consumer-owned hand profile workflow';
CREATE TABLE nail_hand_object (
 id BIGINT NOT NULL COMMENT 'Unique upload object id', tenant_id VARCHAR(20) NOT NULL COMMENT 'Tenant', consumer_id BIGINT NOT NULL COMMENT 'Owner',
 object_key VARCHAR(512) NULL COMMENT 'Private path, cleared after deletion', status VARCHAR(24) NOT NULL COMMENT 'STAGED/ACTIVE/DELETE_PENDING/DELETED',
 expires_at DATETIME(3) NOT NULL COMMENT 'Retention deadline or staging lease', deleted_time DATETIME(3) NULL COMMENT 'Deletion completion UTC',
 PRIMARY KEY(id), KEY idx_hand_object_due(status,expires_at,id), KEY idx_hand_object_owner(consumer_id,id),
 CONSTRAINT ck_hand_object_status CHECK(status IN ('STAGED','ACTIVE','DELETE_PENDING','DELETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Durable private upload/deletion ledger; independent of business rollback';
CREATE TABLE nail_hand_photo (
 id BIGINT NOT NULL COMMENT 'Photo id equals object id', tenant_id VARCHAR(20) NOT NULL COMMENT 'Tenant', profile_id BIGINT NOT NULL COMMENT 'Profile',
 hand_side VARCHAR(8) NOT NULL COMMENT 'LEFT/RIGHT', active BOOLEAN NOT NULL COMMENT 'Current image for this side',
 active_side VARCHAR(8) GENERATED ALWAYS AS (CASE WHEN active=1 THEN hand_side ELSE NULL END) STORED COMMENT 'Unique current side',
 sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Sanitized image digest', byte_size INT NOT NULL COMMENT 'Sanitized bytes',
 width INT NOT NULL COMMENT 'Pixel width', height INT NOT NULL COMMENT 'Pixel height', quality_hint VARCHAR(80) NOT NULL COMMENT 'Non-medical capture hint',
 PRIMARY KEY(id), UNIQUE KEY uk_hand_photo_tenant(tenant_id,profile_id,id), UNIQUE KEY uk_hand_photo_side(tenant_id,profile_id,active_side),
 CONSTRAINT fk_hand_photo_profile FOREIGN KEY(tenant_id,profile_id) REFERENCES nail_hand_profile(tenant_id,id),
 CONSTRAINT fk_hand_photo_object FOREIGN KEY(id) REFERENCES nail_hand_object(id),
 CONSTRAINT ck_hand_photo_side CHECK(hand_side IN ('LEFT','RIGHT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='EXIF-free private hand photos; replacements never overwrite prior objects';
CREATE TABLE nail_hand_measurement (
 id BIGINT NOT NULL COMMENT 'Measurement set id', tenant_id VARCHAR(20) NOT NULL COMMENT 'Tenant', profile_id BIGINT NOT NULL COMMENT 'Profile',
 source VARCHAR(16) NOT NULL COMMENT 'KIT/STORE', recorded_by BIGINT NOT NULL COMMENT 'Consumer or operator',
 PRIMARY KEY(id), UNIQUE KEY uk_hand_measurement_profile(tenant_id,profile_id,id),
 CONSTRAINT fk_hand_measurement_profile FOREIGN KEY(tenant_id,profile_id) REFERENCES nail_hand_profile(tenant_id,id),
 CONSTRAINT ck_hand_measurement_source CHECK(source IN ('KIT','STORE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Immutable explicit measurements; never inferred from photos';
CREATE TABLE nail_hand_measurement_size (
 measurement_id BIGINT NOT NULL COMMENT 'Measurement set', finger VARCHAR(24) NOT NULL COMMENT 'Ten-finger enum',
 width_mm DECIMAL(5,2) NOT NULL COMMENT 'Nail width mm', length_mm DECIMAL(5,2) NOT NULL COMMENT 'Nail length mm',
 PRIMARY KEY(measurement_id,finger),
 CONSTRAINT fk_hand_size_measurement FOREIGN KEY(measurement_id) REFERENCES nail_hand_measurement(id),
 CONSTRAINT ck_hand_size_width CHECK(width_mm BETWEEN 1 AND 50), CONSTRAINT ck_hand_size_length CHECK(length_mm BETWEEN 1 AND 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Ten structured finger dimensions per immutable measurement';
CREATE TABLE nail_hand_calibration (
 id BIGINT NOT NULL COMMENT 'Calibration id', tenant_id VARCHAR(20) NOT NULL COMMENT 'Tenant', profile_id BIGINT NOT NULL COMMENT 'Profile',
 measurement_id BIGINT NOT NULL COMMENT 'Reviewed measurement set', result VARCHAR(20) NOT NULL COMMENT 'PASS/RETAKE_PHOTO/REMEASURE',
 notes VARCHAR(1000) NOT NULL COMMENT 'Reviewer explanation', calibrated_by BIGINT NOT NULL COMMENT 'Operator',
 PRIMARY KEY(id), UNIQUE KEY uk_hand_calibration_profile(tenant_id,profile_id,id),
 CONSTRAINT fk_hand_calibration_measurement FOREIGN KEY(tenant_id,profile_id,measurement_id) REFERENCES nail_hand_measurement(tenant_id,profile_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Append-only human review';
CREATE TABLE nail_hand_profile_version (
 id BIGINT NOT NULL COMMENT 'Version id', tenant_id VARCHAR(20) NOT NULL COMMENT 'Tenant', profile_id BIGINT NOT NULL COMMENT 'Profile',
 version_number INT NOT NULL COMMENT 'Monotonic production revision', measurement_id BIGINT NOT NULL COMMENT 'Measurement source', calibration_id BIGINT NOT NULL COMMENT 'Passing review',
 snapshot_json JSON NOT NULL COMMENT 'Actual ten-finger values and evidence ids', snapshot_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Snapshot SHA256',
 confirmed_time DATETIME(3) NULL COMMENT 'Consumer confirmation UTC; never backdated',
 PRIMARY KEY(id), UNIQUE KEY uk_hand_version_profile(tenant_id,profile_id,id), UNIQUE KEY uk_hand_version_number(tenant_id,profile_id,version_number),
 CONSTRAINT fk_hand_version_measurement FOREIGN KEY(tenant_id,profile_id,measurement_id) REFERENCES nail_hand_measurement(tenant_id,profile_id,id),
 CONSTRAINT fk_hand_version_calibration FOREIGN KEY(tenant_id,profile_id,calibration_id) REFERENCES nail_hand_calibration(tenant_id,profile_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Immutable sizing snapshot; only confirmation time may be set once';
CREATE TABLE nail_hand_action (
 id BIGINT NOT NULL COMMENT 'Audit id', tenant_id VARCHAR(20) NOT NULL COMMENT 'Tenant', actor_id BIGINT NOT NULL COMMENT 'Operator',
 request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Idempotency key', payload_hash CHAR(64) NOT NULL COMMENT 'Command digest',
 resource_id BIGINT NULL COMMENT 'Command result', PRIMARY KEY(id), UNIQUE KEY uk_hand_action(tenant_id,actor_id,request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Admin hand-profile command audit and replay receipt';
