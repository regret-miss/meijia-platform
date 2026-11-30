-- F06: quote, order with four orthogonal states and immutable snapshots. Depends on V046, V047, V048 and consumer tables.
SET NAMES utf8mb4;
CREATE TABLE nail_quote (
 id BIGINT NOT NULL COMMENT 'Quote id', tenant_id VARCHAR(20) NOT NULL COMMENT 'Tenant', consumer_id BIGINT NOT NULL COMMENT 'Consumer',
 items JSON NOT NULL COMMENT 'Immutable priced items [{skuId,productId,name,unitAmount,quantity,amount}]',
 item_amount BIGINT NOT NULL COMMENT 'Goods total cents', fee_amount BIGINT NOT NULL DEFAULT 0 COMMENT 'Service/calibration fee cents',
 shipping_amount BIGINT NOT NULL DEFAULT 0 COMMENT 'Shipping cents', total_amount BIGINT NOT NULL COMMENT 'Quoted total cents',
 currency CHAR(3) NOT NULL DEFAULT 'CNY', quote_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Canonical items SHA256',
 status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/CONSUMED/EXPIRED',
 expires_at DATETIME(3) NOT NULL COMMENT 'Quoted validity', version INT NOT NULL DEFAULT 0 COMMENT 'Optimistic version',
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_quote_tenant(tenant_id,id), KEY idx_quote_consumer(tenant_id,consumer_id,id),
 KEY idx_quote_status(tenant_id,status,expires_at), CONSTRAINT ck_quote_status CHECK(status IN ('ACTIVE','CONSUMED','EXPIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Server-signed price quote; order creation recomputes and never trusts client amounts';

CREATE TABLE nail_order (
 id BIGINT NOT NULL COMMENT 'Order id', tenant_id VARCHAR(20) NOT NULL COMMENT 'Tenant', consumer_id BIGINT NOT NULL COMMENT 'Consumer',
 order_no CHAR(32) NOT NULL COMMENT 'Platform order number', short_no CHAR(16) NOT NULL COMMENT 'User-visible short number',
 order_status VARCHAR(20) NOT NULL DEFAULT 'PENDING_PAYMENT' COMMENT 'PENDING_PAYMENT/CONFIRMED/CANCELLED/COMPLETED/CLOSED',
 payment_status VARCHAR(20) NOT NULL DEFAULT 'UNPAID' COMMENT 'UNPAID/PAYING/PAID/REFUNDING/PART_REFUNDED/REFUNDED/FAILED',
 fulfillment_status VARCHAR(20) NOT NULL DEFAULT 'UNASSIGNED' COMMENT 'UNASSIGNED/ASSIGNED/ACCEPTED/PRODUCING/QUALITY_CHECK/REWORK/READY_TO_SHIP/SHIPPED/RECEIVED',
 after_sale_status VARCHAR(20) NOT NULL DEFAULT 'NONE' COMMENT 'NONE/APPLIED/PROCESSING/WAITING_CUSTOMER/RESOLVED/REJECTED/CLOSED',
 quote_id BIGINT NULL COMMENT 'Accepted quote', design_version_id BIGINT NULL COMMENT 'Confirmed design candidate',
 hand_profile_version_id BIGINT NULL COMMENT 'Confirmed sizing version',
 item_amount BIGINT NOT NULL COMMENT 'Goods total cents', fee_amount BIGINT NOT NULL DEFAULT 0, shipping_amount BIGINT NOT NULL DEFAULT 0,
 total_amount BIGINT NOT NULL COMMENT 'Payable cents', currency CHAR(3) NOT NULL DEFAULT 'CNY',
 design_snapshot JSON NULL COMMENT 'Immutable design reference snapshot', size_snapshot JSON NULL COMMENT 'Immutable sizing snapshot',
 price_snapshot JSON NOT NULL COMMENT 'Immutable price computation snapshot', address_snapshot JSON NULL COMMENT 'Ciphered immutable delivery snapshot',
 cancel_reason VARCHAR(200) NULL, complete_time DATETIME(3) NULL, version INT NOT NULL DEFAULT 0 COMMENT 'Optimistic version',
 create_request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Idempotent creation key',
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_order_tenant(tenant_id,id), UNIQUE KEY uk_order_no(order_no), UNIQUE KEY uk_order_short(short_no),
 UNIQUE KEY uk_order_create_request(tenant_id,consumer_id,create_request_id),
 KEY idx_order_consumer(tenant_id,consumer_id,id), KEY idx_order_status(tenant_id,order_status,id),
 CONSTRAINT fk_order_quote FOREIGN KEY(tenant_id,quote_id) REFERENCES nail_quote(tenant_id,id),
 CONSTRAINT fk_order_design FOREIGN KEY(tenant_id,design_version_id) REFERENCES nail_design_version(tenant_id,id),
 CONSTRAINT fk_order_hand_version FOREIGN KEY(tenant_id,hand_profile_version_id) REFERENCES nail_hand_profile_version(tenant_id,id),
 CONSTRAINT ck_order_status CHECK(order_status IN ('PENDING_PAYMENT','CONFIRMED','CANCELLED','COMPLETED','CLOSED')),
 CONSTRAINT ck_order_payment CHECK(payment_status IN ('UNPAID','PAYING','PAID','REFUNDING','PART_REFUNDED','REFUNDED','FAILED')),
 CONSTRAINT ck_order_fulfillment CHECK(fulfillment_status IN ('UNASSIGNED','ASSIGNED','ACCEPTED','PRODUCING','QUALITY_CHECK','REWORK','READY_TO_SHIP','SHIPPED','RECEIVED')),
 CONSTRAINT ck_order_aftersale CHECK(after_sale_status IN ('NONE','APPLIED','PROCESSING','WAITING_CUSTOMER','RESOLVED','REJECTED','CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Custom trade order; four orthogonal state dimensions moved only by NailOrderStateService';

CREATE TABLE nail_order_item (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, order_id BIGINT NOT NULL,
 sku_id BIGINT NOT NULL COMMENT 'Catalog SKU', product_id BIGINT NOT NULL, name VARCHAR(100) NOT NULL COMMENT 'Display name snapshot',
 unit_amount BIGINT NOT NULL COMMENT 'Unit cents', quantity INT NOT NULL, amount BIGINT NOT NULL COMMENT 'Line cents',
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_order_item_tenant(tenant_id,id), KEY idx_order_item_order(tenant_id,order_id,id),
 CONSTRAINT fk_order_item_order FOREIGN KEY(tenant_id,order_id) REFERENCES nail_order(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Order line items with frozen catalog reference and price';

CREATE TABLE nail_order_transition (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, order_id BIGINT NOT NULL,
 request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL, request_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 operation VARCHAR(40) NOT NULL COMMENT 'CREATE/CANCEL/PAY_SUCCESS/ASSIGN/PRODUCE/QUALIFY/SHIP/RECEIVE/COMPLETE/CLOSE/REFUND_*',
 order_from VARCHAR(20) NULL, order_to VARCHAR(20) NULL, payment_from VARCHAR(20) NULL, payment_to VARCHAR(20) NULL,
 fulfillment_from VARCHAR(20) NULL, fulfillment_to VARCHAR(20) NULL, aftersale_from VARCHAR(20) NULL, aftersale_to VARCHAR(20) NULL,
 reason VARCHAR(200) NULL, operator_type VARCHAR(16) NOT NULL DEFAULT 'SYSTEM' COMMENT 'CONSUMER/OPERATOR/ARTISAN/SYSTEM',
 operator_id BIGINT NULL, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_order_transition_tenant(tenant_id,id),
 KEY idx_order_transition_order(tenant_id,order_id,id), KEY idx_order_transition_request(tenant_id,request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Append-only order state audit; one row per state-changing operation';
