-- F11: after-sale requests, evidence, actions and responsibility decisions. Depends on V052.
SET NAMES utf8mb4;
CREATE TABLE nail_after_sale (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, order_id BIGINT NOT NULL, consumer_id BIGINT NOT NULL,
 type VARCHAR(16) NOT NULL COMMENT 'REDO/PART_REFUND/FULL_REFUND',
 status VARCHAR(20) NOT NULL DEFAULT 'APPLIED' COMMENT 'APPLIED/PROCESSING/WAITING_CUSTOMER/RESOLVED/REJECTED/CLOSED',
 reason VARCHAR(500) NOT NULL, expected_amount BIGINT NULL COMMENT 'Consumer requested cents',
 rules_version VARCHAR(16) NOT NULL DEFAULT 'V1' COMMENT 'Frozen after-sale rules at application',
 apply_request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Idempotent application key',
 resolved_time DATETIME(3) NULL, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_aftersale_tenant(tenant_id,id),
 UNIQUE KEY uk_aftersale_request(tenant_id,order_id,apply_request_id),
 KEY idx_aftersale_status(tenant_id,status,id), KEY idx_aftersale_consumer(tenant_id,consumer_id,id),
 CONSTRAINT fk_aftersale_order FOREIGN KEY(tenant_id,order_id) REFERENCES nail_order(tenant_id,id),
 CONSTRAINT ck_aftersale_type CHECK(type IN ('REDO','PART_REFUND','FULL_REFUND')),
 CONSTRAINT ck_aftersale_status CHECK(status IN ('APPLIED','PROCESSING','WAITING_CUSTOMER','RESOLVED','REJECTED','CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='After-sale case; rules version frozen at application, refund executes through payment domain';

CREATE TABLE nail_after_sale_item (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, after_sale_id BIGINT NOT NULL, order_item_id BIGINT NOT NULL,
 quantity INT NOT NULL DEFAULT 1, amount BIGINT NOT NULL COMMENT 'Requested refund cents for this line',
 PRIMARY KEY(id), UNIQUE KEY uk_aftersale_item_tenant(tenant_id,id), UNIQUE KEY uk_aftersale_item(tenant_id,after_sale_id,order_item_id),
 CONSTRAINT fk_aftersale_item_case FOREIGN KEY(tenant_id,after_sale_id) REFERENCES nail_after_sale(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Per-line claim quantities and amounts';

CREATE TABLE nail_after_sale_evidence (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, after_sale_id BIGINT NOT NULL,
 file_key VARCHAR(300) NOT NULL COMMENT 'Private object key, never a URL', media_type VARCHAR(32) NOT NULL,
 uploaded_by BIGINT NOT NULL, uploaded_by_type VARCHAR(16) NOT NULL DEFAULT 'CONSUMER',
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_aftersale_evidence_tenant(tenant_id,id),
 KEY idx_aftersale_evidence(tenant_id,after_sale_id,id),
 CONSTRAINT fk_aftersale_evidence_case FOREIGN KEY(tenant_id,after_sale_id) REFERENCES nail_after_sale(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Evidence files resolved through short-lived signed URLs only';

CREATE TABLE nail_after_sale_action (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, after_sale_id BIGINT NOT NULL,
 request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 operation VARCHAR(32) NOT NULL COMMENT 'APPROVE/REJECT/REQUEST_EVIDENCE/EXECUTE_REDO/EXECUTE_REFUND/CLOSE',
 from_status VARCHAR(20) NULL, to_status VARCHAR(20) NULL, note VARCHAR(500) NULL,
 operator_type VARCHAR(16) NOT NULL DEFAULT 'OPERATOR', operator_id BIGINT NULL, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_aftersale_action_tenant(tenant_id,id),
 UNIQUE KEY uk_aftersale_action_request(tenant_id,after_sale_id,request_id),
 KEY idx_aftersale_action(tenant_id,after_sale_id,id),
 CONSTRAINT fk_aftersale_action_case FOREIGN KEY(tenant_id,after_sale_id) REFERENCES nail_after_sale(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Append-only after-sale audit with idempotent operations';

CREATE TABLE nail_responsibility_decision (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, after_sale_id BIGINT NOT NULL,
 responsibility VARCHAR(24) NOT NULL COMMENT 'PLATFORM/DESIGN_REVIEW/ARTISAN/LOGISTICS/CUSTOMER_MEASURE/FORCE_MAJEURE',
 decision VARCHAR(16) NOT NULL COMMENT 'REDO/REFUND/PARTIAL/DENY', refund_amount BIGINT NOT NULL DEFAULT 0,
 note VARCHAR(500) NULL, decided_by BIGINT NOT NULL, request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_responsibility_tenant(tenant_id,id),
 UNIQUE KEY uk_responsibility_request(tenant_id,after_sale_id,request_id),
 CONSTRAINT fk_responsibility_case FOREIGN KEY(tenant_id,after_sale_id) REFERENCES nail_after_sale(tenant_id,id),
 CONSTRAINT ck_responsibility_type CHECK(responsibility IN ('PLATFORM','DESIGN_REVIEW','ARTISAN','LOGISTICS','CUSTOMER_MEASURE','FORCE_MAJEURE')),
 CONSTRAINT ck_responsibility_decision CHECK(decision IN ('REDO','REFUND','PARTIAL','DENY'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Manual responsibility ruling; P0 keeps human judgment, outcome drives refund/redo';
