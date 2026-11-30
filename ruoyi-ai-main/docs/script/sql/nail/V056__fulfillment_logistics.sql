-- F10: production tasks, progress, quality inspection gate, shipment and logistics events. Depends on V052 and V054.
SET NAMES utf8mb4;
CREATE TABLE nail_production_task (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, order_id BIGINT NOT NULL, assignment_id BIGINT NOT NULL COMMENT 'Accepted assignment',
 artisan_id BIGINT NOT NULL, round INT NOT NULL DEFAULT 1 COMMENT 'Rework rounds never overwrite history',
 status VARCHAR(20) NOT NULL DEFAULT 'PRODUCING' COMMENT 'PRODUCING/QUALITY_CHECK/REWORK/READY_TO_SHIP/CANCELLED',
 started_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), ready_time DATETIME(3) NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_production_tenant(tenant_id,id),
 UNIQUE KEY uk_production_order_round(tenant_id,order_id,round),
 CONSTRAINT fk_production_order FOREIGN KEY(tenant_id,order_id) REFERENCES nail_order(tenant_id,id),
 CONSTRAINT fk_production_assignment FOREIGN KEY(tenant_id,assignment_id) REFERENCES nail_order_assignment(tenant_id,id),
 CONSTRAINT ck_production_status CHECK(status IN ('PRODUCING','QUALITY_CHECK','REWORK','READY_TO_SHIP','CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Production per accepted assignment; QUALITY_CHECK->READY_TO_SHIP requires a passing latest inspection';

CREATE TABLE nail_production_progress (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, task_id BIGINT NOT NULL,
 node VARCHAR(32) NOT NULL COMMENT 'BASE/COLOR/DECOR/CURING/FINISH/PACK', images JSON NULL COMMENT 'Private object keys',
 note VARCHAR(500) NULL, operator_id BIGINT NOT NULL, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_progress_tenant(tenant_id,id), KEY idx_progress_task(tenant_id,task_id,id),
 CONSTRAINT fk_progress_task FOREIGN KEY(tenant_id,task_id) REFERENCES nail_production_task(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Key-node progress records with photo evidence';

CREATE TABLE nail_quality_inspection (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, order_id BIGINT NOT NULL, task_id BIGINT NOT NULL, round INT NOT NULL,
 template_version VARCHAR(16) NOT NULL DEFAULT 'V1', result VARCHAR(8) NOT NULL COMMENT 'PASS/FAIL',
 inspector_id BIGINT NOT NULL, request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 fail_reasons JSON NULL COMMENT 'Failed item codes', create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_inspection_tenant(tenant_id,id),
 UNIQUE KEY uk_inspection_request(tenant_id,task_id,round,request_id),
 KEY idx_inspection_task(tenant_id,task_id,round,id),
 CONSTRAINT fk_inspection_task FOREIGN KEY(tenant_id,task_id) REFERENCES nail_production_task(tenant_id,id),
 CONSTRAINT ck_inspection_result CHECK(result IN ('PASS','FAIL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Inspection rounds; failing rounds are preserved and force REWORK';

CREATE TABLE nail_quality_item (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, inspection_id BIGINT NOT NULL,
 item_code VARCHAR(32) NOT NULL COMMENT 'SIZE/PATTERN/COLOR_DIFF/FIXTURE/SURFACE/PACKING/MANIFEST',
 result VARCHAR(8) NOT NULL COMMENT 'PASS/FAIL/NA', note VARCHAR(200) NULL,
 PRIMARY KEY(id), UNIQUE KEY uk_quality_item_tenant(tenant_id,id),
 UNIQUE KEY uk_quality_item(tenant_id,inspection_id,item_code),
 CONSTRAINT fk_quality_item_inspection FOREIGN KEY(tenant_id,inspection_id) REFERENCES nail_quality_inspection(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Checklist item results per inspection';

CREATE TABLE nail_shipment (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, order_id BIGINT NOT NULL,
 carrier_code VARCHAR(20) NOT NULL COMMENT 'Provider carrier code', tracking_no VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'SHIPPED' COMMENT 'SHIPPED/DELIVERED/RETURNED',
 ship_request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Idempotent ship key',
 shipped_time DATETIME(3) NOT NULL, delivered_time DATETIME(3) NULL, auto_confirm_deadline DATETIME(3) NULL COMMENT 'Auto-receive after config days',
 operator_id BIGINT NOT NULL, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_shipment_tenant(tenant_id,id), UNIQUE KEY uk_shipment_tracking(tenant_id,carrier_code,tracking_no),
 UNIQUE KEY uk_shipment_order(tenant_id,order_id), UNIQUE KEY uk_shipment_request(tenant_id,order_id,ship_request_id),
 CONSTRAINT fk_shipment_order FOREIGN KEY(tenant_id,order_id) REFERENCES nail_order(tenant_id,id),
 CONSTRAINT ck_shipment_status CHECK(status IN ('SHIPPED','DELIVERED','RETURNED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='One shipment per order; tracking number set at dispatch only';

CREATE TABLE nail_logistics_event (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, shipment_id BIGINT NOT NULL,
 event_time DATETIME(3) NOT NULL, status VARCHAR(32) NOT NULL COMMENT 'Provider event status',
 description VARCHAR(300) NULL, event_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Provider event dedupe hash',
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_logistics_event_tenant(tenant_id,id), UNIQUE KEY uk_logistics_event(tenant_id,shipment_id,event_hash),
 CONSTRAINT fk_logistics_shipment FOREIGN KEY(tenant_id,shipment_id) REFERENCES nail_shipment(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Append-only provider events; replays dedupe on event_hash';
