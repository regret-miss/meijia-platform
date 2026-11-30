-- F08: artisan certification, skills, daily capacity and order assignment. Depends on V052.
SET NAMES utf8mb4;
CREATE TABLE nail_artisan (
 id BIGINT NOT NULL COMMENT 'Artisan id', tenant_id VARCHAR(20) NOT NULL, user_id BIGINT NOT NULL COMMENT 'Restricted admin account',
 display_name VARCHAR(60) NOT NULL, phone_cipher VARCHAR(512) NULL COMMENT 'Encrypted contact',
 status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ACTIVE/SUSPENDED',
 create_request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Idempotent registration key',
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_artisan_tenant(tenant_id,id), UNIQUE KEY uk_artisan_user(tenant_id,user_id),
 UNIQUE KEY uk_artisan_request(tenant_id,create_request_id), CONSTRAINT ck_artisan_status CHECK(status IN ('PENDING','ACTIVE','SUSPENDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Certified artisan linked to a restricted admin account';

CREATE TABLE nail_artisan_skill (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, artisan_id BIGINT NOT NULL,
 craft_code VARCHAR(40) NOT NULL COMMENT 'Catalog craft code', level VARCHAR(16) NOT NULL DEFAULT 'STANDARD' COMMENT 'STANDARD/SENIOR',
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_artisan_skill_tenant(tenant_id,id),
 UNIQUE KEY uk_artisan_skill(tenant_id,artisan_id,craft_code),
 CONSTRAINT fk_artisan_skill_artisan FOREIGN KEY(tenant_id,artisan_id) REFERENCES nail_artisan(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Craft skills used to filter assignment candidates';

CREATE TABLE nail_artisan_capacity (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, artisan_id BIGINT NOT NULL, work_date DATE NOT NULL,
 capacity INT NOT NULL COMMENT 'Daily order slots', used INT NOT NULL DEFAULT 0,
 version INT NOT NULL DEFAULT 0, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_artisan_cap_tenant(tenant_id,id), UNIQUE KEY uk_artisan_cap_day(tenant_id,artisan_id,work_date),
 CONSTRAINT fk_artisan_cap_artisan FOREIGN KEY(tenant_id,artisan_id) REFERENCES nail_artisan(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Daily slots; accepted assignment consumes one slot via conditional update';

CREATE TABLE nail_order_assignment (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, order_id BIGINT NOT NULL, artisan_id BIGINT NOT NULL,
 attempt INT NOT NULL DEFAULT 1 COMMENT 'Reassignment round', status VARCHAR(16) NOT NULL DEFAULT 'OFFERED' COMMENT 'OFFERED/ACCEPTED/REJECTED/EXPIRED/CANCELLED',
 offer_request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Idempotent dispatch key',
 offered_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), deadline_time DATETIME(3) NOT NULL COMMENT 'Acceptance cutoff',
 respond_time DATETIME(3) NULL, reason VARCHAR(200) NULL COMMENT 'Rejection or cancel reason', operator_id BIGINT NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_assignment_tenant(tenant_id,id), UNIQUE KEY uk_assignment_offer(tenant_id,order_id,attempt,offer_request_id),
 KEY idx_assignment_artisan(tenant_id,artisan_id,status,id), KEY idx_assignment_order(tenant_id,order_id,attempt),
 CONSTRAINT fk_assignment_order FOREIGN KEY(tenant_id,order_id) REFERENCES nail_order(tenant_id,id),
 CONSTRAINT fk_assignment_artisan FOREIGN KEY(tenant_id,artisan_id) REFERENCES nail_artisan(tenant_id,id),
 CONSTRAINT ck_assignment_status CHECK(status IN ('OFFERED','ACCEPTED','REJECTED','EXPIRED','CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Dispatch offer with acceptance deadline; one ACCEPTED row per order attempt';

CREATE TABLE nail_assignment_event (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, assignment_id BIGINT NOT NULL,
 operation VARCHAR(24) NOT NULL COMMENT 'OFFER/ACCEPT/REJECT/EXPIRE/CANCEL', from_status VARCHAR(16) NULL, to_status VARCHAR(16) NULL,
 request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL, reason VARCHAR(200) NULL,
 operator_type VARCHAR(16) NOT NULL DEFAULT 'SYSTEM', operator_id BIGINT NULL, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_assignment_event_tenant(tenant_id,id), KEY idx_assignment_event(tenant_id,assignment_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Append-only assignment audit';
