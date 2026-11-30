-- F07: payment orders, transactions, webhook notifications, refunds and reconciliation. Depends on V052.
SET NAMES utf8mb4;
CREATE TABLE nail_payment_order (
 id BIGINT NOT NULL COMMENT 'Payment order id', tenant_id VARCHAR(20) NOT NULL, order_id BIGINT NOT NULL COMMENT 'Trade order',
 consumer_id BIGINT NOT NULL, amount BIGINT NOT NULL COMMENT 'Payable cents', currency CHAR(3) NOT NULL DEFAULT 'CNY',
 provider VARCHAR(16) NOT NULL DEFAULT 'MOCK' COMMENT 'MOCK/WECHAT', prepay_token VARCHAR(128) NULL COMMENT 'Provider prepay reference',
 status VARCHAR(16) NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED/PAYING/PAID/CLOSED/FAILED',
 pay_request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Idempotent prepay key',
 expire_time DATETIME(3) NOT NULL, paid_time DATETIME(3) NULL, version INT NOT NULL DEFAULT 0,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_payment_order_tenant(tenant_id,id),
 UNIQUE KEY uk_payment_order_request(tenant_id,order_id,pay_request_id), UNIQUE KEY uk_payment_order_active(tenant_id,order_id,status),
 KEY idx_payment_order_consumer(tenant_id,consumer_id,id),
 CONSTRAINT fk_payment_order_order FOREIGN KEY(tenant_id,order_id) REFERENCES nail_order(tenant_id,id),
 CONSTRAINT ck_payment_order_status CHECK(status IN ('CREATED','PAYING','PAID','CLOSED','FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='One active payment attempt per order; replays return the same row';

CREATE TABLE nail_payment_transaction (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, payment_order_id BIGINT NOT NULL, order_id BIGINT NOT NULL,
 provider VARCHAR(16) NOT NULL, provider_txn_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Provider transaction id',
 amount BIGINT NOT NULL COMMENT 'Paid cents', refunded_amount BIGINT NOT NULL DEFAULT 0 COMMENT 'Cumulative refunded cents',
 status VARCHAR(16) NOT NULL DEFAULT 'SUCCESS' COMMENT 'SUCCESS/CLOSED/FAILED',
 notify_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Provider notification id (idempotency)',
 paid_time DATETIME(3) NOT NULL, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_payment_txn_tenant(tenant_id,id),
 UNIQUE KEY uk_payment_txn_notify(tenant_id,notify_id), UNIQUE KEY uk_payment_txn_provider(tenant_id,provider_txn_id),
 CONSTRAINT fk_payment_txn_payment FOREIGN KEY(tenant_id,payment_order_id) REFERENCES nail_payment_order(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Successful payment facts; duplicate notifications dedupe on notify_id';

CREATE TABLE nail_payment_notification (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, provider VARCHAR(16) NOT NULL,
 notify_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL, kind VARCHAR(16) NOT NULL DEFAULT 'PAYMENT' COMMENT 'PAYMENT/REFUND',
 payload JSON NULL COMMENT 'Sanitized callback payload', outcome VARCHAR(16) NOT NULL COMMENT 'PROCESSED/DUPLICATED/REJECTED',
 signature_valid TINYINT(1) NOT NULL DEFAULT 1, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_payment_notify_tenant(tenant_id,id),
 UNIQUE KEY uk_payment_notify(tenant_id,provider,kind,notify_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Raw notification ledger; every callback lands here before business handling';

CREATE TABLE nail_refund_order (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, order_id BIGINT NOT NULL, transaction_id BIGINT NOT NULL COMMENT 'nail_payment_transaction',
 refund_no CHAR(32) NOT NULL COMMENT 'Merchant refund number', amount BIGINT NOT NULL COMMENT 'Refund cents',
 status VARCHAR(16) NOT NULL DEFAULT 'APPLYING' COMMENT 'APPLYING/SUCCESS/FAILED',
 reason VARCHAR(200) NOT NULL, refund_request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Idempotent refund key',
 provider_refund_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL, notify_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 operator_type VARCHAR(16) NOT NULL DEFAULT 'OPERATOR', operator_id BIGINT NULL,
 applied_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), settled_time DATETIME(3) NULL, version INT NOT NULL DEFAULT 0,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_refund_tenant(tenant_id,id), UNIQUE KEY uk_refund_no(refund_no),
 UNIQUE KEY uk_refund_request(tenant_id,order_id,refund_request_id),
 CONSTRAINT fk_refund_txn FOREIGN KEY(tenant_id,transaction_id) REFERENCES nail_payment_transaction(tenant_id,id),
 CONSTRAINT ck_refund_status CHECK(status IN ('APPLYING','SUCCESS','FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Independent refund order; repeated requests return the original refund_no';

CREATE TABLE nail_reconciliation_record (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, biz_date DATE NOT NULL, provider VARCHAR(16) NOT NULL,
 expected_amount BIGINT NOT NULL DEFAULT 0 COMMENT 'Local settled cents', actual_amount BIGINT NOT NULL DEFAULT 0 COMMENT 'Provider bill cents',
 diff_amount BIGINT NOT NULL DEFAULT 0, status VARCHAR(16) NOT NULL DEFAULT 'OK' COMMENT 'OK/DIFF/RESOLVED',
 detail JSON NULL COMMENT 'Mismatched order numbers', resolved_by BIGINT NULL, resolved_time DATETIME(3) NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_recon_tenant(tenant_id,id),
 UNIQUE KEY uk_recon_day(tenant_id,biz_date,provider), CONSTRAINT ck_recon_status CHECK(status IN ('OK','DIFF','RESOLVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Daily local vs provider settlement diff; manual resolution only';
