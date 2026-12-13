# 企业级退款 Saga 重构实施计划（支付资金路径）

## Context

上轮审查确认支付域两个资金安全缺陷：① `PaymentService.createRefund` 是单个 `@Transactional`，**provider 网络调用在事务内**——微信接口慢时订单行锁被持有数秒；更严重的是 JVM 在渠道已受理退款、事务提交前崩溃时，**渠道已退款而本地零痕迹**（整个事务回滚，连退款单都不存在），属于资损盲区。② `prepay()` 同样在事务内调网络（后果较轻：仅浪费 prepay_id）。

用户要求按**企业级做法**重构。企业级 = Saga 编排 + 持久化受理态 + 查单消歧 + 有界重试 + 全程审计 + 可观测性，而非简单把网络调用挪出事务。

**核心策略：受理态持久化 + 短事务 + 查单对账的恢复调度器；happy path 保持同步返回**（管理端/售后/前端零改动，全部既有测试保持通过）。

## 已验证的事实基础（两轮探索确认）

- `NailOrderStateService.apply` 重放安全：`findTransition(tenant, order, requestId, operation)` 先查后插，同键重放返回现状不推进；冲突抛 `TRADE_STATE_INVALID`。REFUND_SETTLE 用 `settleRequestId(requestId)`。
- `AfterSaleService.resolveWithRefund`（L277-331）：自建 TransactionTemplate + 3 次死锁重试；`resolveRefundTx` 内 decision → action(EXECUTE_REFUND) → `payments.createRefund`（REQUIRED 加入）→ `casStatus(RESOLVED)` → `states.apply(AFTERSALE_RESOLVE)` + outbox，全部同事务。
- `nail_refund_order`（V053）：status CHECK 仅 APPLYING/SUCCESS/FAILED；有 `applied_time`；无 attempt/next_attempt 列；`notify_id` 列存在但从未写入；`addRefundedAmount` 是累加 SQL **不幂等**，结算必须以 markSuccess CAS（0 行=重放）为闸。
- 退款回调仅落账不驱动状态（`handleNotification` L172-175）。
- Sweep 模板：`PaymentReconciliationJob` + `sweepUnsettledPayments`（跨租户 + `TenantHelper.dynamic` + 逐行 try/catch）。
- 微信 `outRefundNo` 幂等：同号重复提交返回原单；SDK 0.2.17 有 `RefundService.queryByOutRefundNo`（已验证 jar 内存在）。
- Micrometer 先例：`reception/observability/ReceptionMetrics.java`（MeterRegistry 注入 + Counter.builder("nail.reception.*")）。
- Mock 无退款失败注入缝；admin/uniapp 前端均不消费 RefundView.status 具体值。

## 设计（Saga 状态机）

```
tx1 受理（原子）: 门禁校验 → REFUND_APPLY CAS(订单→REFUNDING) → insert refund(APPLYING, after_sale_id)
                  → nail_refund_transition(APPLYING)
提交渠道（无事务）: provider.refund(refundNo 幂等)
  ├─ 明确受理（success=true）→ tx2 结算
  ├─ 明确拒绝（success=false，渠道业务性拒绝）→ tx-fail
  └─ 未知（传输异常/超时）→ 保持 APPLYING，交给恢复调度器查单消歧
tx2 结算（原子）: markSuccess CAS（0 行=重放→全部跳过，保证 addRefundedAmount 恰好一次）
                  → addRefundedAmount → REFUND_SETTLE CAS → outbox REFUND_SUCCEEDED
                  → [after_sale_id 非空] 售后收口 seam（casStatus RESOLVED + AFTERSALE_RESOLVE + outbox）
                  → nail_refund_transition(SUCCESS)
tx-fail（原子）  : markFailed（留痕）→ REFUND_CANCEL 回退订单（refunded_amount==0→PAID，>0→PART_REFUNDED）
                  → nail_refund_transition(FAILED) → 抛 PAYMENT_PROVIDER_UNAVAILABLE
恢复调度器（每 60s）: 捞 status='APPLYING' AND next_attempt_time<=NOW 的行（跨租户）：
  ① 先查单 provider.queryRefund(refundNo)：
     SUCCESS → tx2；渠道处理中 → 推迟 next_attempt；NOT_FOUND → 重新提交渠道 refund；
     渠道明确失败 → tx-fail
  ② attempt_count >= maxAttempts（默认 5）→ 终态 tx-fail + log.error 告警（人工介入），不再自动重试
崩溃窗口：tx1 提交后任意点崩溃 → APPLYING 行已持久化 → 调度器查单/重提交收敛（修复资损盲区）
```

关键语义决策：

- **查单优先于重提交**：传输异常后盲目重退款有歧义，先用 `queryRefund` 消歧（企业级对账惯例），查不到才重提交。
- **未知 ≠ 失败**：`WechatPaymentProvider.refund` 语义修正——渠道业务性拒绝（ServiceException 确定错误）返回 `success=false`；传输/超时异常改为抛 `NailBusinessException(PAYMENT_PROVIDER_UNAVAILABLE)`，调用方保持 APPLYING 交调度器（消除"渠道已受理但本地记失败"的错配）。
- **回退规则**：`REFUND_CANCEL` 回退目标由 `refunded_amount` 当前值决定（0→PAID，>0→PART_REFUNDED），同规则覆盖同步失败与调度器终态失败两条路径。
- **售后收口原子性**：售后 RESOLVED 与退款结算同事务（tx2），消除"退款成功但售后悬停"窗口；经 seam 解耦域。

## 工作包

### WP1 V062 迁移 `docs/script/sql/nail/V062__refund_saga.sql`

```sql
ALTER TABLE nail_refund_order
  ADD COLUMN after_sale_id BIGINT NULL COMMENT '售后单id；管理端直接退款为NULL' AFTER operator_id,
  ADD COLUMN attempt_count INT NOT NULL DEFAULT 0 AFTER after_sale_id,
  ADD COLUMN next_attempt_time DATETIME(3) NULL AFTER attempt_count,
  ADD KEY idx_refund_applying (status, next_attempt_time);
CREATE TABLE nail_refund_transition (   -- 退款单状态审计轨迹（对齐 nail_order_transition 模式）
  id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, refund_id BIGINT NOT NULL,
  from_status VARCHAR(16) NULL, to_status VARCHAR(16) NOT NULL, operation VARCHAR(32) NOT NULL,
  request_id VARCHAR(64) ascii_bin NOT NULL, operator_type VARCHAR(16) NULL, operator_id BIGINT NULL,
  detail VARCHAR(300) NULL, create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY(id), UNIQUE KEY uk_refund_transition_tenant(tenant_id,id),
  KEY idx_refund_transition_refund(tenant_id,refund_id,id)
) COMMENT '退款单状态流转审计';
-- 回滚说明：DROP TABLE nail_refund_transition; ALTER TABLE nail_refund_order DROP COLUMN ... / DROP KEY ...
```

### WP2 Provider 查单扩展

- `payment/service/PaymentProvider.java`：新增 `record QueryRefundCommand(String tenantId, String refundNo)` 与 `record RefundQueryResult(String providerRefundId, String state /*SUCCESS/PROCESSING/NOT_FOUND/FAILED*/, Long refundCents)` + `RefundQueryResult queryRefund(QueryRefundCommand command)`。
- `MockPaymentProvider`：内存记录已提交退款（refundNo→状态），实现 queryRefund；新增测试注入缝 `failRefunds`（AtomicInteger 剩余失败次数，`definitiveFailure()` 返回 false、`transportFailure()` 抛 NailBusinessException）。
- `WechatPaymentProvider`：`queryRefund` = `refunds().queryByOutRefundNo(QueryByOutRefundNoRequest)`（mchid + out_refund_no）映射 `Status.SUCCESS/PROCESSING→对应态`、`ABNORMAL/CLOSED→FAILED`、`NOT_FOUND→NOT_FOUND`；`refund()` 异常语义修正（ServiceException→false；HttpException/超时→抛 `NailBusinessException(PAYMENT_PROVIDER_UNAVAILABLE)`）。

### WP3 PaymentService Saga 重构（核心）

`payment/service/PaymentService.java`：

- `createRefund` 去掉 `@Transactional`，改为编排器：重放读 → 门禁 → `applyRefund(...)`(tx1) → `executeProviderRefund(refund)`(无事务) → `settleRefund(refund)`(tx2) / 失败分支；对外返回值与现状一致（happy path 同步 SUCCESS），全部既有断言保持。
- 新增包内方法（供调度器/测试复用）：`applyRefund`（tx1）、`executeProviderRefund`（网络）、`settleRefund(refund)`（tx2，markSuccess CAS 闸 + addRefundedAmount + REFUND_SETTLE(requestId=refundNo+":SETTLE" 确定性键) + outbox + seam）、`failRefund(refund, reason)`（回退规则见上）、`sweepStuckRefunds(limit)`（查单优先逻辑 + 有界重试 + 回退）。
- 新增 mapper 方法（`payment/mapper/NailRefundMapper.java`）：`findRecovering(threshold, limit)`（`WHERE status='APPLYING' AND next_attempt_time IS NULL OR <= NOW ORDER BY id LIMIT`，首版用 applied_time 回填）、`markRetry(tenantId, id, attemptCount, nextAttemptTime)`、`insertTransition(...)`（新 domain `NailRefundTransition`）。`insert` SQL 补 `after_sale_id`。
- `NailRefundOrder` domain 补 `afterSaleId/attemptCount/nextAttemptTime` 字段。
- **不动**：`handleNotification`（退款回调仍仅落账，记录 notify_id 的写入留待后续）、RefundView 形态、settlePaid。

### WP4 售后编排重构 + 收口 seam

- `payment/service/RefundSettlementListener.java`（新接口）：`void onRefundSettled(String tenantId, NailRefundOrder refund)`——契约：**在调用方事务内执行，不开启自身事务**。
- `aftersale/service/AftersaleRefundSettlementListener.java`（新）：实现上述接口，执行现 `resolveRefundTx` 的收口两步（`sales.casStatus(→RESOLVED)` + `states.apply(Change.afterSale("RESOLVED"), "AFTERSALE_RESOLVE", requestKey="RF"+refundNo+"-CLOSE", ...)` + outbox AFTERSALE_RESOLVED）；在 `AfterSaleModuleConfiguration`（或现有 aftersale 装配类）注册，PaymentService 经 `ObjectProvider` 注入（镜像 PaymentPayerResolver 模式），缺失时跳过收口（管理端直接退款场景）。
- `AfterSaleService.resolveWithRefund` 改为编排器（去外层大事务，保留死锁重试于 txA）：txA = findDecision 重放 + 门禁 + recordDecision + recordAction + `payments.applyRefund(..., afterSaleId)`（TransactionTemplate 默认 REQUIRED 传播会加入 txA，验证后采用）；随后网络提交 + `settleRefund`；失败抛出让售后停留 PROCESSING、UI 提示"办结失败，请重试"（文案不变）；运维重试用新 requestId（旧 FAILED 行留痕，门禁 RESOLVABLE 含 PROCESSING，重试路径闭合）。

### WP5 恢复调度器 + 可观测性

- `payment/job/RefundRecoveryJob.java`（新）：`@Scheduled(fixedDelayString = "${nail.payment.refund-recovery-delay:PT60S}")`，门控 `nail.trade.enabled` + `PaymentProperties.refundRecoveryEnabled`（新字段默认 true），调 `sweepStuckRefunds(properties.getRefundRecoveryBatchSize())`。
- `PaymentProperties` 新增：`refundRecoveryEnabled=true`、`refundRecoveryBatchSize=20`、`refundMaxAttempts=5`、`refundBackoffBaseSeconds=60`（指数退避 `60<<attempt` 封顶 1h）。
- `payment/observability/PaymentMetrics.java`（新，仿 ReceptionMetrics）：counters `nail.payment.refund.submitted/settled/failed/reverted/recovered/sweep.submitted`。

### WP6 测试

既有用例保持全绿（happy path 同步语义未变）。新增（`PaymentMySqlTest` + `AftersaleMySqlTest`）：

1. 渠道明确拒绝（mock definitiveFailure）→ 退款行 FAILED + 订单回退 PAID + 售后 PROCESSING + 审计轨迹 FAILED；新 requestId 重试端到端成功。
2. 崩溃窗口：直调 `applyRefund`（模拟 tx1 后崩溃）→ 手动跑 `sweepStuckRefunds` → 查单 NOT_FOUND → 重提交 → 结算 + 售后 RESOLVED + 双 outbox 事件齐备。
3. 查单返回 PROCESSING → next_attempt_time 推迟，不重提交。
4. 超过 maxAttempts → 终态 FAILED + 回退 + 不再被 sweep 捞取。
5. `settleRefund` 重放幂等：连调两次 → refunded_amount 只加一次、transition/outbox 各一条。
6. 传输异常（mock transportFailure）→ 退款行保持 APPLYING、订单保持 REFUNDING（交调度器消歧）。

## 提交序列（每步可编译，dev 单测绿）

1. `feat(nail-payment): refund saga schema with transition audit (V062)`
2. `feat(nail-payment): provider refund query and wechat result semantics`
3. `refactor(nail-payment): short-transaction refund saga with durable applying state`
4. `feat(nail-aftersale): deferred aftersale closure wired to refund settlement`
5. `feat(nail-payment): refund recovery scheduler with bounded retries and metrics`
6. `test(nail): refund saga failure, crash-recovery and replay-idempotency coverage`

## 验证

1. 全量单测：`mvn test -pl ruoyi-modules/ruoyi-nail -am`（~510+ 用例，0 失败）。
2. MySQL 集成：`mvn test -pl ruoyi-modules/ruoyi-nail -am -Dnail.test.mysql=true -Dnail.test.mysql.localPort=33317`（Payment/Aftersale 新旧用例全绿，V062 迁移在 IsolatedMySqlDatabase 中执行）。
3. dev 冒烟（MOCK 渠道）：管理端退款 → 同步 SUCCESS + 订单 REFUNDED/CLOSED + 售后 RESOLVED（行为与现状一致）；人为注入渠道失败 → 观察回退与调度器恢复。
4. 代码审查点：`addRefundedAmount` 恰好一次（markSuccess CAS 闸）、REFUND_CANCEL 回退目标规则、调度器查单优先、审计轨迹完整覆盖每次状态翻转。

## 风险与边界（记录于代码注释）

- 微信退款查询接口有频率限制：调度器默认 60s 间隔 + LIMIT 20，试点量级远低于限制。
- 售后收口 seam 缺失（如 aftersale 模块被禁用）时，退款正常结算但售后悬停 PROCESSING——日志告警提示人工收口。
- 退款回调（REFUND.SUCCESS/ABNORMAL）仍仅落账；查单是主动对账主通道，回调作辅助证据。
- `nail_refund_order.notify_id` 写入与回调驱动收口列入后续迭代。
