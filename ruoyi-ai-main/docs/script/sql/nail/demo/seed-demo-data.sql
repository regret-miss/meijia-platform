-- =====================================================================
-- 美甲管理台 演示数据 seed（dev-only，可重复执行）
-- 目标租户：tenant_id = '000000'
-- 编号约定：8100000000000001xx 单表演示；8100000000000002xx 链式/子表；8100000000000003xx 消费日志
-- 说明：不属于 V0xx 迁移链，仅用于本地把各列表页填充为 1~3 行，并让经营工作台营收≈¥11,000。
--       全部使用 ON DUPLICATE KEY UPDATE 保证幂等（重复执行不报错、不重复插入）。
-- 依赖顺序严格遵守真实外键（77 个 FK）。
-- =====================================================================

-- ---------- 0) 消费者（身份合并 / 隐私工单 外键依赖） ----------
INSERT INTO nail_consumer (id, display_name, status, version, session_epoch, create_time, update_time) VALUES
 (9900003, '演示客户-林悦', 'ACTIVE', 0, 0, NOW() - INTERVAL 20 DAY, NOW() - INTERVAL 20 DAY),
 (9900004, '演示客户-周宁', 'ACTIVE', 0, 0, NOW() - INTERVAL 18 DAY, NOW() - INTERVAL 18 DAY),
 (9900005, '演示客户-陈默', 'ACTIVE', 0, 0, NOW() - INTERVAL 15 DAY, NOW() - INTERVAL 15 DAY),
 (9900006, '演示客户-苏晴', 'ACTIVE', 0, 0, NOW() - INTERVAL 12 DAY, NOW() - INTERVAL 12 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- ---------- A) 单表演示数据 ----------

-- 款式素材（款式库）
INSERT INTO nail_style_asset
 (id, tenant_id, name, source_type, object_key, mime_type, copyright_status, status, ai_usable, tags_json,
  del_flag, create_dept, create_by, create_time, update_time) VALUES
 (810000000000000101, '000000', '湘绣缠枝·赤金', 'ADMIN_UPLOAD', 'demo/style/101.png', 'image/png', 'ORIGINAL',   'ACTIVE',   1, JSON_ARRAY('显白', '通勤'), '0', 103, 1, NOW() - INTERVAL 10 DAY, NOW() - INTERVAL 10 DAY),
 (810000000000000102, '000000', '苗银纹样·月白', 'ADMIN_UPLOAD', 'demo/style/102.png', 'image/png', 'AUTHORIZED', 'ACTIVE',   1, JSON_ARRAY('约会', '秋冬'), '0', 103, 1, NOW() - INTERVAL 9 DAY,  NOW() - INTERVAL 9 DAY),
 (810000000000000103, '000000', '莫兰迪·雾灰',   'ADMIN_UPLOAD', 'demo/style/103.png', 'image/png', 'ORIGINAL',   'INACTIVE', 0, JSON_ARRAY('短甲友好'),     '0', 103, 1, NOW() - INTERVAL 6 DAY,  NOW() - INTERVAL 6 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 美甲师 +2（已有 8000000000000000002 一行）
INSERT INTO nail_artisan (id, tenant_id, user_id, display_name, status, create_request_id, create_time, update_time) VALUES
 (810000000000000104, '000000', 101, '林师傅', 'ACTIVE',  'demo-artisan-2', NOW() - INTERVAL 15 DAY, NOW() - INTERVAL 15 DAY),
 (810000000000000105, '000000', 102, '苏师傅', 'PENDING', 'demo-artisan-3', NOW() - INTERVAL 8 DAY,  NOW() - INTERVAL 8 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_artisan_skill (id, tenant_id, artisan_id, craft_code, level, create_time) VALUES
 (810000000000000106, '000000', 8000000000000000002, 'HAND_PAINTED', 'SENIOR',   NOW() - INTERVAL 15 DAY),
 (810000000000000107, '000000', 810000000000000104,   'PRESS_ON',     'STANDARD', NOW() - INTERVAL 15 DAY),
 (810000000000000108, '000000', 810000000000000105,   'SCULPT',       'STANDARD', NOW() - INTERVAL 8 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_artisan_capacity (id, tenant_id, artisan_id, work_date, capacity, used, version, create_time, update_time) VALUES
 (810000000000000109, '000000', 8000000000000000002, CURDATE(),                8, 2, 0, NOW(), NOW()),
 (810000000000000110, '000000', 810000000000000104,   CURDATE(),                6, 1, 0, NOW(), NOW()),
 (810000000000000111, '000000', 810000000000000105,   CURDATE() + INTERVAL 1 DAY, 6, 0, 0, NOW(), NOW())
ON DUPLICATE KEY UPDATE id=id;

-- 候补
INSERT INTO nail_waitlist
 (id, tenant_id, request_id, customer_id, service_variant_id, preferred_start_time, preferred_end_time,
  status, notified_time, expire_time, del_flag, create_dept, create_by, create_time, update_time) VALUES
 (810000000000000112, '000000', 'demo-wait-001', 9900003, 9900002, NOW() + INTERVAL 2 DAY, NOW() + INTERVAL 2 DAY + INTERVAL 2 HOUR, 'WAITING',   NULL,                NOW() + INTERVAL 5 DAY, '0', 103, 1, NOW() - INTERVAL 2 DAY, NOW() - INTERVAL 2 DAY),
 (810000000000000113, '000000', 'demo-wait-002', 9900004, 9900002, NOW() + INTERVAL 3 DAY, NOW() + INTERVAL 3 DAY + INTERVAL 2 HOUR, 'EXPIRED',   NOW() - INTERVAL 1 DAY, NOW() - INTERVAL 1 DAY, '0', 103, 1, NOW() - INTERVAL 6 DAY, NOW() - INTERVAL 1 DAY),
 (810000000000000114, '000000', 'demo-wait-003', 9900005, 810000000000000127, NOW() + INTERVAL 4 DAY, NOW() + INTERVAL 4 DAY + INTERVAL 2 HOUR, 'CANCELLED', NULL,                NOW() + INTERVAL 6 DAY, '0', 103, 1, NOW() - INTERVAL 4 DAY, NOW() - INTERVAL 1 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 通知模板
INSERT INTO nail_notification_template
 (id, tenant_id, template_code, biz_type, title, body, version, enabled, create_time, update_time) VALUES
 (810000000000000115, '000000', 'ORDER_PAID',      'ORDER',     '订单已支付', '您的订单已支付成功，我们会尽快为您安排制作。', 1, 1, NOW() - INTERVAL 10 DAY, NOW() - INTERVAL 10 DAY),
 (810000000000000116, '000000', 'AFTERSALE_APPLY', 'AFTERSALE', '售后已受理', '您的售后申请已受理，客服会尽快与您联系。',     1, 1, NOW() - INTERVAL 8 DAY,  NOW() - INTERVAL 8 DAY),
 (810000000000000117, '000000', 'DESIGN_READY',    'DESIGN',    '设计待确认', '您的设计方案已生成，请尽快确认。',             2, 1, NOW() - INTERVAL 5 DAY,  NOW() - INTERVAL 3 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 售后规则
INSERT INTO nail_after_sale_rule
 (id, tenant_id, rules_version, apply_window_days, evidence_required, max_refund_ratio_bp, auto_approve_amount_cent,
  enabled, effective_from, create_by, create_time, update_time) VALUES
 (810000000000000118, '000000', 'V1', 15, 0, 10000,    0, 1, NOW() - INTERVAL 30 DAY, 1, NOW() - INTERVAL 30 DAY, NOW() - INTERVAL 30 DAY),
 (810000000000000119, '000000', 'V2', 10, 1, 10000, 5000, 1, NOW() - INTERVAL 15 DAY, 1, NOW() - INTERVAL 15 DAY, NOW() - INTERVAL 15 DAY),
 (810000000000000120, '000000', 'V3', 7,  1,  5000, 3000, 0, NOW() - INTERVAL 3 DAY,  1, NOW() - INTERVAL 3 DAY,  NOW() - INTERVAL 3 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 履约 SLA
INSERT INTO nail_fulfillment_sla
 (id, tenant_id, promise_days, enabled, effective_from, create_by, create_time, update_time) VALUES
 (810000000000000121, '000000', 7,  1, NOW() - INTERVAL 20 DAY, 1, NOW() - INTERVAL 20 DAY, NOW() - INTERVAL 20 DAY),
 (810000000000000122, '000000', 5,  1, NOW() - INTERVAL 10 DAY, 1, NOW() - INTERVAL 10 DAY, NOW() - INTERVAL 10 DAY),
 (810000000000000123, '000000', 3,  0, NOW() - INTERVAL 2 DAY,  1, NOW() - INTERVAL 2 DAY,  NOW() - INTERVAL 2 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 服务规格 +2（已有 9900002 一行）
INSERT INTO nail_service_variant
 (id, tenant_id, service_id, name, price_cent, duration_minute, status, sort, del_flag, create_dept, create_by, create_time, update_time) VALUES
 (810000000000000127, '000000', 9900001, '联调-猫眼款', 26800, 90, '0', 10, '0', 103, 1, NOW() - INTERVAL 12 DAY, NOW() - INTERVAL 12 DAY),
 (810000000000000128, '000000', 9900001, '联调-法式款', 22800, 75, '0', 20, '0', 103, 1, NOW() - INTERVAL 7 DAY,  NOW() - INTERVAL 7 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 文化 IP（文化页主列表读取 nail_culture_ip）
INSERT INTO nail_culture_ip (id, tenant_id, name, rights_holder, description, create_time) VALUES
 (810000000000000130, '000000', '湘绣纹样', '湖南湘绣研究所', '演示用文化 IP：湘绣缠枝纹样。', NOW() - INTERVAL 25 DAY),
 (810000000000000131, '000000', '苗银工艺', '黔东南苗银工坊', '演示用文化 IP：苗族银饰纹样。', NOW() - INTERVAL 22 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 文化素材
INSERT INTO nail_culture_asset
 (id, tenant_id, ip_id, asset_kind, original_key, content_sha256, byte_size, mime_type, status, uploaded_by, create_time) VALUES
 (810000000000000224, '000000', 810000000000000130, 'IMAGE',        'demo/culture/130-a.png', REPEAT('a', 64), 204800, 'image/png', 'APPROVED', 1, NOW() - INTERVAL 20 DAY),
 (810000000000000225, '000000', 810000000000000131, 'LICENSE_FILE', 'demo/culture/131-l.pdf', REPEAT('b', 64), 102400, 'application/pdf', 'PENDING', 1, NOW() - INTERVAL 15 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 文化授权
INSERT INTO nail_culture_license
 (id, tenant_id, ip_id, version_number, contract_reference, evidence_sha256, valid_from, valid_until,
  allow_sale, allow_ai_adaptation, allow_training, allow_cross_border, attribution_rule, royalty_basis_points,
  terms_hash, status, registered_by, create_time) VALUES
 (810000000000000226, '000000', 810000000000000130, 1, 'DEMO-CONTRACT-130', REPEAT('c', 64),
  NOW() - INTERVAL 20 DAY, NOW() + INTERVAL 345 DAY, 1, 1, 0, 0, '署名：湖南湘绣研究所', 500, REPEAT('d', 64), 'ACTIVE', 1, NOW() - INTERVAL 20 DAY),
 (810000000000000227, '000000', 810000000000000131, 1, 'DEMO-CONTRACT-131', REPEAT('e', 64),
  NOW() - INTERVAL 15 DAY, NOW() + INTERVAL 350 DAY, 1, 0, 0, 0, '署名：黔东南苗银工坊', 300, REPEAT('f', 64), 'ACTIVE', 1, NOW() - INTERVAL 15 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 客户触达任务 +2（已有 1 行）
INSERT INTO nail_touch_task
 (id, tenant_id, idempotency_key, customer_id, channel_code, task_type, scheduled_time, status,
  attempt_count, max_attempts, next_attempt_time, delivered_time, create_dept, create_by, create_time, update_time) VALUES
 (810000000000000228, '000000', 'demo-touch-002', 9900003, 'WECOM',   'APPOINTMENT_24H', NOW() + INTERVAL 1 DAY, 'PENDING',   0, 3, NOW() + INTERVAL 1 DAY, NULL, 103, 1, NOW() - INTERVAL 1 DAY, NOW() - INTERVAL 1 DAY),
 (810000000000000229, '000000', 'demo-touch-003', 9900004, 'DOUYIN',  'REFILL_REMINDER', NOW() - INTERVAL 1 DAY, 'DELIVERED', 1, 3, NULL, NOW() - INTERVAL 1 DAY, 103, 1, NOW() - INTERVAL 2 DAY, NOW() - INTERVAL 1 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- ---------- B) 链式数据 ----------

-- 订单（订单管理）
INSERT INTO nail_order
 (id, tenant_id, consumer_id, order_no, short_no, order_status, payment_status, fulfillment_status, after_sale_status,
  item_amount, fee_amount, shipping_amount, total_amount, currency, price_snapshot, create_request_id, create_time, update_time) VALUES
 (810000000000000201, '000000', 9900003, 'DEMO2026090100000001', 'D26090100A', 'COMPLETED',       'PAID',   'RECEIVED',      'NONE',   29900, 0, 0, 29900, 'CNY', JSON_OBJECT('currency', 'CNY', 'demo', 1), 'demo-order-001', NOW() - INTERVAL 18 DAY, NOW() - INTERVAL 3 DAY),
 (810000000000000202, '000000', 9900004, 'DEMO2026090300000002', 'D26090300B', 'CONFIRMED',       'PAID',   'PRODUCING',     'NONE',   28600, 0, 0, 28600, 'CNY', JSON_OBJECT('currency', 'CNY', 'demo', 2), 'demo-order-002', NOW() - INTERVAL 12 DAY, NOW() - INTERVAL 2 DAY),
 (810000000000000203, '000000', 9900005, 'DEMO2026090500000003', 'D26090500C', 'PENDING_PAYMENT', 'UNPAID', 'UNASSIGNED',    'NONE',   22800, 0, 0, 22800, 'CNY', JSON_OBJECT('currency', 'CNY', 'demo', 3), 'demo-order-003', NOW() - INTERVAL 6 DAY,  NOW() - INTERVAL 6 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_order_item
 (id, tenant_id, order_id, sku_id, product_id, name, unit_amount, quantity, amount, create_time) VALUES
 (810000000000000211, '000000', 810000000000000201, 8100000000000000011, 8100000000000000001, '湘绣缠枝定制穿戴甲·标准款（10 片装）', 29900, 1, 29900, NOW() - INTERVAL 18 DAY),
 (810000000000000212, '000000', 810000000000000202, 8100000000000000021, 8100000000000000002, '苗银纹样定制穿戴甲·标准款（10 片装）', 28600, 1, 28600, NOW() - INTERVAL 12 DAY),
 (810000000000000213, '000000', 810000000000000203, 8100000000000000011, 8100000000000000001, '湘绣缠枝定制穿戴甲·标准款（10 片装）', 22800, 1, 22800, NOW() - INTERVAL 6 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_order_transition
 (id, tenant_id, order_id, request_id, request_hash, operation, order_from, order_to, payment_from, payment_to,
  fulfillment_from, fulfillment_to, aftersale_from, aftersale_to, reason, operator_type, operator_id, create_time) VALUES
 (810000000000000221, '000000', 810000000000000201, 'demo-order-tx-001', REPEAT('1', 64), 'CREATE',  NULL,              'PENDING_PAYMENT', NULL,   'UNPAID', NULL,        'UNASSIGNED', NULL,   'NONE', '演示下单',  'OPERATOR', 1, NOW() - INTERVAL 18 DAY),
 (810000000000000222, '000000', 810000000000000202, 'demo-order-tx-002', REPEAT('2', 64), 'PAY',     'PENDING_PAYMENT', 'CONFIRMED',       'UNPAID', 'PAID',   'UNASSIGNED', 'PRODUCING',  'NONE', 'NONE', '演示支付',  'OPERATOR', 1, NOW() - INTERVAL 10 DAY),
 (810000000000000223, '000000', 810000000000000201, 'demo-order-tx-003', REPEAT('3', 64), 'COMPLETE','CONFIRMED',       'COMPLETED',       'PAID',   'PAID',   'PRODUCING', 'COMPLETED',  'NONE', 'NONE', '演示完成',  'OPERATOR', 1, NOW() - INTERVAL 3 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 派单（派单页列表读取 nail_order_assignment，status=OFFERED 且未过期）
INSERT INTO nail_order_assignment
 (id, tenant_id, order_id, artisan_id, attempt, status, offer_request_id, offered_time, deadline_time, operator_id, create_time, update_time) VALUES
 (810000000000000132, '000000', 810000000000000201, 8000000000000000002, 1, 'OFFERED', 'demo-offer-001', NOW() - INTERVAL 1 DAY, NOW() + INTERVAL 2 DAY, 1, NOW() - INTERVAL 1 DAY, NOW() - INTERVAL 1 DAY),
 (810000000000000133, '000000', 810000000000000202, 810000000000000104,   1, 'OFFERED', 'demo-offer-002', NOW() - INTERVAL 1 DAY, NOW() + INTERVAL 2 DAY, 1, NOW() - INTERVAL 1 DAY, NOW() - INTERVAL 1 DAY),
 (810000000000000134, '000000', 810000000000000203, 810000000000000105,   1, 'OFFERED', 'demo-offer-003', NOW() - INTERVAL 1 DAY, NOW() + INTERVAL 2 DAY, 1, NOW() - INTERVAL 1 DAY, NOW() - INTERVAL 1 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_assignment_event
 (id, tenant_id, assignment_id, operation, from_status, to_status, request_id, reason, operator_type, operator_id, create_time) VALUES
 (810000000000000124, '000000', 810000000000000132, 'DISPATCH', NULL,      'OFFERED', 'demo-assign-ev-001', '演示派单',  'OPERATOR', 1, NOW() - INTERVAL 1 DAY),
 (810000000000000125, '000000', 810000000000000133, 'DISPATCH', NULL,      'OFFERED', 'demo-assign-ev-002', '演示派单',  'OPERATOR', 1, NOW() - INTERVAL 1 DAY),
 (810000000000000126, '000000', 810000000000000134, 'DISPATCH', NULL,      'OFFERED', 'demo-assign-ev-003', '演示派单',  'OPERATOR', 1, NOW() - INTERVAL 1 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 支付与对账
INSERT INTO nail_payment_order
 (id, tenant_id, order_id, consumer_id, amount, currency, provider, prepay_token, status, pay_request_id, expire_time, paid_time, version, create_time, update_time) VALUES
 (810000000000000231, '000000', 810000000000000201, 9900003, 29900, 'CNY', 'MOCK', 'demo-prepay-001', 'PAID', 'demo-pay-req-001', NOW() - INTERVAL 17 DAY, NOW() - INTERVAL 18 DAY, 0, NOW() - INTERVAL 18 DAY, NOW() - INTERVAL 18 DAY),
 (810000000000000232, '000000', 810000000000000202, 9900004, 28600, 'CNY', 'MOCK', 'demo-prepay-002', 'PAID', 'demo-pay-req-002', NOW() - INTERVAL 11 DAY, NOW() - INTERVAL 12 DAY, 0, NOW() - INTERVAL 12 DAY, NOW() - INTERVAL 12 DAY),
 (810000000000000233, '000000', 810000000000000203, 9900005, 22800, 'CNY', 'MOCK', 'demo-prepay-003', 'CREATED', 'demo-pay-req-003', NOW() + INTERVAL 1 DAY, NULL, 0, NOW() - INTERVAL 6 DAY, NOW() - INTERVAL 6 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_payment_transaction
 (id, tenant_id, payment_order_id, order_id, provider, provider_txn_id, amount, refunded_amount, status, notify_id, paid_time, create_time) VALUES
 (810000000000000241, '000000', 810000000000000231, 810000000000000201, 'MOCK', 'demo-txn-001', 29900, 0, 'SUCCESS', 'demo-notify-001', NOW() - INTERVAL 18 DAY, NOW() - INTERVAL 18 DAY),
 (810000000000000242, '000000', 810000000000000232, 810000000000000202, 'MOCK', 'demo-txn-002', 28600, 0, 'SUCCESS', 'demo-notify-002', NOW() - INTERVAL 12 DAY, NOW() - INTERVAL 12 DAY),
 (810000000000000243, '000000', 810000000000000233, 810000000000000203, 'MOCK', 'demo-txn-003', 22800, 0, 'CLOSED',  'demo-notify-003', NOW() - INTERVAL 5 DAY,  NOW() - INTERVAL 5 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 售后管理
INSERT INTO nail_after_sale
 (id, tenant_id, order_id, consumer_id, type, status, reason, expected_amount, rules_version, apply_request_id, resolved_time, create_time, update_time) VALUES
 (810000000000000251, '000000', 810000000000000201, 9900003, 'PART_REFUND', 'APPLIED',  '甲片边缘有轻微磨损，申请部分退款。', 5000, 'V2', 'demo-aftersale-001', NULL,                  NOW() - INTERVAL 2 DAY, NOW() - INTERVAL 2 DAY),
 (810000000000000252, '000000', 810000000000000202, 9900004, 'REDO',        'RESOLVED', '尺寸偏大，希望返工重做。',           0,    'V1', 'demo-aftersale-002', NOW() - INTERVAL 1 DAY, NOW() - INTERVAL 4 DAY, NOW() - INTERVAL 1 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_after_sale_item
 (id, tenant_id, after_sale_id, order_item_id, quantity, amount) VALUES
 (810000000000000261, '000000', 810000000000000251, 810000000000000211, 1, 5000),
 (810000000000000262, '000000', 810000000000000252, 810000000000000212, 1, 0)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_after_sale_action
 (id, tenant_id, after_sale_id, request_id, operation, from_status, to_status, note, operator_type, operator_id, create_time) VALUES
 (810000000000000271, '000000', 810000000000000251, 'demo-aftersale-act-001', 'APPLY', NULL,     'APPLIED',  '客户提交售后申请', 'OPERATOR', 1, NOW() - INTERVAL 2 DAY),
 (810000000000000272, '000000', 810000000000000252, 'demo-aftersale-act-002', 'REDO',  'APPLIED','RESOLVED', '已安排返工',       'OPERATOR', 1, NOW() - INTERVAL 1 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 履约管理
INSERT INTO nail_production_task
 (id, tenant_id, order_id, assignment_id, artisan_id, round, status, started_time, ready_time, create_time, update_time) VALUES
 (810000000000000291, '000000', 810000000000000201, 810000000000000132, 8000000000000000002, 1, 'PRODUCING',    NOW() - INTERVAL 5 DAY, NULL,                  NOW() - INTERVAL 5 DAY, NOW() - INTERVAL 1 DAY),
 (810000000000000292, '000000', 810000000000000202, 810000000000000133, 810000000000000104,   1, 'QUALITY_CHECK', NOW() - INTERVAL 4 DAY, NOW() - INTERVAL 1 DAY, NOW() - INTERVAL 4 DAY, NOW() - INTERVAL 1 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_production_progress
 (id, tenant_id, task_id, node, images, note, operator_id, create_time) VALUES
 (810000000000000293, '000000', 810000000000000291, 'PRINTING',  NULL, '甲片已打印，等待上色。', 1, NOW() - INTERVAL 3 DAY),
 (810000000000000294, '000000', 810000000000000292, 'ASSEMBLY',  NULL, '已完成组装，进入质检。', 1, NOW() - INTERVAL 1 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- AI 创作（创作任务列表读取 nail_creation_task）
INSERT INTO nail_creation_task
 (id, tenant_id, request_id, request_hash, title, task_type, status, provider_code, model_code,
  prompt_raw, prompt_compiled, prompt_template_version, aspect_ratio, resolution, output_count, creative_mode,
  operator_id, started_time, finished_time, del_flag, create_dept, create_by, create_time, update_time) VALUES
 (810000000000000281, '000000', 'demo-creation-001', REPEAT('4', 64), '湘绣缠枝·玫瑰丝绒', 'TEXT_TO_IMAGE', 'SUCCEEDED', 'MOCK', 'mock-nail-v1',
  '湘绣缠枝，玫瑰丝绒，静奢风', 'compiled-001', 'v1', '1:1', '1024x1024', 1, 'SINGLE_NAIL',
  1, NOW() - INTERVAL 7 DAY, NOW() - INTERVAL 7 DAY, '0', 103, 1, NOW() - INTERVAL 7 DAY, NOW() - INTERVAL 7 DAY),
 (810000000000000282, '000000', 'demo-creation-002', REPEAT('5', 64), '苗银纹样·海盐玻璃', 'IMAGE_TO_IMAGE', 'SUCCEEDED', 'MOCK', 'mock-nail-v1',
  '苗银纹样，海盐玻璃，韩系清透', 'compiled-002', 'v1', '1:1', '1024x1024', 1, 'DESIGN_BOARD',
  1, NOW() - INTERVAL 6 DAY, NOW() - INTERVAL 6 DAY, '0', 103, 1, NOW() - INTERVAL 6 DAY, NOW() - INTERVAL 6 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_creation_result
 (id, tenant_id, task_id, object_key, thumbnail_object_key, sha256, mime_type, file_size, width, height,
  review_status, review_note, sort, del_flag, create_dept, create_by, create_time, update_time) VALUES
 (810000000000000287, '000000', 810000000000000281, 'demo/creation/287.png', 'demo/creation/287-thumb.png', REPEAT('6', 64), 'image/png', 307200, 1024, 1024, 'PENDING', '', 0, '0', 103, 1, NOW() - INTERVAL 7 DAY, NOW() - INTERVAL 7 DAY),
 (810000000000000288, '000000', 810000000000000282, 'demo/creation/288.png', 'demo/creation/288-thumb.png', REPEAT('7', 64), 'image/png', 307200, 1024, 1024, 'PENDING', '', 0, '0', 103, 1, NOW() - INTERVAL 6 DAY, NOW() - INTERVAL 6 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 手部校准：profile -> measurement -> calibration -> version（严格遵循外键顺序）
INSERT INTO nail_hand_profile
 (id, tenant_id, consumer_id, status, version, measurement_id, candidate_version_id, confirmed_version_id, create_time) VALUES
 (810000000000000295, '000000', 9900003, 'SUBMITTED', 1, NULL, 810000000000000297, NULL, NOW() - INTERVAL 9 DAY),
 (810000000000000296, '000000', 9900004, 'SUBMITTED', 1, NULL, 810000000000000298, NULL, NOW() - INTERVAL 8 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_hand_measurement
 (id, tenant_id, profile_id, source, recorded_by) VALUES
 (810000000000000299, '000000', 810000000000000295, 'STORE', 1),
 (810000000000000300, '000000', 810000000000000296, 'KIT',   1)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_hand_calibration
 (id, tenant_id, profile_id, measurement_id, result, notes, calibrated_by) VALUES
 (810000000000000273, '000000', 810000000000000295, 810000000000000299, 'PASS', '演示校准通过', 1),
 (810000000000000274, '000000', 810000000000000296, 810000000000000300, 'PASS', '演示校准通过', 1)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_hand_profile_version
 (id, tenant_id, profile_id, version_number, measurement_id, calibration_id, snapshot_json, snapshot_hash, confirmed_time) VALUES
 (810000000000000297, '000000', 810000000000000295, 1, 810000000000000299, 810000000000000273, JSON_OBJECT('demo', 1), REPEAT('8', 64), NULL),
 (810000000000000298, '000000', 810000000000000296, 1, 810000000000000300, 810000000000000274, JSON_OBJECT('demo', 2), REPEAT('9', 64), NULL)
ON DUPLICATE KEY UPDATE id=id;

-- 设计审核：session -> attempt -> version(result.id=version.id) -> review
INSERT INTO nail_consumer_design_session
 (id, tenant_id, consumer_id, hand_profile_version_id, culture_element_version_id, prompt_text, input_snapshot, input_hash,
  status, task_id, version, attempt_number, site_key, create_time, update_time) VALUES
 (810000000000000283, '000000', 9900003, 810000000000000297, NULL, '湘绣缠枝，玫瑰丝绒', JSON_OBJECT('demo', 1), REPEAT('a', 64), 'QUEUED', 810000000000000281, 0, 1, 'demo-site', NOW() - INTERVAL 7 DAY, NOW() - INTERVAL 7 DAY),
 (810000000000000284, '000000', 9900004, 810000000000000298, NULL, '苗银纹样，海盐玻璃', JSON_OBJECT('demo', 2), REPEAT('b', 64), 'QUEUED', 810000000000000282, 0, 1, 'demo-site', NOW() - INTERVAL 6 DAY, NOW() - INTERVAL 6 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_design_attempt
 (task_id, tenant_id, session_id, attempt_number, site_key, hand_profile_version_id, culture_element_version_id,
  input_snapshot, input_hash, reason, create_time) VALUES
 (810000000000000281, '000000', 810000000000000283, 1, 'demo-site', 810000000000000297, NULL, JSON_OBJECT('demo', 1), REPEAT('c', 64), '首次设计', NOW() - INTERVAL 7 DAY),
 (810000000000000282, '000000', 810000000000000284, 1, 'demo-site', 810000000000000298, NULL, JSON_OBJECT('demo', 2), REPEAT('d', 64), '首次设计', NOW() - INTERVAL 6 DAY)
ON DUPLICATE KEY UPDATE reason=reason;

INSERT INTO nail_design_version
 (id, tenant_id, session_id, task_id, result_snapshot, snapshot_hash, culture_review, craft_review, lock_version, create_time) VALUES
 (810000000000000287, '000000', 810000000000000283, 810000000000000281, JSON_OBJECT('demo', 1), REPEAT('e', 64), 'APPROVE', 'PENDING', 0, NOW() - INTERVAL 7 DAY),
 (810000000000000288, '000000', 810000000000000284, 810000000000000282, JSON_OBJECT('demo', 2), REPEAT('f', 64), 'PENDING', 'REJECT',  0, NOW() - INTERVAL 6 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_design_review
 (id, tenant_id, version_id, actor_id, request_id, request_hash, review_kind, decision, reason, create_time) VALUES
 (810000000000000289, '000000', 810000000000000287, 1, 'demo-review-001', REPEAT('1', 64), 'CULTURE', 'APPROVE', '文化元素来源清晰，通过。', NOW() - INTERVAL 7 DAY),
 (810000000000000290, '000000', 810000000000000288, 1, 'demo-review-002', REPEAT('2', 64), 'CRAFT',   'REJECT',  '工艺实现难度过高，建议调整。', NOW() - INTERVAL 6 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 身份合并申请：proof -> request（外键指向 nail_consumer）
INSERT INTO nail_consumer_merge_proof
 (id, requester_id, verified_consumer_id, requester_epoch, verified_epoch, tenant_id, site_key, proof_hash, method, expires_at, create_time) VALUES
 (810000000000000206, 9900003, 9900005, 1, 1, '000000', 'demo-site', REPEAT('3', 64), 'PHONE',  NOW() + INTERVAL 2 DAY, NOW() - INTERVAL 1 DAY),
 (810000000000000207, 9900004, 9900006, 2, 1, '000000', 'demo-site', REPEAT('4', 64), 'WECHAT', NOW() + INTERVAL 2 DAY, NOW() - INTERVAL 1 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_consumer_merge_request
 (id, tenant_id, site_key, target_consumer_id, source_consumer_id, target_proof_id, source_proof_id,
  target_epoch, source_epoch, status, expires_at, create_time, update_time) VALUES
 (810000000000000208, '000000', 'demo-site', 9900003, 9900005, 810000000000000206, 810000000000000207, 1, 1, 'PENDING_REVIEW', NOW() + INTERVAL 2 DAY, NOW() - INTERVAL 1 DAY, NOW() - INTERVAL 1 DAY),
 (810000000000000209, '000000', 'demo-site', 9900004, 9900006, 810000000000000207, 810000000000000206, 2, 1, 'PENDING_REVIEW', NOW() + INTERVAL 2 DAY, NOW() - INTERVAL 1 DAY, NOW() - INTERVAL 1 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- 隐私工单
-- 注：管理端“隐私工单”页(NailConsumerPrivacyController)实际读取 nail_consumer_data_request，
--     故这里同时填充 data_subject_request（接待侧数据主体请求审计）与 consumer_data_request + privacy_action。
INSERT INTO nail_data_subject_request
 (id, tenant_id, request_id, request_hash, channel_user_id, request_type, status, subject_hash,
  resource_counts_json, evidence_hash, completed_time, create_dept, create_by) VALUES
 (810000000000000214, '000000', 'demo-dsr-001', REPEAT('5', 64), 2099543029092671490, 'EXPORT', 'COMPLETED', REPEAT('6', 64), JSON_OBJECT('export', 1), REPEAT('7', 64), NOW() - INTERVAL 4 DAY, 103, 1),
 (810000000000000215, '000000', 'demo-dsr-002', REPEAT('8', 64), 2095470007189274626, 'ERASE',  'COMPLETED', REPEAT('9', 64), JSON_OBJECT('erase', 1),  REPEAT('a', 64), NOW() - INTERVAL 2 DAY, 103, 1)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_consumer_data_request
 (id, consumer_id, tenant_id, request_type, status, reason_cipher, receipt_hash, receipt_expires, next_attempt, create_time) VALUES
 (810000000000000216, 9900003, '000000', 'DELETE', 'APPLIED', '', REPEAT('b', 64), NOW() + INTERVAL 7 DAY, NOW(), NOW() - INTERVAL 2 DAY),
 (810000000000000217, 9900004, '000000', 'EXPORT', 'APPLIED', '', REPEAT('c', 64), NOW() + INTERVAL 7 DAY, NOW(), NOW() - INTERVAL 1 DAY)
ON DUPLICATE KEY UPDATE id=id;

INSERT INTO nail_consumer_privacy_action
 (id, data_request_id, actor_type, actor_id, action, reason_code, request_id, command_hash) VALUES
 (810000000000000218, 810000000000000216, 'STAFF', 1, 'APPROVE', 'VERIFIED_USER_REQUEST', 'demo-privacy-act-001', REPEAT('d', 64)),
 (810000000000000219, 810000000000000217, 'STAFF', 1, 'APPROVE', 'VERIFIED_USER_REQUEST', 'demo-privacy-act-002', REPEAT('e', 64))
ON DUPLICATE KEY UPDATE id=id;

-- ---------- C) 经营工作台营收（nail_consume_log，合计 1,100,000 分 = ¥11,000） ----------
INSERT INTO nail_consume_log
 (id, tenant_id, checkin_id, appointment_id, customer_id, service_variant_id, amount_cent, consumed_time,
  refill_cycle_days, operator_id, request_id, create_time) VALUES
 (810000000000000301, '000000', 810000000000000311, 2101204343556841474,        9900003, 9900002,             380000, NOW() - INTERVAL 3 DAY,  30, 1, 'demo-consume-001', NOW() - INTERVAL 3 DAY),
 (810000000000000302, '000000', 810000000000000312, 810000000000000321,        9900004, 810000000000000127, 286000, NOW() - INTERVAL 8 DAY,  30, 1, 'demo-consume-002', NOW() - INTERVAL 8 DAY),
 (810000000000000303, '000000', 810000000000000313, 810000000000000322,        9900005, 810000000000000128, 264000, NOW() - INTERVAL 15 DAY, 45, 1, 'demo-consume-003', NOW() - INTERVAL 15 DAY),
 (810000000000000304, '000000', 810000000000000314, 810000000000000323,        9900003, 9900002,             170000, NOW() - INTERVAL 22 DAY, 30, 1, 'demo-consume-004', NOW() - INTERVAL 22 DAY)
ON DUPLICATE KEY UPDATE id=id;

-- ---------- D) 门店/技师演示账号（satoken 侧登录，手部档案复核用） ----------
-- 用途：verify-measure-chain.ps1 的 9~11 步要"门店侧"会话才能走完复核闭环
--      （复核队列 → 读照片 → 判重拍 → 判通过），消费者 token 进不了这几个接口。
-- 这是 RuoYi 系统表（不是 nail_* 业务表），口令 Nail@Store123，绑「美甲店主」角色（nail_owner）。
-- 登录坑：satoken 的 clientid 请求头必须传 client_id（e5cd7e4891bf95d1d19206ce24a7b32e），
--      不能传 client_key（'pc'），传错会报"客户端ID与Token不匹配"。
INSERT INTO sys_user
 (user_id, tenant_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, password,
  status, del_flag, create_dept, create_by, create_time, update_by, update_time, remark) VALUES
 (5, '000000', 103, 'nail_store', '演示门店店主', 'sys_user', '', '', '0',
  '$2a$10$RMq5GtuNaWYG/Bziv5jUkuWMVDymb1Rax4wpi85yomx1K/l/5bzXO',
  '0', '0', 103, 1, NOW(), 1, NOW(), '手部档案复核演示账号（dev）：口令 Nail@Store123')
ON DUPLICATE KEY UPDATE password=VALUES(password), status='0', del_flag='0', remark=VALUES(remark), update_time=NOW();

INSERT INTO sys_user_role (user_id, role_id) VALUES (5, 2061000000000002001)
ON DUPLICATE KEY UPDATE role_id=VALUES(role_id);