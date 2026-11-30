-- F03: immutable content revisions, private assets and story cards. Depends on V032.
-- Rollback: stop culture writes, back up all four tables and referenced objects, then restore the release backup.
-- Never drop content referenced by design/order snapshots. Apply through the release pipeline only.
SET NAMES utf8mb4;

ALTER TABLE nail_culture_action MODIFY reason_code VARCHAR(500) NULL COMMENT 'Controlled reason code or editorial review explanation';

CREATE TABLE nail_culture_element (
    id BIGINT NOT NULL COMMENT 'Stable element identifier',
    tenant_id VARCHAR(20) NOT NULL COMMENT 'Owning tenant',
    ip_id BIGINT NOT NULL COMMENT 'Owning cultural IP',
    element_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Tenant unique editorial code',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT 'Creation UTC time',
    PRIMARY KEY (id), UNIQUE KEY uk_culture_element_tenant (tenant_id,id),
    UNIQUE KEY uk_culture_element_code (tenant_id,element_code),
    KEY idx_culture_element_ip (tenant_id,ip_id,id),
    CONSTRAINT fk_culture_element_ip FOREIGN KEY (tenant_id,ip_id) REFERENCES nail_culture_ip(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Stable cultural element; published data lives in immutable revisions';

CREATE TABLE nail_culture_asset (
    id BIGINT NOT NULL COMMENT 'Asset identifier',
    tenant_id VARCHAR(20) NOT NULL COMMENT 'Owning tenant',
    ip_id BIGINT NOT NULL COMMENT 'Owning cultural IP',
    asset_kind VARCHAR(16) NOT NULL COMMENT 'IMAGE or LICENSE_FILE',
    original_key VARCHAR(512) NOT NULL COMMENT 'Private object key; never returned in API',
    derivative_key VARCHAR(512) NULL COMMENT 'EXIF-free JPEG derivative key',
    content_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Original digest',
    byte_size INT NOT NULL COMMENT 'Original byte count',
    mime_type VARCHAR(64) NOT NULL COMMENT 'Validated content type',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
    uploaded_by BIGINT NOT NULL COMMENT 'Operator who uploaded',
    reviewed_by BIGINT NULL COMMENT 'Independent review operator',
    review_reason VARCHAR(500) NULL COMMENT 'Review explanation',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT 'Upload UTC time',
    PRIMARY KEY (id), UNIQUE KEY uk_culture_asset_tenant (tenant_id,id),
    KEY idx_culture_asset_ip (tenant_id,ip_id,id),
    CONSTRAINT fk_culture_asset_ip FOREIGN KEY (tenant_id,ip_id) REFERENCES nail_culture_ip(tenant_id,id),
    CONSTRAINT ck_culture_asset_kind CHECK (asset_kind IN ('IMAGE','LICENSE_FILE')),
    CONSTRAINT ck_culture_asset_status CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    CONSTRAINT ck_culture_asset_size CHECK (byte_size BETWEEN 1 AND 10485760)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Private cultural originals and reviewed display derivatives';

CREATE TABLE nail_culture_element_version (
    id BIGINT NOT NULL COMMENT 'Immutable revision identifier used by snapshots',
    tenant_id VARCHAR(20) NOT NULL COMMENT 'Owning tenant',
    element_id BIGINT NOT NULL COMMENT 'Stable element identifier',
    version_number INT NOT NULL COMMENT 'Monotonic revision number',
    name VARCHAR(120) NOT NULL COMMENT 'Consumer-facing name',
    description VARCHAR(2000) NOT NULL COMMENT 'Plain text description',
    craft_notes VARCHAR(2000) NOT NULL COMMENT 'Production usage restrictions',
    license_id BIGINT NOT NULL COMMENT 'Exact immutable license version',
    asset_id BIGINT NOT NULL COMMENT 'Reviewed display image',
    evidence_asset_id BIGINT NOT NULL COMMENT 'Private license original matching license digest',
    region_code VARCHAR(32) NOT NULL COMMENT 'Exact publication region',
    channel_code VARCHAR(32) NOT NULL COMMENT 'Exact publication channel',
    content_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Hash of content, story and references',
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/REVIEW/PUBLISHED/REJECTED/RETIRED',
    lock_version INT NOT NULL DEFAULT 0 COMMENT 'Optimistic command version',
    created_by BIGINT NOT NULL COMMENT 'Editorial operator',
    reviewed_by BIGINT NULL COMMENT 'Publication operator',
    review_reason VARCHAR(500) NULL COMMENT 'Review or retirement explanation',
    published_time DATETIME(3) NULL COMMENT 'Publication UTC time',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT 'Revision creation UTC time',
    PRIMARY KEY (id), UNIQUE KEY uk_culture_revision_tenant (tenant_id,id),
    UNIQUE KEY uk_culture_revision_number (tenant_id,element_id,version_number),
    KEY idx_culture_revision_catalog (tenant_id,status,channel_code,region_code,id),
    CONSTRAINT fk_culture_revision_element FOREIGN KEY (tenant_id,element_id) REFERENCES nail_culture_element(tenant_id,id),
    CONSTRAINT fk_culture_revision_license FOREIGN KEY (tenant_id,license_id) REFERENCES nail_culture_license(tenant_id,id),
    CONSTRAINT fk_culture_revision_asset FOREIGN KEY (tenant_id,asset_id) REFERENCES nail_culture_asset(tenant_id,id),
    CONSTRAINT fk_culture_revision_evidence FOREIGN KEY (tenant_id,evidence_asset_id) REFERENCES nail_culture_asset(tenant_id,id),
    CONSTRAINT ck_culture_revision_status CHECK (status IN ('DRAFT','REVIEW','PUBLISHED','REJECTED','RETIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Immutable editorial revisions; only workflow metadata can change';

CREATE TABLE nail_story_card (
    id BIGINT NOT NULL COMMENT 'Same identifier as owning content revision',
    tenant_id VARCHAR(20) NOT NULL COMMENT 'Owning tenant',
    title VARCHAR(120) NOT NULL COMMENT 'Plain text story title',
    body TEXT NOT NULL COMMENT 'Plain text cultural story',
    source_reference VARCHAR(1000) NOT NULL COMMENT 'Traceable cultural source',
    attribution VARCHAR(1000) NOT NULL COMMENT 'Rights holder attribution',
    PRIMARY KEY (id), UNIQUE KEY uk_culture_story_tenant (tenant_id,id),
    CONSTRAINT fk_culture_story_revision FOREIGN KEY (tenant_id,id) REFERENCES nail_culture_element_version(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Immutable story card tied to a content revision';
