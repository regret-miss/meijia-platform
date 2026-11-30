-- V065: 三项"可配置化/可追溯来源"首版骨架（仅 DDL；菜单与权限在 V066）。
-- 背景：以下三处此前都是硬编码或根本不存在，运营无法在不发版的前提下调整，指标也无法追溯：
--   1) 通知文案硬编码在 NotificationDispatcher.TEMPLATES（Map.of 常量），改文案要改代码；
--   2) 售后规则（申请窗口、举证要求、退款比例上限）没有落库，rules_version 恒为 'V1'；
--   3) nail_order 没有任何"承诺发货日期"，导致"准时发货率"无法计算（此前一直标注为暂不提供）。
-- 本迁移只建表/加列，不做任何数据回填：
--   * 通知模板**不预置任何行**——无行时必须保持现有代码兜底行为，预置会改变线上文案与到达范围；
--   * 售后规则、履约 SLA 也不预置行——无行时回退既有硬编码 V1 行为与"无承诺时间"。
-- 回滚：ALTER TABLE nail_order 删除两列与索引，再 DROP 三张表；执行前备份。

SET NAMES utf8mb4;

-- ---------- A 通知模板配置化 ----------
CREATE TABLE nail_notification_template (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL,
 template_code VARCHAR(40) NOT NULL COMMENT '与 outbox event_type 同名，如 ORDER_PAID',
 biz_type VARCHAR(24) NOT NULL COMMENT '写入站内通知的 biz_type',
 title VARCHAR(100) NOT NULL COMMENT '支持 ${key} 占位；未知占位符原样保留，便于运营发现拼写错误',
 body VARCHAR(500) NOT NULL COMMENT '占位符来自 outbox payload 与内置变量 orderNo/orderId/eventType',
 version INT NOT NULL DEFAULT 1 COMMENT '内容修订号，每次修改 +1；用于确认线上文案版本',
 enabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT '停用后回退代码兜底文案，不删除历史通知',
 remark VARCHAR(200) NULL,
 create_by BIGINT NULL COMMENT '创建操作人', update_by BIGINT NULL COMMENT '最后修改操作人',
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_notif_template_tenant(tenant_id,id),
 UNIQUE KEY uk_notif_template_code(tenant_id,template_code),
 KEY idx_notif_template_enabled(tenant_id,enabled,template_code),
 CONSTRAINT ck_notif_template_biz CHECK(biz_type IN ('ORDER','AFTERSALE','DESIGN','SYSTEM'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户级通知文案；派发时"启用模板优先、缺行回退代码常量"';

-- ---------- B 售后规则配置化 ----------
CREATE TABLE nail_after_sale_rule (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL,
 rules_version VARCHAR(16) NOT NULL COMMENT '规则版本号，冻结写入 nail_after_sale.rules_version',
 apply_window_days INT NOT NULL DEFAULT 15 COMMENT '申请窗口：支付成功后 N 天内可申请；0 表示不限制',
 evidence_required TINYINT(1) NOT NULL DEFAULT 1 COMMENT '待业务定义：首版落库但不参与校验',
 max_refund_ratio_bp INT NOT NULL DEFAULT 10000 COMMENT '期望退款金额占订单额上限（万分比，10000=100%）',
 auto_approve_amount_cent BIGINT NOT NULL DEFAULT 0 COMMENT '待业务定义：首版落库但不参与校验（0=不自动通过）',
 enabled TINYINT(1) NOT NULL DEFAULT 1,
 effective_from DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '生效时间；取生效时间最新的启用行',
 remark VARCHAR(200) NULL,
 create_by BIGINT NULL, update_by BIGINT NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_as_rule_tenant(tenant_id,id),
 UNIQUE KEY uk_as_rule_version(tenant_id,rules_version),
 KEY idx_as_rule_effective(tenant_id,enabled,effective_from,id),
 CONSTRAINT ck_as_rule_window CHECK(apply_window_days BETWEEN 0 AND 365),
 CONSTRAINT ck_as_rule_ratio CHECK(max_refund_ratio_bp BETWEEN 0 AND 10000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户级售后规则；无生效行时回退硬编码 V1 行为（窗口与比例均不限制）';

-- ---------- C 承诺发货日期（准时发货率来源） ----------
CREATE TABLE nail_fulfillment_sla (
 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL,
 promise_days INT NOT NULL COMMENT '承诺发货天数：从支付成功时间起算',
 enabled TINYINT(1) NOT NULL DEFAULT 1,
 effective_from DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '生效时间；取生效时间最新的启用行',
 remark VARCHAR(200) NULL,
 create_by BIGINT NULL, update_by BIGINT NULL,
 create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_fulfillment_sla_tenant(tenant_id,id),
 UNIQUE KEY uk_fulfillment_sla_effective(tenant_id,effective_from),
 KEY idx_fulfillment_sla_active(tenant_id,enabled,effective_from,id),
 CONSTRAINT ck_fulfillment_sla_days CHECK(promise_days BETWEEN 1 AND 90)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户级履约承诺；支付成功时按当期生效行快照写入订单，之后不重算';

ALTER TABLE `nail_order`
    ADD COLUMN `promised_ship_time` DATETIME(3) NULL
        COMMENT '承诺发货时间（支付成功快照，或管理端人工覆盖）；NULL=无承诺，不计入准时发货率分母' AFTER `complete_time`,
    ADD COLUMN `promised_ship_source` VARCHAR(16) NULL
        COMMENT 'SLA=按当期规则自动写入 / MANUAL=管理端人工覆盖（必须带原因）' AFTER `promised_ship_time`,
    ADD KEY `idx_order_promised_ship` (`tenant_id`, `promised_ship_time`),
    ADD CONSTRAINT `ck_order_promise_source`
        CHECK (`promised_ship_source` IS NULL OR `promised_ship_source` IN ('SLA', 'MANUAL'));

-- 人工覆盖的原因不落订单列，而是写进 nail_order_transition（reason + operator_id），
-- 与订单其它人工操作共用同一份追加式审计；也避免新增一列自由文本被消费者侧订单接口读走。