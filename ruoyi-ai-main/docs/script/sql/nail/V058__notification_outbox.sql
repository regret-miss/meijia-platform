-- F12: transactional outbox, consumer notifications and delivery records. Depends on V052.
SET NAMES utf8mb4;
CREATE TABLE nail_outbox_event (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL,
 event_type VARCHAR(40) NOT NULL COMMENT 'ORDER_PAID/ORDER_ASSIGNED/QC_PASSED/ORDER_SHIPPED/AFTERSALE_RESOLVED/...',
 biz_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Dedupe key, usually order id + stage',
 payload JSON NOT NULL, status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/DISPATCHED/FAILED/DEAD',
 attempt_count INT NOT NULL DEFAULT 0, max_attempts INT NOT NULL DEFAULT 5,
 next_attempt_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), dispatched_time DATETIME(3) NULL,
 last_error VARCHAR(300) NULL, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_outbox_tenant(tenant_id,id), UNIQUE KEY uk_outbox_event(tenant_id,event_type,biz_key),
 KEY idx_outbox_due(tenant_id,status,next_attempt_time,id),
 CONSTRAINT ck_outbox_status CHECK(status IN ('PENDING','DISPATCHED','FAILED','DEAD'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Transactional outbox written in the same transaction as business state; worker retries with backoff';

CREATE TABLE nail_notification (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, consumer_id BIGINT NOT NULL,
 template_code VARCHAR(40) NOT NULL COMMENT 'Business event template', title VARCHAR(100) NOT NULL, body VARCHAR(500) NOT NULL,
 biz_type VARCHAR(24) NOT NULL COMMENT 'ORDER/AFTERSALE/DESIGN/SYSTEM', biz_id BIGINT NOT NULL,
 read_flag TINYINT(1) NOT NULL DEFAULT 0, read_time DATETIME(3) NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_notification_tenant(tenant_id,id),
 KEY idx_notification_consumer(tenant_id,consumer_id,id), KEY idx_notification_unread(tenant_id,consumer_id,read_flag,id),
 CONSTRAINT ck_notification_biz CHECK(biz_type IN ('ORDER','AFTERSALE','DESIGN','SYSTEM'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='In-app notification, the user-visible fact of every delivery';

CREATE TABLE nail_notification_delivery (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, notification_id BIGINT NOT NULL,
 channel VARCHAR(20) NOT NULL COMMENT 'INAPP/WECHAT_SUBSCRIBE/SMS',
 status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SENT/FAILED/SKIPPED',
 attempt_count INT NOT NULL DEFAULT 0, last_error VARCHAR(300) NULL,
 sent_time DATETIME(3) NULL, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_delivery_tenant(tenant_id,id),
 UNIQUE KEY uk_delivery(tenant_id,notification_id,channel),
 KEY idx_delivery_pending(tenant_id,channel,status,id),
 CONSTRAINT fk_delivery_notification FOREIGN KEY(tenant_id,notification_id) REFERENCES nail_notification(tenant_id,id),
 CONSTRAINT ck_delivery_channel CHECK(channel IN ('INAPP','WECHAT_SUBSCRIBE','SMS')),
 CONSTRAINT ck_delivery_status CHECK(status IN ('PENDING','SENT','FAILED','SKIPPED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Per-channel delivery with retry; user unsubscribe marks SKIPPED, never deletes history';
