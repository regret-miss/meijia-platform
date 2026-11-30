package org.ruoyi.nail.aftersale.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.aftersale.domain.NailAfterSale;
import org.ruoyi.nail.aftersale.domain.NailAfterSaleAction;
import org.ruoyi.nail.aftersale.domain.NailAfterSaleEvidence;
import org.ruoyi.nail.aftersale.domain.NailAfterSaleItem;
import org.ruoyi.nail.aftersale.domain.NailResponsibilityDecision;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleActionMapper;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleMapper;
import org.ruoyi.nail.aftersale.rule.NailAfterSaleRuleService;
import org.ruoyi.nail.payment.domain.NailRefundOrder;
import org.ruoyi.nail.payment.service.PaymentService;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * After-sale lifecycle. The order's four state dimensions move only through
 * {@link NailOrderStateService#apply}; money moves only through
 * {@link PaymentService#createRefund}. Every write path is idempotent on the unique keys of
 * V057 (apply_request_id / action request_id / responsibility request_id) so replays and races
 * return the original case instead of advancing twice.
 */
@Service
public class AfterSaleService {

    public record ApplyItem(Long orderItemId, Integer quantity, Long amount) {}
    public record ApplyEvidence(String fileKey, String mediaType) {}
    public record AfterSaleDetail(NailAfterSale afterSale, List<NailAfterSaleItem> items,
        List<NailAfterSaleEvidence> evidence) {}

    private static final Set<String> TYPES = Set.of("REDO", "PART_REFUND", "FULL_REFUND");
    private static final Set<String> RESPONSIBILITIES = Set.of("PLATFORM", "DESIGN_REVIEW", "ARTISAN",
        "LOGISTICS", "CUSTOMER_MEASURE", "FORCE_MAJEURE");
    private static final Set<String> EVIDENCE_STATUSES = Set.of("APPLIED", "PROCESSING", "WAITING_CUSTOMER");
    private static final Set<String> RESOLVABLE_STATUSES = Set.of("PROCESSING", "WAITING_CUSTOMER");
    private static final Set<String> CLOSABLE_STATUSES = Set.of("RESOLVED", "REJECTED");
    /** 一次申请自带的证据条数上限，与明细行数同口径，避免单个请求无限量插入证据行。 */
    private static final int MAX_EVIDENCE_PER_APPLY = 20;
    /** 规则自动通过写进追加式审计的操作码；领域状态只从 APPLIED 推进到 PROCESSING。 */
    private static final String OPERATION_AUTO_APPROVE = "AUTO_APPROVE";
    /** 售后列表与 stale 队列改造前的默认条数：pageSize 缺省时回落，避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 50;

    private final NailAfterSaleMapper sales;
    private final NailAfterSaleActionMapper actions;
    private final NailOrderStateService states;
    private final PaymentService payments;
    private final NailAfterSaleRuleService rules;
    private final TransactionTemplate tx;

    public AfterSaleService(NailAfterSaleMapper sales, NailAfterSaleActionMapper actions,
        NailOrderStateService states, PaymentService payments, NailAfterSaleRuleService rules,
        PlatformTransactionManager transactionManager) {
        this.sales = sales;
        this.actions = actions;
        this.states = states;
        this.payments = payments;
        this.rules = rules;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /**
     * Consumer application. Ownership is checked before the replay lookup so a replayed request id
     * never leaks another consumer's case, and the replay is checked before the eligibility gate so
     * a retry still returns the original case after the order moved on underneath it. Following the
     * OrderService pattern, the transaction boundary wraps the whole write; a lost apply race is
     * converted to the winner's case outside the rolled-back transaction.
     */
    public NailAfterSale apply(String tenantId, Long consumerId, Long orderId, String type, String reason,
        List<ApplyItem> items, String requestId) {
        return apply(tenantId, consumerId, orderId, type, reason, items, List.of(), requestId);
    }

    /**
     * Consumer application carrying the evidence attached at apply time. When the tenant's effective
     * rule demands evidence ({@code evidence_required=1}), at least one entry is mandatory and the
     * no-evidence overload above is rejected by the gate — there is no path that skips the requirement.
     */
    public NailAfterSale apply(String tenantId, Long consumerId, Long orderId, String type, String reason,
        List<ApplyItem> items, List<ApplyEvidence> evidence, String requestId) {
        requireRequestId(requestId);
        List<ApplyItem> lines = items == null ? List.of() : items;
        List<ApplyEvidence> proofs = evidence == null ? List.of() : evidence;
        if (consumerId == null || orderId == null || !TYPES.contains(type)
            || reason == null || reason.isBlank() || reason.length() > 500
            || (!"FULL_REFUND".equals(type) && lines.isEmpty()) || lines.size() > 20
            || proofs.size() > MAX_EVIDENCE_PER_APPLY) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
        }
        for (ApplyItem line : lines) {
            if (line == null || line.orderItemId() == null || line.quantity() == null || line.quantity() < 1
                || line.amount() == null || line.amount() < 0) {
                throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
            }
        }
        // Evidence fields follow the same shape as POST /{afterSaleId}/evidence so either entry point
        // accepts exactly the same objects; whether evidence is mandatory is the rule's decision.
        for (ApplyEvidence proof : proofs) {
            if (proof == null || proof.fileKey() == null || proof.fileKey().isBlank() || proof.fileKey().length() > 300
                || proof.mediaType() == null || proof.mediaType().isBlank() || proof.mediaType().length() > 32) {
                throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
            }
        }
        try {
            return tx.execute(status -> applyTx(tenantId, consumerId, orderId, type, reason, lines, proofs, requestId));
        } catch (NailBusinessException conflict) {
            // A concurrent apply on the same order won the CAS; its committed case is the answer.
            // The consumer guard keeps a colliding request id from leaking another consumer's case.
            NailAfterSale winner = sales.findByRequest(tenantId, orderId, requestId);
            if (winner != null && consumerId.equals(winner.getConsumerId())) return winner;
            throw conflict;
        }
    }

    private NailAfterSale applyTx(String tenantId, Long consumerId, Long orderId, String type, String reason,
        List<ApplyItem> lines, List<ApplyEvidence> proofs, String requestId) {
        NailAfterSaleMapper.OrderContext order = sales.findOrderContext(tenantId, orderId);
        // Cross-tenant reads return 404 to avoid case enumeration.
        if (order == null) throw new NailBusinessException(NailErrorCode.AFTERSALE_NOT_FOUND);
        if (!consumerId.equals(order.getConsumerId())) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_NOT_OWNER);
        }
        NailAfterSale replay = sales.findByRequest(tenantId, orderId, requestId);
        if (replay != null) return replay;

        // Only paid, shipped/received orders are refundable; the payment check is what keeps an
        // unfunded order from opening a refund case (the refund itself would fail later anyway).
        boolean eligible = ("CONFIRMED".equals(order.getOrderStatus()) || "COMPLETED".equals(order.getOrderStatus()))
            && ("SHIPPED".equals(order.getFulfillmentStatus()) || "RECEIVED".equals(order.getFulfillmentStatus()))
            && ("PAID".equals(order.getPaymentStatus()) || "PART_REFUNDED".equals(order.getPaymentStatus()));
        if (!eligible || !"NONE".equals(order.getAfterSaleStatus())) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_NOT_ALLOWED);
        }
        Set<Long> claimed = new HashSet<>();
        for (ApplyItem line : lines) {
            if (!claimed.add(line.orderItemId())
                || sales.findOrderItem(tenantId, orderId, line.orderItemId()) == null) {
                throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
            }
        }
        long expected = "FULL_REFUND".equals(type)
            ? order.getTotalAmount()
            : lines.stream().mapToLong(ApplyItem::amount).sum();
        // 规则闸门：窗口、期望金额比例与举证要求在落库前校验，并把当期规则版本冻结到售后单上。
        // 无生效规则时回退 V1，与 V057 建表默认值一致（窗口与比例不限制、不要求举证、不自动通过）。
        NailAfterSaleRuleService.Gate gate = rules.gate(tenantId, order.getPaidTime(), expected,
            order.getTotalAmount(), proofs.size());

        long caseId = IdWorker.getId();
        // The CAS supports one expected value per column; pick the loaded fulfillment status and
        // NONE for the after-sale dimension.
        states.apply(tenantId, orderId,
            new NailOrderStateService.Expect(null, null, order.getFulfillmentStatus(), "NONE"),
            NailOrderStateService.Change.afterSale("APPLIED"),
            "AFTERSALE_APPLY", requestId, truncate(reason, 200),
            NailOrderStateService.OPERATOR_CONSUMER, consumerId,
            List.of(new NailOrderStateService.OutboxEvent("AFTERSALE_APPLIED", String.valueOf(caseId),
                Map.of("orderId", orderId, "afterSaleId", caseId, "type", type, "expectedAmount", expected))));
        NailAfterSale sale = new NailAfterSale();
        sale.setId(caseId);
        sale.setTenantId(tenantId);
        sale.setOrderId(orderId);
        sale.setConsumerId(consumerId);
        sale.setType(type);
        sale.setStatus("APPLIED");
        sale.setReason(reason);
        sale.setExpectedAmount(expected);
        sale.setRulesVersion(gate.rulesVersion());
        sale.setApplyRequestId(requestId);
        try {
            sales.insert(sale);
        } catch (DuplicateKeyException raced) {
            // Two workers passed the transition replay check; the case unique key arbitrates.
            NailAfterSale winner = sales.findByRequestForUpdate(tenantId, orderId, requestId);
            if (winner != null) return winner;
            throw new NailBusinessException(NailErrorCode.AFTERSALE_REQUEST_CONFLICT);
        }
        for (ApplyItem line : lines) {
            NailAfterSaleItem item = new NailAfterSaleItem();
            item.setId(IdWorker.getId());
            item.setTenantId(tenantId);
            item.setAfterSaleId(caseId);
            item.setOrderItemId(line.orderItemId());
            item.setQuantity(line.quantity());
            item.setAmount(line.amount());
            sales.insertItem(item);
        }
        // Evidence rides the same transaction as the case: a case that the rule requires evidence for
        // never exists without it.
        for (ApplyEvidence proof : proofs) {
            NailAfterSaleEvidence row = new NailAfterSaleEvidence();
            row.setId(IdWorker.getId());
            row.setTenantId(tenantId);
            row.setAfterSaleId(caseId);
            row.setFileKey(proof.fileKey());
            row.setMediaType(proof.mediaType());
            row.setUploadedBy(consumerId);
            row.setUploadedByType("CONSUMER");
            sales.insertEvidence(row);
        }
        if (gate.autoApproveAmountCent() > 0 && expected <= gate.autoApproveAmountCent()) {
            autoApprove(tenantId, orderId, caseId, requestId, expected, gate);
        }
        return sales.find(tenantId, caseId);
    }

    /**
     * Rule-driven approval: advances the domain state from APPLIED to PROCESSING only. Money still
     * moves through the existing refund saga and human rulings — nothing here pays out or settles.
     * The hit is under audit: the action row carries the rule version, the threshold and the applied
     * amount, so a tenant-side rule edit later cannot rewrite what was in force for this case.
     */
    private void autoApprove(String tenantId, Long orderId, Long caseId, String requestId, long expected,
        NailAfterSaleRuleService.Gate gate) {
        String snapshot = "规则自动通过：规则版本 " + gate.rulesVersion() + "，阈值 "
            + gate.autoApproveAmountCent() + " 分，申请金额 " + expected + " 分";
        if (!recordAction(tenantId, caseId, requestId, OPERATION_AUTO_APPROVE, "APPLIED", "PROCESSING",
            snapshot, NailOrderStateService.OPERATOR_SYSTEM, null)) {
            // 唯一键说这条申请已经记过同一次自动通过（重放），不再重复推进状态。
            return;
        }
        if (sales.casStatus(tenantId, caseId, "APPLIED", "PROCESSING", null) != 1) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_STATE_INVALID);
        }
        states.apply(tenantId, orderId,
            new NailOrderStateService.Expect(null, null, null, "APPLIED"),
            NailOrderStateService.Change.afterSale("PROCESSING"),
            "AFTERSALE_APPROVE", requestId, truncate(snapshot, 200),
            NailOrderStateService.OPERATOR_SYSTEM, null, List.of());
    }

    @Transactional(rollbackFor = Exception.class)
    public NailAfterSaleEvidence addEvidence(String tenantId, Long consumerId, Long afterSaleId, String fileKey,
        String mediaType, String requestId) {
        requireRequestId(requestId);
        if (consumerId == null || fileKey == null || fileKey.isBlank() || fileKey.length() > 300
            || mediaType == null || mediaType.isBlank() || mediaType.length() > 32) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
        }
        NailAfterSale sale = require(tenantId, afterSaleId);
        if (!consumerId.equals(sale.getConsumerId())) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_NOT_OWNER);
        }
        if (!EVIDENCE_STATUSES.contains(sale.getStatus())) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_STATE_INVALID);
        }
        NailAfterSaleEvidence evidence = new NailAfterSaleEvidence();
        evidence.setId(IdWorker.getId());
        evidence.setTenantId(tenantId);
        evidence.setAfterSaleId(afterSaleId);
        evidence.setFileKey(fileKey);
        evidence.setMediaType(mediaType);
        evidence.setUploadedBy(consumerId);
        evidence.setUploadedByType("CONSUMER");
        sales.insertEvidence(evidence);
        return evidence;
    }

    /** Admin ruling on a fresh case. APPROVE moves to PROCESSING; REJECT closes the case as REJECTED. */
    @Transactional(rollbackFor = Exception.class)
    public AfterSaleDetail decide(String tenantId, Long afterSaleId, String requestId, Long operatorId,
        String decision, String note) {
        requireRequestId(requestId);
        boolean approve = "APPROVE".equals(decision);
        if (!approve && !"REJECT".equals(decision)) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
        }
        requireOperator(operatorId);
        requireNoteLength(note);
        NailAfterSale sale = require(tenantId, afterSaleId);
        String operation = approve ? "APPROVE" : "REJECT";
        NailAfterSaleAction existing = actions.find(tenantId, afterSaleId, requestId);
        if (existing != null) {
            if (!operation.equals(existing.getOperation())) {
                throw new NailBusinessException(NailErrorCode.AFTERSALE_REQUEST_CONFLICT);
            }
            return detail(sale);
        }
        if (!"APPLIED".equals(sale.getStatus())) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_STATE_INVALID);
        }
        String toStatus = approve ? "PROCESSING" : "REJECTED";
        if (!recordAction(tenantId, afterSaleId, requestId, operation, sale.getStatus(), toStatus, note, operatorId)) {
            return detail(sales.find(tenantId, afterSaleId));
        }
        if (sales.casStatus(tenantId, afterSaleId, "APPLIED", toStatus, approve ? null : new Date()) != 1) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_STATE_INVALID);
        }
        List<NailOrderStateService.OutboxEvent> events = approve ? List.of()
            : List.of(new NailOrderStateService.OutboxEvent("AFTERSALE_REJECTED", String.valueOf(afterSaleId),
                Map.of("orderId", sale.getOrderId(), "afterSaleId", afterSaleId)));
        states.apply(tenantId, sale.getOrderId(),
            new NailOrderStateService.Expect(null, null, null, "APPLIED"),
            NailOrderStateService.Change.afterSale(toStatus),
            approve ? "AFTERSALE_APPROVE" : "AFTERSALE_REJECT", requestId, truncate(note, 200),
            NailOrderStateService.OPERATOR_OPERATOR, operatorId, events);
        return detail(sales.find(tenantId, afterSaleId));
    }

    /** PROCESSING -> WAITING_CUSTOMER on both the case and the order, asking the consumer for more evidence. */
    @Transactional(rollbackFor = Exception.class)
    public AfterSaleDetail requestEvidence(String tenantId, Long afterSaleId, String requestId, Long operatorId,
        String note) {
        requireRequestId(requestId);
        requireOperator(operatorId);
        requireNoteLength(note);
        NailAfterSale sale = require(tenantId, afterSaleId);
        NailAfterSaleAction existing = actions.find(tenantId, afterSaleId, requestId);
        if (existing != null) {
            if (!"REQUEST_EVIDENCE".equals(existing.getOperation())) {
                throw new NailBusinessException(NailErrorCode.AFTERSALE_REQUEST_CONFLICT);
            }
            return detail(sale);
        }
        if (!"PROCESSING".equals(sale.getStatus())) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_STATE_INVALID);
        }
        if (!recordAction(tenantId, afterSaleId, requestId, "REQUEST_EVIDENCE", sale.getStatus(),
            "WAITING_CUSTOMER", note, operatorId)) {
            return detail(sales.find(tenantId, afterSaleId));
        }
        if (sales.casStatus(tenantId, afterSaleId, "PROCESSING", "WAITING_CUSTOMER", null) != 1) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_STATE_INVALID);
        }
        states.apply(tenantId, sale.getOrderId(),
            new NailOrderStateService.Expect(null, null, null, "PROCESSING"),
            NailOrderStateService.Change.afterSale("WAITING_CUSTOMER"),
            "AFTERSALE_REQUEST_EVIDENCE", requestId, truncate(note, 200),
            NailOrderStateService.OPERATOR_OPERATOR, operatorId, List.of());
        return detail(sales.find(tenantId, afterSaleId));
    }

    /**
     * Responsibility ruling followed by the refund saga. The decision row is the idempotency
     * anchor and commits BEFORE the channel submission (transaction split): race losers see
     * PROCESSING until the winner's refund settles, then the settlement listener closes the case
     * atomically with the money movement — safer than marking it resolved before the funds are
     * confirmed. Administrators retry with a fresh request id after a definitive channel
     * rejection; the failed refund row stays as history.
     */
    public AfterSaleDetail resolveWithRefund(String tenantId, Long afterSaleId, Long amountCents, String requestId,
        Long operatorId, String responsibilityType, String note) {
        requireRequestId(requestId);
        requireOperator(operatorId);
        requireNoteLength(note);
        if (amountCents == null || amountCents <= 0 || !RESPONSIBILITIES.contains(responsibilityType)) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
        }
        NailRefundOrder applied = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                RefundResolution resolution = tx.execute(status -> resolveRefundTx(tenantId, afterSaleId,
                    amountCents, requestId, operatorId, responsibilityType, note));
                if (resolution.replayed()) {
                    return resolution.detail();
                }
                applied = resolution.refund();
                break;
            } catch (DeadlockLoserDataAccessException | CannotAcquireLockException retryable) {
                NailResponsibilityDecision decided = actions.findDecision(tenantId, afterSaleId, requestId);
                if (decided != null) return detail(sales.find(tenantId, afterSaleId));
            }
        }
        if (applied == null) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_REQUEST_CONFLICT);
        }
        // Channel submission and settlement run OUTSIDE the decision transaction; the settlement
        // listener closes this case inside the same transaction that settles the money.
        payments.executeRefund(tenantId, applied);
        return detail(tenantId, afterSaleId);
    }

    private record RefundResolution(NailRefundOrder refund, AfterSaleDetail detail) {
        boolean replayed() {
            return refund == null;
        }
    }

    private RefundResolution resolveRefundTx(String tenantId, Long afterSaleId, Long amountCents, String requestId,
        Long operatorId, String responsibilityType, String note) {
        NailAfterSale sale = require(tenantId, afterSaleId);
        NailResponsibilityDecision existing = actions.findDecision(tenantId, afterSaleId, requestId);
        if (existing != null) {
            if (!"REFUND".equals(existing.getDecision())) {
                throw new NailBusinessException(NailErrorCode.AFTERSALE_REQUEST_CONFLICT);
            }
            // Current read: the winner may have committed after this transaction's snapshot began.
            return new RefundResolution(null, detail(sales.findForUpdate(tenantId, afterSaleId)));
        }
        if (!RESOLVABLE_STATUSES.contains(sale.getStatus())) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_STATE_INVALID);
        }
        if (!recordDecision(tenantId, afterSaleId, requestId, responsibilityType, "REFUND", amountCents, note,
            operatorId)) {
            return new RefundResolution(null, detail(sales.findForUpdate(tenantId, afterSaleId)));
        }
        // The refund APPLY joins this transaction (REQUIRED propagation), so the decision and the
        // durable APPLYING row commit atomically; submission happens after the commit.
        NailRefundOrder applied = payments.applyRefund(tenantId, sale.getOrderId(), amountCents,
            "售后退款:" + afterSaleId, requestId, NailOrderStateService.OPERATOR_OPERATOR, operatorId, afterSaleId);
        if (applied == null) {
            return new RefundResolution(null, detail(sales.findForUpdate(tenantId, afterSaleId)));
        }
        return new RefundResolution(applied, null);
    }

    /**
     * Redo ruling: same shape as the refund resolve but no money movement. The AFTERSALE_RESOLVED
     * outbox event is where the fulfillment domain would later pick the order up to create the
     * redo production round (out of P0 scope).
     */
    @Transactional(rollbackFor = Exception.class)
    public AfterSaleDetail resolveWithRedo(String tenantId, Long afterSaleId, String requestId, Long operatorId,
        String responsibilityType, String note) {
        requireRequestId(requestId);
        requireOperator(operatorId);
        requireNoteLength(note);
        if (!RESPONSIBILITIES.contains(responsibilityType)) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
        }
        NailAfterSale sale = require(tenantId, afterSaleId);
        NailResponsibilityDecision existing = actions.findDecision(tenantId, afterSaleId, requestId);
        if (existing != null) {
            if (!"REDO".equals(existing.getDecision())) {
                throw new NailBusinessException(NailErrorCode.AFTERSALE_REQUEST_CONFLICT);
            }
            return detail(sale);
        }
        if (!RESOLVABLE_STATUSES.contains(sale.getStatus())) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_STATE_INVALID);
        }
        String fromStatus = sale.getStatus();
        if (!recordDecision(tenantId, afterSaleId, requestId, responsibilityType, "REDO", 0L, note, operatorId)) {
            return detail(sales.find(tenantId, afterSaleId));
        }
        recordAction(tenantId, afterSaleId, requestId, "EXECUTE_REDO", fromStatus, "RESOLVED", note, operatorId);
        if (sales.casStatus(tenantId, afterSaleId, fromStatus, "RESOLVED", new Date()) != 1) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_STATE_INVALID);
        }
        states.apply(tenantId, sale.getOrderId(),
            new NailOrderStateService.Expect(null, null, null, fromStatus),
            NailOrderStateService.Change.afterSale("RESOLVED"),
            "AFTERSALE_RESOLVE", requestId, truncate(note, 200),
            NailOrderStateService.OPERATOR_OPERATOR, operatorId,
            List.of(new NailOrderStateService.OutboxEvent("AFTERSALE_RESOLVED", String.valueOf(afterSaleId),
                Map.of("orderId", sale.getOrderId(), "afterSaleId", afterSaleId, "decision", "REDO",
                    "responsibility", responsibilityType))));
        return detail(sales.find(tenantId, afterSaleId));
    }

    /** Archive a concluded case; the order's after-sale dimension follows into CLOSED. */
    @Transactional(rollbackFor = Exception.class)
    public AfterSaleDetail close(String tenantId, Long afterSaleId, String requestId, Long operatorId) {
        requireRequestId(requestId);
        requireOperator(operatorId);
        NailAfterSale sale = require(tenantId, afterSaleId);
        NailAfterSaleAction existing = actions.find(tenantId, afterSaleId, requestId);
        if (existing != null) {
            if (!"CLOSE".equals(existing.getOperation())) {
                throw new NailBusinessException(NailErrorCode.AFTERSALE_REQUEST_CONFLICT);
            }
            return detail(sale);
        }
        if (!CLOSABLE_STATUSES.contains(sale.getStatus())) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_STATE_INVALID);
        }
        String fromStatus = sale.getStatus();
        if (!recordAction(tenantId, afterSaleId, requestId, "CLOSE", fromStatus, "CLOSED", null, operatorId)) {
            return detail(sales.find(tenantId, afterSaleId));
        }
        if (sales.casStatus(tenantId, afterSaleId, fromStatus, "CLOSED", null) != 1) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_STATE_INVALID);
        }
        // CAS takes one expected value per column, so branch on the loaded case status.
        states.apply(tenantId, sale.getOrderId(),
            new NailOrderStateService.Expect(null, null, null, fromStatus),
            NailOrderStateService.Change.afterSale("CLOSED"),
            "AFTERSALE_CLOSE", requestId, null, NailOrderStateService.OPERATOR_OPERATOR, operatorId, List.of());
        return detail(sales.find(tenantId, afterSaleId));
    }

    /** Tenant view of open cases untouched for {@code hours} — the escalation worklist, read-only. */
    public TableDataInfo<NailAfterSale> listStale(String tenantId, int hours, PageQuery pageQuery) {
        Date before = new Date(System.currentTimeMillis()
            - Math.min(Math.max(hours, 1), 720) * 3600_000L);
        Page<NailAfterSale> page = sales.selectPageStale(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(), tenantId, before);
        return TableDataInfo.build(page);
    }

    public AfterSaleDetail detail(String tenantId, Long afterSaleId) {
        return detail(require(tenantId, afterSaleId));
    }

    /** Consumer detail: cross-tenant 404, cross-consumer 403. */
    public AfterSaleDetail detailForConsumer(String tenantId, Long consumerId, Long afterSaleId) {
        NailAfterSale sale = sales.find(tenantId, afterSaleId);
        if (sale == null) throw new NailBusinessException(NailErrorCode.AFTERSALE_NOT_FOUND);
        if (!consumerId.equals(sale.getConsumerId())) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_NOT_OWNER);
        }
        return detail(sale);
    }

    public List<NailAfterSale> listMine(String tenantId, Long consumerId, int limit) {
        return sales.listByConsumer(tenantId, consumerId, Math.min(Math.max(limit, 1), 50));
    }

    public TableDataInfo<NailAfterSale> listByStatus(String tenantId, String status, PageQuery pageQuery) {
        String filter = status == null || status.isBlank() ? null : status;
        Page<NailAfterSale> page = sales.selectPageByStatus(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(), tenantId, filter);
        return TableDataInfo.build(page);
    }

    private AfterSaleDetail detail(NailAfterSale sale) {
        return new AfterSaleDetail(sale, sales.items(sale.getTenantId(), sale.getId()),
            sales.evidence(sale.getTenantId(), sale.getId()));
    }

    private NailAfterSale require(String tenantId, Long afterSaleId) {
        NailAfterSale sale = sales.find(tenantId, afterSaleId);
        if (sale == null) throw new NailBusinessException(NailErrorCode.AFTERSALE_NOT_FOUND);
        return sale;
    }

    /** Returns false when the unique key says another worker already recorded this request. */
    private boolean recordAction(String tenantId, Long afterSaleId, String requestId, String operation,
        String fromStatus, String toStatus, String note, Long operatorId) {
        return recordAction(tenantId, afterSaleId, requestId, operation, fromStatus, toStatus, note,
            NailOrderStateService.OPERATOR_OPERATOR, operatorId);
    }

    /** 同上，但显式区分操作人类型：规则自动通过是 SYSTEM，人工动作是 OPERATOR，两者共用同一份审计。 */
    private boolean recordAction(String tenantId, Long afterSaleId, String requestId, String operation,
        String fromStatus, String toStatus, String note, String operatorType, Long operatorId) {
        NailAfterSaleAction action = new NailAfterSaleAction();
        action.setId(IdWorker.getId());
        action.setTenantId(tenantId);
        action.setAfterSaleId(afterSaleId);
        action.setRequestId(requestId);
        action.setOperation(operation);
        action.setFromStatus(fromStatus);
        action.setToStatus(toStatus);
        action.setNote(note);
        action.setOperatorType(operatorType);
        action.setOperatorId(operatorId);
        try {
            actions.insert(action);
            return true;
        } catch (DuplicateKeyException raced) {
            NailAfterSaleAction winner = actions.findForUpdate(tenantId, afterSaleId, requestId);
            if (winner != null && operation.equals(winner.getOperation())) return false;
            throw new NailBusinessException(NailErrorCode.AFTERSALE_REQUEST_CONFLICT);
        }
    }

    private boolean recordDecision(String tenantId, Long afterSaleId, String requestId, String responsibilityType,
        String decision, Long refundAmount, String note, Long operatorId) {
        NailResponsibilityDecision row = new NailResponsibilityDecision();
        row.setId(IdWorker.getId());
        row.setTenantId(tenantId);
        row.setAfterSaleId(afterSaleId);
        row.setResponsibility(responsibilityType);
        row.setDecision(decision);
        row.setRefundAmount(refundAmount);
        row.setNote(note);
        row.setDecidedBy(operatorId);
        row.setRequestId(requestId);
        try {
            actions.insertDecision(row);
            return true;
        } catch (DuplicateKeyException raced) {
            NailResponsibilityDecision winner = actions.findDecisionForUpdate(tenantId, afterSaleId, requestId);
            if (winner != null && decision.equals(winner.getDecision())) return false;
            throw new NailBusinessException(NailErrorCode.AFTERSALE_REQUEST_CONFLICT);
        }
    }

    private static void requireRequestId(String requestId) {
        if (requestId == null || requestId.isBlank() || requestId.length() > 64) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
        }
    }

    private static void requireOperator(Long operatorId) {
        if (operatorId == null) throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
    }

    private static void requireNoteLength(String note) {
        if (note != null && note.length() > 500) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
        }
    }

    /** The order transition reason column is capped at 200 chars. */
    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
