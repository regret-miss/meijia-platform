-- F03 文化 IP 与不可变授权版本。依赖 V031；不植入虚构商业授权。
-- tenant_id 始终显式校验；授权新版本只能追加，撤销状态不可恢复。
-- 回滚前停用文化接口并备份；存在使用记录时不得直接删除，应恢复整套发布前备份。
SET NAMES utf8mb4;

CREATE TABLE nail_culture_ip (
    id BIGINT NOT NULL,
    tenant_id VARCHAR(20) NOT NULL,
    name VARCHAR(120) NOT NULL,
    rights_holder VARCHAR(160) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id), UNIQUE KEY uk_culture_ip_tenant (tenant_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文化IP登记；登记本身不代表取得商用授权';

CREATE TABLE nail_culture_license (
    id BIGINT NOT NULL,
    tenant_id VARCHAR(20) NOT NULL,
    ip_id BIGINT NOT NULL,
    version_number INT NOT NULL,
    contract_reference VARCHAR(160) NOT NULL,
    evidence_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    valid_from DATETIME(3) NOT NULL,
    valid_until DATETIME(3) NOT NULL,
    allow_sale BOOLEAN NOT NULL,
    allow_ai_adaptation BOOLEAN NOT NULL,
    allow_training BOOLEAN NOT NULL,
    allow_cross_border BOOLEAN NOT NULL,
    attribution_rule VARCHAR(1000) NOT NULL,
    royalty_basis_points INT NOT NULL,
    terms_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    registered_by BIGINT NOT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    revoked_time DATETIME(3) NULL,
    PRIMARY KEY (id), UNIQUE KEY uk_culture_license_version (tenant_id, ip_id, version_number),
    UNIQUE KEY uk_culture_license_tenant (tenant_id, id),
    KEY idx_culture_license_expiry (tenant_id, status, valid_until, id),
    CONSTRAINT fk_culture_license_ip FOREIGN KEY (tenant_id, ip_id) REFERENCES nail_culture_ip (tenant_id, id),
    CONSTRAINT ck_culture_license_dates CHECK (valid_until > valid_from),
    CONSTRAINT ck_culture_license_royalty CHECK (royalty_basis_points BETWEEN 0 AND 10000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='不可变授权条款快照；仅status/revoked_time可变';

CREATE TABLE nail_culture_license_scope (
    tenant_id VARCHAR(20) NOT NULL,
    license_id BIGINT NOT NULL,
    scope_type VARCHAR(16) NOT NULL COMMENT 'REGION/CHANNEL',
    scope_value VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (tenant_id, license_id, scope_type, scope_value),
    CONSTRAINT fk_culture_scope_license FOREIGN KEY (tenant_id, license_id) REFERENCES nail_culture_license (tenant_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='授权地域/渠道逐项记录，不使用模糊文本匹配';

CREATE TABLE nail_culture_action (
    id BIGINT NOT NULL,
    tenant_id VARCHAR(20) NOT NULL,
    request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    operation VARCHAR(24) NOT NULL,
    payload_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_id BIGINT NOT NULL,
    resource_id BIGINT NULL,
    reason_code VARCHAR(80) NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id), UNIQUE KEY uk_culture_request (tenant_id, request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文化命令幂等回执和审计，同事务填入资源ID';

CREATE TABLE nail_culture_usage_log (
    id BIGINT NOT NULL,
    tenant_id VARCHAR(20) NOT NULL,
    license_id BIGINT NOT NULL,
    ip_id BIGINT NOT NULL,
    subject_type VARCHAR(24) NOT NULL COMMENT 'ELEMENT/DESIGN/ORDER/TRAINING_TASK',
    subject_id BIGINT NOT NULL,
    usage_purpose VARCHAR(24) NOT NULL COMMENT 'DISPLAY/SELL/AI_ADAPT/TRAIN',
    region_code VARCHAR(32) NOT NULL,
    channel_code VARCHAR(32) NOT NULL,
    terms_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    used_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_culture_usage (tenant_id, license_id, subject_type, subject_id, usage_purpose),
    KEY idx_culture_usage_subject (tenant_id, subject_type, subject_id),
    CONSTRAINT fk_culture_usage_license FOREIGN KEY (tenant_id, license_id) REFERENCES nail_culture_license (tenant_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='真实业务服务在事务内写入的授权使用证据';
