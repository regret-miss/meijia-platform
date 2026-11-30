-- F09: order conversation, messages with client dedupe and read cursors. Depends on V052 and V054.
SET NAMES utf8mb4;
CREATE TABLE nail_order_conversation (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, order_id BIGINT NOT NULL,
 consumer_id BIGINT NOT NULL, artisan_id BIGINT NULL COMMENT 'Assigned artisan, filled at dispatch',
 status VARCHAR(16) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CLOSED',
 close_reason VARCHAR(200) NULL, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_order_conv_tenant(tenant_id,id), UNIQUE KEY uk_order_conv_order(tenant_id,order_id),
 CONSTRAINT fk_order_conv_order FOREIGN KEY(tenant_id,order_id) REFERENCES nail_order(tenant_id,id),
 CONSTRAINT ck_order_conv_status CHECK(status IN ('OPEN','CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='One conversation per order; participants are consumer, assigned artisan and operators';

CREATE TABLE nail_order_message (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, conversation_id BIGINT NOT NULL,
 sender_type VARCHAR(16) NOT NULL COMMENT 'CONSUMER/ARTISAN/OPERATOR/SYSTEM', sender_id BIGINT NULL COMMENT 'Null for SYSTEM',
 client_message_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Client dedupe key, server-generated for SYSTEM',
 event_type VARCHAR(32) NULL COMMENT 'Structured system event: DESIGN_CONFIRMED/SIZE_CONFIRMED/REVISION_APPROVED; null for chat text',
 body VARCHAR(2000) NULL COMMENT 'Chat text; null for structured events',
 payload JSON NULL COMMENT 'Structured event payload or attachment descriptors',
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_order_msg_tenant(tenant_id,id),
 UNIQUE KEY uk_order_msg_client(tenant_id,conversation_id,sender_type,sender_id,client_message_id),
 KEY idx_order_msg_conv(tenant_id,conversation_id,id),
 CONSTRAINT fk_order_msg_conv FOREIGN KEY(tenant_id,conversation_id) REFERENCES nail_order_conversation(tenant_id,id),
 CONSTRAINT ck_order_msg_sender CHECK(sender_type IN ('CONSUMER','ARTISAN','OPERATOR','SYSTEM'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Database is the fact source; weak-network resends dedupe on client_message_id';

CREATE TABLE nail_message_read_cursor (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, conversation_id BIGINT NOT NULL,
 reader_type VARCHAR(16) NOT NULL COMMENT 'CONSUMER/ARTISAN/OPERATOR', reader_id BIGINT NOT NULL,
 last_read_message_id BIGINT NOT NULL DEFAULT 0, update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_read_cursor_tenant(tenant_id,id),
 UNIQUE KEY uk_read_cursor(tenant_id,conversation_id,reader_type,reader_id),
 CONSTRAINT fk_read_cursor_conv FOREIGN KEY(tenant_id,conversation_id) REFERENCES nail_order_conversation(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Per-reader cursor for unread counts and offline catch-up';
