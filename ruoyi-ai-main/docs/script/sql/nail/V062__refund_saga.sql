-- V062: 退款 Saga 受理态持久化 + 退款状态审计轨迹。
-- 背景：createRefund 从"单大事务（网络调用在内）"重构为"短事务 + 恢复调度器"。
-- 受理行（APPLYING）在渠道提交前落库，崩溃后由调度器查单/重提交收敛；
-- after_sale_id 关联售后单（管理端直接退款为 NULL）；
-- attempt_count/next_attempt_time 承载有界重试与指数退避。
ALTER TABLE nail_refund_order
    ADD COLUMN after_sale_id BIGINT NULL COMMENT '售后单id；管理端直接退款为NULL' AFTER operator_id,
    ADD COLUMN attempt_count INT NOT NULL DEFAULT 0 COMMENT '渠道提交尝试次数（恢复调度器有界重试）' AFTER after_sale_id,
    ADD COLUMN next_attempt_time DATETIME(3) NULL COMMENT '恢复调度器下次处理时间；NULL=待处理' AFTER attempt_count,
    ADD KEY idx_refund_applying (status, next_attempt_time);

CREATE TABLE nail_refund_transition (
    id BIGINT NOT NULL COMMENT '流水id',
    tenant_id VARCHAR(20) NOT NULL COMMENT '租户id',
    refund_id BIGINT NOT NULL COMMENT '退款单id',
    from_status VARCHAR(16) NULL COMMENT '迁移前状态；受理为首个节点时为空',
    to_status VARCHAR(16) NOT NULL COMMENT '迁移后状态',
    operation VARCHAR(32) NOT NULL COMMENT '操作名：APPLY/SUBMIT/QUERY_PENDING/SETTLE/FAIL',
    request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '幂等键（与状态机 request_id 同源）',
    operator_type VARCHAR(16) NULL COMMENT '操作者类型：OPERATOR/SYSTEM/RECOVERY',
    operator_id BIGINT NULL,
    detail VARCHAR(300) NULL COMMENT '摘要（渠道错误码等，不含敏感信息）',
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_refund_transition_tenant (tenant_id, id),
    KEY idx_refund_transition_refund (tenant_id, refund_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='退款单状态流转审计';

-- 回滚说明：
-- DROP TABLE IF EXISTS nail_refund_transition;
-- ALTER TABLE nail_refund_order DROP KEY idx_refund_applying,
--   DROP COLUMN next_attempt_time, DROP COLUMN attempt_count, DROP COLUMN after_sale_id;