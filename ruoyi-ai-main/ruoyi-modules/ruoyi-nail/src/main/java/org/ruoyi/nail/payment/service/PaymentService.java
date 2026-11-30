package org.ruoyi.nail.payment.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.notification.service.OutboxWriter;
import org.ruoyi.nail.payment.config.PaymentProperties;
import org.ruoyi.nail.payment.observability.PaymentMetrics;
import org.ruoyi.nail.payment.domain.NailPaymentNotification;
import org.ruoyi.nail.payment.domain.NailPaymentOrder;
import org.ruoyi.nail.payment.domain.NailPaymentQueryCandidate;
import org.ruoyi.nail.payment.domain.NailPaymentTransaction;
import org.ruoyi.nail.payment.domain.NailReconciliationRecord;
import org.ruoyi.nail.payment.domain.NailRefundOrder;
import org.ruoyi.nail.payment.domain.NailRefundTransition;
import org.ruoyi.nail.payment.domain.ReconciliationCandidate;
import org.ruoyi.nail.payment.mapper.NailPaymentMapper;
import org.ruoyi.nail.payment.mapper.NailRefundMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.mapper.NailOrderMapper;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Payment lifecycle. Orders are only touched through {@link NailOrderStateService}; every write
 * path is idempotent on the unique keys defined by V053 (pay_request_id / notify_id /
 * refund_request_id) so replays and provider retries return the original result.
 */
@Slf4j
@Service
public class PaymentService {

    public record PrepayView(Long paymentOrderId, String prepayToken, Long amount, String currency, Date expireTime) {}
    public record PaymentStatusView(Long orderId, String orderStatus, String paymentStatus, String paymentOrderStatus,
        Long amount, String prepayToken, Date paidTime) {}
    /** Cashier payload: params follow the provider's invocation contract; empty map means poll status instead. */
    public record CashierView(Long orderId, Long paymentOrderId, Long amount, String currency,
        String prepayToken, Map<String, Object> cashierParams) {}
    public record ProviderQueryView(Long paymentOrderId, Long orderId, String providerState, String localStatus,
        String orderStatus, String paymentStatus, boolean settled, String providerTxnId) {}
    public record RefundView(Long refundId, String refundNo, Long amount, String status, Date settledTime,
        boolean replayed) {}
    /**
     * 收款流水审计视图。providerTxnId 是渠道侧交易号，运营对账时必需，因此下发；
     * notifyId（回调幂等键）属内部实现细节，不对外暴露。
     */
    public record TransactionView(Long transactionId, Long orderId, Long paymentOrderId, String provider,
        String providerTxnId, Long amount, Long refundedAmount, String status, Date paidTime) {}

    private static final Duration PREPAY_VALIDITY = Duration.ofHours(2);

    private final NailOrderStateService states;
    private final NailOrderMapper orders;
    private final NailPaymentMapper payments;
    private final NailRefundMapper refunds;
    private final OutboxWriter outbox;
    private final PaymentProviderRouter providers;
    private final PaymentProperties paymentProperties;
    private final ObjectProvider<RefundSettlementListener> settlementListeners;
    private final ObjectProvider<RefundAfterSaleGuard> afterSaleGuards;
    private final PaymentMetrics paymentMetrics;
    private final TransactionTemplate tx;
    private final ObjectMapper json;

    public PaymentService(NailOrderStateService states, NailOrderMapper orders, NailPaymentMapper payments,
        NailRefundMapper refunds, OutboxWriter outbox, PaymentProviderRouter providers,
        PaymentProperties paymentProperties, ObjectProvider<RefundSettlementListener> settlementListeners,
        ObjectProvider<RefundAfterSaleGuard> afterSaleGuards, PaymentMetrics paymentMetrics,
        PlatformTransactionManager transactionManager, ObjectMapper json) {
        this.states = states;
        this.orders = orders;
        this.payments = payments;
        this.refunds = refunds;
        this.outbox = outbox;
        this.providers = providers;
        this.paymentProperties = paymentProperties;
        this.settlementListeners = settlementListeners;
        this.afterSaleGuards = afterSaleGuards;
        this.paymentMetrics = paymentMetrics;
        this.tx = new TransactionTemplate(transactionManager);
        this.json = json;
    }

    /**
     * Consumer prepay (prepay saga mirror): the channel network call runs OUTSIDE any transaction.
     * Reads/gates happen first, the provider is called on uncommitted-session state, and a short
     * transaction persists only the payment order with its unique-key arbitration — so a slow
     * channel can never hold the order row lock. A crash after the channel accepted the prepay
     * merely wastes a prepay_id: no money moved, and the next request mints a fresh token.
     */
    public PrepayView prepay(String tenantId, Long consumerId, Long orderId, String requestId) {
        NailOrder order = states.require(tenantId, orderId);
        if (!order.getConsumerId().equals(consumerId)) {
            throw new NailBusinessException(NailErrorCode.TRADE_ORDER_NOT_FOUND);
        }
        if (!"PENDING_PAYMENT".equals(order.getOrderStatus()) || !"UNPAID".equals(order.getPaymentStatus())) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_STATE_INVALID);
        }
        NailPaymentOrder existing = payments.findOrderByRequest(tenantId, orderId, requestId);
        if (existing != null) {
            return prepayView(existing);
        }
        NailPaymentOrder active = payments.findActiveOrder(tenantId, orderId);
        if (active != null) {
            return prepayView(active);
        }
        // New prepay traffic follows the configured active channel; replays above return the
        // original attempt regardless, so switching activeProvider never splits one order.
        PaymentProvider channel = providers.require(paymentProperties.getActiveProvider());
        PaymentProvider.PrepayResult prepay = channel.createPrepay(new PaymentProvider.PrepayCommand(
            tenantId, consumerId, order.getOrderNo(), order.getTotalAmount(), order.getOrderNo()));
        NailPaymentOrder payment = new NailPaymentOrder();
        payment.setId(IdWorker.getId());
        payment.setTenantId(tenantId);
        payment.setOrderId(orderId);
        payment.setConsumerId(consumerId);
        payment.setAmount(order.getTotalAmount());
        payment.setCurrency(order.getCurrency());
        payment.setProvider(channel.provider());
        payment.setPrepayToken(prepay.prepayToken());
        payment.setStatus("CREATED");
        payment.setPayRequestId(requestId);
        payment.setExpireTime(new Date(System.currentTimeMillis() + PREPAY_VALIDITY.toMillis()));
        payment.setVersion(0);
        try {
            tx.executeWithoutResult(status -> payments.insertOrder(payment));
        } catch (DuplicateKeyException raced) {
            // A concurrent prepay on the same order won the active-attempt unique key.
            NailPaymentOrder winner = payments.findActiveOrderForUpdate(tenantId, orderId);
            if (winner == null) {
                throw new NailBusinessException(NailErrorCode.PAYMENT_REQUEST_CONFLICT);
            }
            return prepayView(winner);
        }
        return prepayView(payment);
    }

    /**
     * Single entry point for provider callbacks. The callback is always ledgered first (REJECTED on
     * signature/amount failures), the business effect commits in one transaction (markPaid +
     * transaction row + payment order PAID + outbox event), and duplicate callbacks answer
     * DUPLICATED without re-advancing any state.
     */
    public String handleNotification(String tenantId, PaymentProvider paymentProvider,
        PaymentProvider.ProviderNotification notification, String notifyIdSource) {
        String rawPayload = notification.rawPayload();
        boolean signatureValid;
        try {
            signatureValid = paymentProvider.verifyNotification(notification);
        } catch (RuntimeException brokenVerifier) {
            signatureValid = false;
        }
        PaymentProvider.ProviderEvent event = signatureValid ? paymentProvider.parseNotification(notification) : null;
        if (event == null) {
            // Unreadable payload or invalid signature: ledger what can be attributed, then reject.
            PaymentProvider.ProviderEvent identified = parseQuietly(paymentProvider, notification);
            if (identified != null && identified.notifyId() != null) {
                recordNotification(tenantId, paymentProvider.provider(), "PAYMENT", identified.notifyId(),
                    rawPayload, "REJECTED", signatureValid);
            }
            throw new NailBusinessException(NailErrorCode.PAYMENT_NOTIFY_INVALID);
        }
        String providerName = paymentProvider.provider();
        String kind = event.kind() == null || event.kind().isBlank() ? "PAYMENT" : event.kind();
        String notifyId = event.notifyId() == null || event.notifyId().isBlank() ? notifyIdSource : event.notifyId();
        if (notifyId == null || notifyId.isBlank()) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_NOTIFY_INVALID);
        }
        NailPaymentNotification ledger = payments.findNotification(tenantId, providerName, kind, notifyId);
        if (ledger != null && "PROCESSED".equals(ledger.getOutcome())) {
            return "DUPLICATED";
        }
        if (!"PAYMENT".equals(kind)) {
            // P0 settles refunds synchronously inside createRefund; refund callbacks are only ledgered.
            // An ABNORMAL or CLOSED refund callback signals a provider-side failure that the saga
            // may or may not have recovered from yet — surface it for the ops dashboard instead of
            // silently consuming the notification.
            if (!event.success()) {
                log.warn("Refund callback reports failure, tenantId={}, notifyId={}, orderNo={}",
                    tenantId, event.notifyId(), event.orderNo());
                paymentMetrics.refundFailed(tenantId);
            }
            recordNotification(tenantId, providerName, kind, notifyId, rawPayload, "PROCESSED", signatureValid);
            return "RECEIVED";
        }
        if (!event.success()) {
            recordNotification(tenantId, providerName, kind, notifyId, rawPayload, "REJECTED", signatureValid);
            return "REJECTED";
        }
        NailOrder order = orders.findByOrderNo(tenantId, event.orderNo());
        if (order == null) {
            recordNotification(tenantId, providerName, kind, notifyId, rawPayload, "REJECTED", signatureValid);
            throw new NailBusinessException(NailErrorCode.PAYMENT_ORDER_NOT_FOUND);
        }
        if (event.amountCents() == null || !event.amountCents().equals(order.getTotalAmount())) {
            recordNotification(tenantId, providerName, kind, notifyId, rawPayload, "REJECTED", signatureValid);
            throw new NailBusinessException(NailErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }
        NailPaymentOrder paymentOrder = payments.findLatestOrder(tenantId, order.getId());
        if (paymentOrder == null) {
            recordNotification(tenantId, providerName, kind, notifyId, rawPayload, "REJECTED", signatureValid);
            throw new NailBusinessException(NailErrorCode.PAYMENT_ORDER_NOT_FOUND);
        }
        if ("PAID".equals(paymentOrder.getStatus()) || payments.findTransactionByNotifyId(tenantId, notifyId) != null) {
            // A previous callback already settled this payment; ledger this one and stop.
            recordNotification(tenantId, providerName, kind, notifyId, rawPayload, "PROCESSED", signatureValid);
            return "DUPLICATED";
        }
        String outcome = settlePaid(tenantId, order, paymentOrder, providerName, event.providerTxnId(), notifyId,
            event.amountCents());
        if ("PROCESSED".equals(outcome)) {
            // The PROCESSED ledger write now happens after the settlement transaction commits
            // (shared-path trade-off); a callback replay after this point self-heals via the
            // payment-ALREADY-PAID branch above.
            recordNotification(tenantId, providerName, kind, notifyId, rawPayload, "PROCESSED", signatureValid);
        }
        return outcome;
    }

    /**
     * Single settlement path shared by callbacks and active provider queries. All writes are
     * idempotent on V053 unique keys (notify_id / provider_txn_id / transition request key); the
     * order state only moves through {@link NailOrderStateService#markPaid}. Returns PROCESSED when
     * this call settled the payment, DUPLICATED when a previous settlement already stands.
     */
    private String settlePaid(String tenantId, NailOrder order, NailPaymentOrder paymentOrder, String providerName,
        String providerTxnId, String notifyId, Long amountCents) {
        if (amountCents == null || !amountCents.equals(order.getTotalAmount())) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }
        if (!amountCents.equals(paymentOrder.getAmount())) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }
        try {
            tx.executeWithoutResult(status -> {
                // markPaid is replay-safe on the notify id as transition request key.
                states.markPaid(tenantId, order.getId(), notifyId);
                Date paidTime = new Date();
                payments.insertTransaction(transactionRow(tenantId, paymentOrder, order.getId(), providerName,
                    providerTxnId, amountCents, notifyId, paidTime));
                payments.markOrderPaid(tenantId, paymentOrder.getId(), paidTime);
                outbox.append(tenantId, "PAYMENT_SUCCEEDED", String.valueOf(order.getId()),
                    Map.of("orderId", order.getId(), "paymentOrderId", paymentOrder.getId(), "amount", amountCents));
            });
        } catch (DuplicateKeyException raced) {
            // The transaction unique keys (notify_id / provider_txn_id) arbitrate concurrent callbacks.
            return "DUPLICATED";
        } catch (NailBusinessException conflict) {
            if (NailErrorCode.TRADE_STATE_INVALID.equals(conflict.getErrorCode())
                && (payments.findTransactionByNotifyId(tenantId, notifyId) != null || alreadyPaid(tenantId, order.getId()))) {
                return "DUPLICATED";
            }
            throw conflict;
        }
        return "PROCESSED";
    }

    /**
     * Admin "主动查单": asks the provider for the authoritative status of one payment order and
     * settles it when the provider says PAID (lost-callback recovery). Provider CLOSED/NOT_PAID
     * answers never change local state; a paid answer on a CLOSED/FAILED local order is refused so
     * a human resolves the conflict through the reconciliation page.
     */
    public ProviderQueryView queryProvider(String tenantId, Long paymentOrderId) {
        NailPaymentOrder payment = payments.findById(tenantId, paymentOrderId);
        if (payment == null) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_ORDER_NOT_FOUND);
        }
        NailOrder order = states.require(tenantId, payment.getOrderId());
        if ("PAID".equals(payment.getStatus())) {
            return providerQueryView(payment, order, "PAID", false, null);
        }
        // Query the provider for any non-PAID local status: a paid answer on a CLOSED/FAILED local
        // order is a human-visible conflict, not a silently-skipped mismatch. Routing follows the
        // provider recorded on the payment order, not the currently active channel.
        PaymentProvider channel = providers.require(payment.getProvider());
        PaymentProvider.QueryResult result = channel.queryOrder(new PaymentProvider.QueryCommand(
            tenantId, order.getOrderNo(), payment.getAmount()));
        if (result == null || result.state() == null || result.state().isBlank()) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
        }
        if (!"PAID".equals(result.state())) {
            if ("CREATED".equals(payment.getStatus()) || "PAYING".equals(payment.getStatus())) {
                return providerQueryView(payment, order, result.state(), false, result.providerTxnId());
            }
            throw new NailBusinessException(NailErrorCode.PAYMENT_STATE_INVALID);
        }
        if (result.providerTxnId() == null || result.providerTxnId().isBlank()) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
        }
        if (result.amountCents() != null && !result.amountCents().equals(payment.getAmount())) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }
        if (!"CREATED".equals(payment.getStatus()) && !"PAYING".equals(payment.getStatus())) {
            recordPaymentConflict(tenantId, channel.provider(), order.getOrderNo(), payment.getAmount(),
                "LOCAL_" + payment.getStatus() + "_PROVIDER_PAID");
            throw new NailBusinessException(NailErrorCode.PAYMENT_STATE_INVALID);
        }
        try {
            String outcome = settlePaid(tenantId, order, payment, channel.provider(), result.providerTxnId(),
                queryNotifyId(result.providerTxnId()), payment.getAmount());
            NailPaymentOrder latest = payments.findLatestOrder(tenantId, order.getId());
            return providerQueryView(latest, order, "PAID", "PROCESSED".equals(outcome), result.providerTxnId());
        } catch (NailBusinessException conflict) {
            // The provider says PAID but the local order was CANCELLED mid-settlement: record it.
            if (NailErrorCode.TRADE_STATE_INVALID.equals(conflict.getErrorCode())) {
                recordPaymentConflict(tenantId, channel.provider(), order.getOrderNo(), payment.getAmount(),
                    "ORDER_STATE_CONFLICT");
            }
            throw conflict;
        }
    }

    /**
     * Reconciliation sweep: queries the provider for every unsettled payment order (batch-limited,
     * cross-tenant) so payments whose callbacks were lost converge without human clicks. Per-row
     * failures are logged and skipped; the next run picks them up again.
     */
    public int sweepUnsettledPayments(int limit) {
        List<NailPaymentQueryCandidate> candidates = payments.findPendingSweep(Math.max(1, Math.min(limit, 500)));
        AtomicInteger settled = new AtomicInteger();
        for (NailPaymentQueryCandidate candidate : candidates) {
            try {
                TenantHelper.dynamic(candidate.getTenantId(), () -> {
                    if (queryProvider(candidate.getTenantId(), candidate.getId()).settled()) {
                        settled.incrementAndGet();
                    }
                });
            } catch (RuntimeException failure) {
                log.warn("Payment query sweep failed, tenantId={}, paymentOrderId={}",
                    candidate.getTenantId(), candidate.getId(), failure);
            }
        }
        return settled.get();
    }

    /**
     * Builds reconciliation records for the business day from the provider bill. Providers without
     * a bill feed (MOCK) contribute nothing — the day stays manual on the reconciliation page. Any
     * provider/tenant pair whose bill disagrees with the local ledger yields a DIFF record that a
     * human must resolve; nothing is auto-overwritten.
     */
    public int autoReconcile(LocalDate bizDate) {
        List<ReconciliationCandidate> scopes = refunds.findReconCandidates(
            dayBoundary(bizDate, 0), dayBoundary(bizDate, 1));
        int generated = 0;
        for (ReconciliationCandidate scope : scopes) {
            PaymentProvider channel = providers.find(scope.getProvider()).orElse(null);
            if (channel == null) {
                // The channel bean is not wired (e.g. WECHAT disabled): the day stays manual.
                continue;
            }
            PaymentProvider.DailyBill bill = channel.queryDailyBill(scope.getTenantId(), scope.getProvider(), bizDate);
            if (bill == null) {
                continue;
            }
            generateRecord(scope.getTenantId(), scope.getProvider(), bizDate, bill.totalCents());
            generated++;
        }
        return generated;
    }

    private ProviderQueryView providerQueryView(NailPaymentOrder payment, NailOrder order, String providerState,
        boolean settled, String providerTxnId) {
        return new ProviderQueryView(payment.getId(), order.getId(), providerState, payment.getStatus(),
            order.getOrderStatus(), order.getPaymentStatus(), settled, providerTxnId);
    }

    /** Synthesized notify id for query-based settlements; deterministic so replays dedupe on the same key. */
    private static String queryNotifyId(String providerTxnId) {
        String id = "Q" + providerTxnId;
        return id.length() <= 64 ? id : id.substring(0, 64);
    }

    /**
     * Records a provider/local payment conflict into today's reconciliation record so a human can
     * resolve it. One conflict entry per orderNo; existing entries for the same order are replaced.
     */
    private void recordPaymentConflict(String tenantId, String providerName, String orderNo, long amountCents,
        String reason) {
        try {
            LocalDate today = LocalDate.now();
            NailReconciliationRecord existing = refunds.findReconciliation(tenantId, today, providerName);
            List<Map<String, Object>> conflicts = new ArrayList<>();
            if (existing != null && existing.getDetail() != null && !existing.getDetail().isBlank()) {
                try {
                    JsonNode detail = json.readTree(existing.getDetail());
                    JsonNode node = detail.get("conflicts");
                    if (node != null && node.isArray()) {
                        for (JsonNode entry : node) {
                            Map<String, Object> copy = new LinkedHashMap<>();
                            entry.fields().forEachRemaining(field ->
                                copy.put(field.getKey(), json.convertValue(field.getValue(), Object.class)));
                            conflicts.add(copy);
                        }
                    }
                } catch (Exception parseFailure) {
                    // Tolerate a malformed legacy detail: treat it as having no conflicts.
                }
            }
            conflicts.removeIf(entry -> orderNo.equals(String.valueOf(entry.get("orderNo"))));
            Map<String, Object> newEntry = new LinkedHashMap<>();
            newEntry.put("orderNo", orderNo);
            newEntry.put("amountCents", amountCents);
            newEntry.put("reason", reason);
            newEntry.put("detectedAt", LocalDateTime.now().toString());
            conflicts.add(newEntry);

            NailReconciliationRecord record = new NailReconciliationRecord();
            record.setTenantId(tenantId);
            record.setBizDate(today);
            record.setProvider(providerName);
            if (existing == null) {
                record.setId(IdWorker.getId());
                record.setExpectedAmount(0L);
                record.setActualAmount(0L);
                record.setDiffAmount(0L);
            } else {
                record.setId(existing.getId());
                record.setExpectedAmount(existing.getExpectedAmount());
                record.setActualAmount(existing.getActualAmount());
                record.setDiffAmount(existing.getDiffAmount());
            }
            record.setStatus("DIFF");
            record.setDetail(writeJson(Map.of("conflicts", conflicts)));
            if (existing == null) {
                try {
                    refunds.insertReconciliation(record);
                } catch (DuplicateKeyException raced) {
                    refunds.updateReconciliation(record);
                }
            } else {
                refunds.updateReconciliation(record);
            }
            log.error("Payment conflict requires human resolution, tenantId={}, orderNo={}, reason={}",
                tenantId, orderNo, reason);
        } catch (RuntimeException swallow) {
            // This runs inside queryProvider's exception paths; the original failure must propagate.
            log.warn("Failed to record payment conflict, tenantId={}, orderNo={}", tenantId, orderNo, swallow);
        }
    }

    /**
     * Admin-initiated refund (refund saga). Idempotent on (tenant, order, refund_request_id);
     * replays converge through {@link #convergeRefund} without a second blind submission. The
     * happy path stays synchronous: the APPLY transaction durably commits the APPLYING row first,
     * the channel call runs OUTSIDE any transaction, then the SETTLE transaction converges the
     * order (markSuccess CAS gates every write, so replays can never double-add money). A crash
     * between apply and settle is recovered by the query-first scheduler.
     */
    public RefundView createRefund(String tenantId, Long orderId, Long amountCents, String reason,
        String requestId, Long operatorId) {
        NailRefundOrder replay = refunds.findByRequest(tenantId, orderId, requestId);
        if (replay != null) {
            return convergeRefund(tenantId, replay);
        }
        NailRefundOrder refund = applyRefund(tenantId, orderId, amountCents, reason, requestId,
            NailOrderStateService.OPERATOR_OPERATOR, operatorId, null);
        if (refund == null) {
            // Lost the insert race with a concurrent identical request; the winner owns the row and
            // its channel submission. FOR UPDATE blocks until the winner's APPLY tx commits.
            NailRefundOrder winner = refunds.findByRequestForUpdate(tenantId, orderId, requestId);
            if (winner == null) {
                throw new NailBusinessException(NailErrorCode.PAYMENT_REQUEST_CONFLICT);
            }
            return refundView(winner, true);
        }
        return executeRefund(tenantId, refund);
    }

    /**
     * APPLY transaction: refund gates + REFUND_APPLY order CAS + durable APPLYING row + audit
     * transition, atomically. Returns null when a concurrent identical request won the
     * (tenant, order, request) unique key — the winner owns the channel submission. afterSaleId
     * links the originating after-sale resolution (null for admin refunds); initial
     * next_attempt_time grants the owner a grace window before the recovery scheduler may touch
     * the row, so a live synchronous flow is never swept mid-flight.
     */
    public NailRefundOrder applyRefund(String tenantId, Long orderId, Long amountCents, String reason,
        String requestId, String operatorType, Long operatorId, Long afterSaleId) {
        return tx.execute(status -> {
            if (amountCents == null || amountCents <= 0) {
                throw new NailBusinessException(NailErrorCode.PAYMENT_STATE_INVALID);
            }
            // Ownership/lifecycle gate first: cross-tenant or non-refundable orders must see the
            // state problem, not a derived lookup error.
            NailOrder current = states.require(tenantId, orderId);
            if (!"CONFIRMED".equals(current.getOrderStatus())
                || !("PAID".equals(current.getPaymentStatus()) || "PART_REFUNDED".equals(current.getPaymentStatus()))) {
                throw new NailBusinessException(NailErrorCode.PAYMENT_STATE_INVALID);
            }
            NailPaymentTransaction txn = payments.findTransactionByOrder(tenantId, orderId);
            if (txn == null) {
                throw new NailBusinessException(NailErrorCode.PAYMENT_STATE_INVALID);
            }
            // Direct refunds must not orphan an open after-sale case: that case could never close
            // (its settlement linkage only exists on refunds born from the resolution flow).
            RefundAfterSaleGuard refundGuard = afterSaleGuards.getIfAvailable();
            if (refundGuard != null && afterSaleId == null) {
                String blockReason = refundGuard.blockingReason(tenantId, orderId);
                if (blockReason != null) {
                    throw new NailBusinessException(NailErrorCode.PAYMENT_AFTERSALE_OPEN);
                }
            }
            long refundable = txn.getAmount() - txn.getRefundedAmount();
            if (amountCents > refundable) {
                throw new NailBusinessException(NailErrorCode.PAYMENT_REFUND_EXCEEDS);
            }
            String refundReason = reason == null || reason.isBlank() ? "管理员退款" : reason;
            states.apply(tenantId, orderId,
                new NailOrderStateService.Expect("CONFIRMED", current.getPaymentStatus(), null, null),
                NailOrderStateService.Change.payment("REFUNDING"),
                "REFUND_APPLY", requestId, refundReason, operatorType, operatorId, List.of());
            NailRefundOrder refund = new NailRefundOrder();
            refund.setId(IdWorker.getId());
            refund.setTenantId(tenantId);
            refund.setOrderId(orderId);
            refund.setTransactionId(txn.getId());
            refund.setRefundNo("RF" + refund.getId());
            refund.setAmount(amountCents);
            refund.setStatus("APPLYING");
            refund.setReason(refundReason);
            refund.setRefundRequestId(requestId);
            refund.setOperatorType(operatorType);
            refund.setOperatorId(operatorId);
            refund.setAfterSaleId(afterSaleId);
            refund.setAttemptCount(0);
            refund.setNextAttemptTime(new Date(System.currentTimeMillis() + backoffMillis(0)));
            try {
                refunds.insert(refund);
            } catch (DuplicateKeyException raced) {
                return null;
            }
            refunds.insertTransition(refundTransition(tenantId, refund, null, "APPLYING", "APPLY", requestId,
                operatorType, operatorId, null));
            return refund;
        });
    }

    /**
     * Owner path: submit the channel refund and converge. Definitive rejections fail the refund
     * (order reverted, history kept); unknown outcomes (transport failure) keep the durable
     * APPLYING row for the query-first recovery scheduler instead of guessing.
     */
    public RefundView executeRefund(String tenantId, NailRefundOrder refund) {
        PaymentProvider.RefundResult result;
        try {
            result = submitRefund(tenantId, refund);
        } catch (NailBusinessException unknownOutcome) {
            scheduleRetry(tenantId, refund.getId(), nextAttempt(refund));
            throw unknownOutcome;
        }
        if (!result.success()) {
            failRefund(tenantId, refund, "渠道拒绝退款");
            throw new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
        }
        return settleRefund(tenantId, refund, result.providerRefundId());
    }

    /**
     * Rebuilds the channel command from fresh reads: a swept refund must never trust stale
     * references carried on the refund row alone.
     */
    private PaymentProvider.RefundResult submitRefund(String tenantId, NailRefundOrder refund) {
        NailOrder order = states.require(tenantId, refund.getOrderId());
        NailPaymentTransaction txn = payments.findTransactionByOrder(tenantId, refund.getOrderId());
        if (txn == null) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_STATE_INVALID);
        }
        PaymentProvider channel = providers.require(txn.getProvider());
        paymentMetrics.refundSubmitted(tenantId);
        return channel.refund(new PaymentProvider.RefundCommand(tenantId, order.getOrderNo(),
            txn.getProviderTxnId(), refund.getRefundNo(), refund.getAmount(), txn.getAmount(),
            refund.getReason()));
    }

    /**
     * SETTLE transaction: the markSuccess CAS is the one-write gate — a 0-row CAS means the refund
     * was already settled (or failed) elsewhere, and NOTHING else runs, which is what makes the
     * refunded_amount accumulation exactly-once. The after-sale closure (if linked) runs AFTER
     * this transaction commits, in its own compensated transaction: running it inside would let
     * a closure failure mark the shared transaction rollback-only (UnexpectedRollbackException)
     * and undo a refund the channel has already paid. A closure failure therefore leaves the case
     * at its prior status for operator resolution — never re-blocks the money.
     */
    public RefundView settleRefund(String tenantId, NailRefundOrder refund, String providerRefundId) {
        RefundView view = tx.execute(status -> {
            Date settledTime = new Date();
            if (refunds.markSuccess(tenantId, refund.getId(), providerRefundId, settledTime) == 0) {
                return refundView(refunds.findById(tenantId, refund.getId()), true);
            }
            paymentMetrics.refundSettled(tenantId);
            payments.addRefundedAmount(tenantId, refund.getTransactionId(), refund.getAmount());
            NailPaymentTransaction txn = payments.findTransactionByOrder(tenantId, refund.getOrderId());
            boolean full = txn != null && txn.getRefundedAmount() >= txn.getAmount();
            states.apply(tenantId, refund.getOrderId(),
                new NailOrderStateService.Expect("CONFIRMED", "REFUNDING", null, null),
                full ? new NailOrderStateService.Change("CLOSED", "REFUNDED", null, null, null, false)
                    : NailOrderStateService.Change.payment("PART_REFUNDED"),
                "REFUND_SETTLE", refund.getRefundNo() + ":SETTLE", refund.getReason(),
                NailOrderStateService.OPERATOR_SYSTEM, refund.getOperatorId(),
                List.of(new NailOrderStateService.OutboxEvent("REFUND_SUCCEEDED",
                    String.valueOf(refund.getOrderId()),
                    Map.of("orderId", refund.getOrderId(), "refundId", refund.getId(),
                        "amount", refund.getAmount()))));
            refunds.insertTransition(refundTransition(tenantId, refund, "APPLYING", "SUCCESS", "SETTLE",
                refund.getRefundNo() + ":SETTLE", NailOrderStateService.OPERATOR_SYSTEM,
                refund.getOperatorId(), null));
            return refundView(refunds.findById(tenantId, refund.getId()), false);
        });
        RefundSettlementListener listener = settlementListeners.getIfAvailable();
        if (listener != null) {
            try {
                listener.onRefundSettled(tenantId, requireRefundRow(tenantId, refund.getId()));
            } catch (RuntimeException closureFailure) {
                log.error("Refund settled but after-sale closure failed, tenantId={}, refundNo={}; "
                    + "manual resolution required", tenantId, refund.getRefundNo(), closureFailure);
            }
        }
        return view;
    }

    /**
     * FAIL transaction: persist the definitive failure (history for auditors), revert the order
     * payment state via REFUND_CANCEL and audit the flip. The revert target follows the actual
     * ledger: no money ever returned → PAID, partial history → PART_REFUNDED. A 0-row markFailed
     * CAS means another worker already converged this row and nothing else may run.
     */
    public void failRefund(String tenantId, NailRefundOrder refund, String detail) {
        tx.executeWithoutResult(status -> {
            if (refunds.markFailed(tenantId, refund.getId()) == 0) {
                return;
            }
            paymentMetrics.refundFailed(tenantId);
            paymentMetrics.refundReverted(tenantId);
            NailPaymentTransaction txn = payments.findTransactionByOrder(tenantId, refund.getOrderId());
            String revert = txn != null && txn.getRefundedAmount() != null && txn.getRefundedAmount() > 0
                ? "PART_REFUNDED" : "PAID";
            states.apply(tenantId, refund.getOrderId(),
                new NailOrderStateService.Expect("CONFIRMED", "REFUNDING", null, null),
                NailOrderStateService.Change.payment(revert),
                "REFUND_CANCEL", refund.getRefundNo() + ":CANCEL", detail,
                NailOrderStateService.OPERATOR_SYSTEM, refund.getOperatorId(), List.of());
            refunds.insertTransition(refundTransition(tenantId, refund, "APPLYING", "FAILED", "FAIL",
                refund.getRefundNo() + ":CANCEL", NailOrderStateService.OPERATOR_SYSTEM,
                refund.getOperatorId(), detail));
        });
    }

    /**
     * Replay/stale-row convergence for an APPLYING refund: query-first disambiguation, resubmit
     * only on NOT_FOUND (the channel never accepted it), defer on PROCESSING, settle on SUCCESS.
     * Never records a failure for an unknown outcome.
     */
    public RefundView recoverRefund(String tenantId, NailRefundOrder refund) {
        NailOrder order = states.require(tenantId, refund.getOrderId());
        if (!"REFUNDING".equals(order.getPaymentStatus())) {
            // Already converged elsewhere; report the row as it stands.
            return refundView(requireRefundRow(tenantId, refund.getId()), true);
        }
        NailPaymentTransaction txn = payments.findTransactionByOrder(tenantId, refund.getOrderId());
        if (txn == null) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_STATE_INVALID);
        }
        PaymentProvider channel = providers.require(txn.getProvider());
        PaymentProvider.RefundQueryResult query;
        try {
            query = channel.queryRefund(new PaymentProvider.QueryRefundCommand(tenantId,
                refund.getRefundNo(), refund.getAmount()));
        } catch (RuntimeException failure) {
            scheduleRetry(tenantId, refund.getId(), nextAttempt(refund));
            throw new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
        }
        if (query == null || query.state() == null || query.state().isBlank()) {
            scheduleRetry(tenantId, refund.getId(), nextAttempt(refund));
            throw new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
        }
        switch (query.state()) {
            case "SUCCESS" -> {
                return settleRefund(tenantId, refund, query.providerRefundId());
            }
            case "FAILED" -> {
                failRefund(tenantId, refund, "渠道查询明确失败");
                throw new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
            }
            case "NOT_FOUND" -> {
                // The channel has no record of this refundNo: safe to (re)submit, WeChat refund
                // idempotency on outRefundNo makes a duplicate submission harmless.
                //
                // Known race (documented, accepted): a same-requestId replay arriving while the
                // original submission's network call is still in flight can also observe
                // NOT_FOUND and submit in parallel. outRefundNo idempotency still prevents a
                // double refund; the settle CAS arbitrates who writes the refund id, so at most
                // one SETTLE transition and one amount increment ever land — the audit trail may
                // simply show two submissions for one refundNo. Operators do not retry refunds
                // mid-flight in practice, so this window is theoretical.
                try {
                    PaymentProvider.RefundResult result = submitRefund(tenantId, refund);
                    if (!result.success()) {
                        failRefund(tenantId, refund, "渠道拒绝退款");
                        throw new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
                    }
                    return settleRefund(tenantId, refund, result.providerRefundId());
                } catch (NailBusinessException failure) {
                    scheduleRetry(tenantId, refund.getId(), nextAttempt(refund));
                    throw failure;
                }
            }
            default -> {
                // PROCESSING: funds are committed asynchronously; defer to the next run.
                scheduleRetry(tenantId, refund.getId(), nextAttempt(refund));
                return refundView(requireRefundRow(tenantId, refund.getId()), true);
            }
        }
    }

    /**
     * Recovery sweep over durable APPLYING refunds (crash window / unknown outcomes), bounded by
     * the attempt budget: rows that exhaust it fail terminally so the exception is visible to
     * humans instead of looping forever. Cross-tenant with TenantHelper.dynamic, per-row failures
     * logged and retried on the next run — mirrors sweepUnsettledPayments.
     */
    public int sweepStuckRefunds(int limit) {
        paymentMetrics.refundSweepRun();
        List<NailRefundOrder> rows = refunds.findRecovering(Math.max(1, Math.min(limit, 200)));
        AtomicInteger settled = new AtomicInteger();
        for (NailRefundOrder row : rows) {
            try {
                TenantHelper.dynamic(row.getTenantId(), () -> {
                    int attempts = row.getAttemptCount() == null ? 0 : row.getAttemptCount();
                    if (attempts >= paymentProperties.getRefundMaxAttempts()) {
                        log.error("Refund exhausted recovery attempts, tenantId={}, refundId={}, refundNo={}",
                            row.getTenantId(), row.getId(), row.getRefundNo());
                        failRefund(row.getTenantId(), row, "重试次数超限，转人工核查");
                        return;
                    }
                    if ("SUCCESS".equals(recoverRefund(row.getTenantId(), row).status())) {
                        settled.incrementAndGet();
                        paymentMetrics.refundRecovered(row.getTenantId());
                    }
                });
            } catch (RuntimeException failure) {
                log.warn("Refund recovery failed, tenantId={}, refundId={}", row.getTenantId(), row.getId(), failure);
            }
        }
        return settled.get();
    }

    /** Replay convergence: terminal rows answer as-is; APPLYING rows go through query-first recovery. */
    private RefundView convergeRefund(String tenantId, NailRefundOrder refund) {
        if ("SUCCESS".equals(refund.getStatus()) || "FAILED".equals(refund.getStatus())) {
            return refundView(refund, true);
        }
        return recoverRefund(tenantId, refund);
    }

    /** Admin audit view: refunds of one order (newest first), or the tenant-wide recent feed. */
    public List<RefundView> listRefunds(String tenantId, Long orderId, int limit) {
        int capped = Math.max(1, Math.min(limit, 100));
        List<NailRefundOrder> rows = orderId == null
            ? refunds.listRecent(tenantId, capped)
            : refunds.listByOrder(tenantId, orderId, capped);
        return rows.stream().map(row -> refundView(row, false)).toList();
    }

    /** Admin audit view: settled payment facts of one order (newest first), or the tenant-wide recent feed. */
    public List<TransactionView> listTransactions(String tenantId, Long orderId, int limit) {
        int capped = Math.max(1, Math.min(limit, 100));
        return payments.listTransactions(tenantId, orderId, capped).stream()
            .map(row -> new TransactionView(row.getId(), row.getOrderId(), row.getPaymentOrderId(),
                row.getProvider(), row.getProviderTxnId(), row.getAmount(), row.getRefundedAmount(),
                row.getStatus(), row.getPaidTime()))
            .toList();
    }

    private NailRefundOrder requireRefundRow(String tenantId, Long refundId) {
        NailRefundOrder row = refunds.findById(tenantId, refundId);
        if (row == null) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_REFUND_NOT_FOUND);
        }
        return row;
    }

    private RefundView refundView(NailRefundOrder refund, boolean replayed) {
        return new RefundView(refund.getId(), refund.getRefundNo(), refund.getAmount(), refund.getStatus(),
            refund.getSettledTime(), replayed);
    }

    private NailRefundTransition refundTransition(String tenantId, NailRefundOrder refund, String fromStatus,
        String toStatus, String operation, String requestId, String operatorType, Long operatorId, String detail) {
        NailRefundTransition transition = new NailRefundTransition();
        transition.setId(IdWorker.getId());
        transition.setTenantId(tenantId);
        transition.setRefundId(refund.getId());
        transition.setFromStatus(fromStatus);
        transition.setToStatus(toStatus);
        transition.setOperation(operation);
        transition.setRequestId(requestId);
        transition.setOperatorType(operatorType);
        transition.setOperatorId(operatorId);
        transition.setDetail(detail);
        return transition;
    }

    private void scheduleRetry(String tenantId, Long refundId, int attempt) {
        refunds.markRetry(tenantId, refundId, attempt, new Date(System.currentTimeMillis() + backoffMillis(attempt)));
    }

    private int nextAttempt(NailRefundOrder refund) {
        return (refund.getAttemptCount() == null ? 0 : refund.getAttemptCount()) + 1;
    }

    /** Exponential backoff off refundBackoffBaseSeconds, shifted per attempt and capped at 1h. */
    private long backoffMillis(int attempt) {
        long base = Math.max(1, paymentProperties.getRefundBackoffBaseSeconds());
        long seconds = base << Math.min(Math.max(attempt, 0), 5);
        return Math.min(3600L, seconds) * 1000L;
    }

    /** Compares locally settled transactions against the provider bill input; no external call in P0. */
    public NailReconciliationRecord generateRecord(String tenantId, String providerName, LocalDate bizDate,
        Long actualCents) {
        // 业务日换算为瞬时边界（应用时区）再查询：paid_time 按数据库服务器时区落库，
        // 用 DATE 字面量直接比较会在应用与数据库跨时区/跨日时漏统计当天已结交易
        long expected = payments.sumTransactionAmount(tenantId, dayBoundary(bizDate, 0),
            dayBoundary(bizDate, 1));
        long actual = actualCents == null ? 0L : actualCents;
        long diff = actual - expected;
        NailReconciliationRecord record = new NailReconciliationRecord();
        record.setId(IdWorker.getId());
        record.setTenantId(tenantId);
        record.setBizDate(bizDate);
        record.setProvider(providerName);
        record.setExpectedAmount(expected);
        record.setActualAmount(actual);
        record.setDiffAmount(diff);
        record.setStatus(diff == 0 ? "OK" : "DIFF");
        record.setDetail(diff == 0 ? null : writeJson(Map.of("expected", expected, "actual", actual)));
        NailReconciliationRecord existing = refunds.findReconciliation(tenantId, bizDate, record.getProvider());
        if (existing == null) {
            try {
                refunds.insertReconciliation(record);
            } catch (DuplicateKeyException raced) {
                refunds.updateReconciliation(record);
            }
        } else {
            record.setId(existing.getId());
            refunds.updateReconciliation(record);
        }
        return refunds.findReconciliation(tenantId, bizDate, record.getProvider());
    }

    public List<NailReconciliationRecord> reconciliations(String tenantId, LocalDate bizDate) {
        return refunds.listReconciliations(tenantId, bizDate);
    }

    /** 业务日的瞬时边界（应用时区）：JDBC 落库会把 Date 换算成数据库服务器时区，口径与 paid_time 一致。 */
    private static Date dayBoundary(LocalDate bizDate, int plusDays) {
        return Date.from(bizDate.plusDays(plusDays).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /** Idempotent prepay then hand back the provider's cashier invocation parameters (小程序拉起收银台). */
    public CashierView cashier(String tenantId, Long consumerId, Long orderId, String requestId) {
        PrepayView prepay = prepay(tenantId, consumerId, orderId, requestId);
        // Resolve the channel from the persisted payment order: between prepay and cashier the
        // activeProvider may have been switched, and legacy rows keep their original channel.
        NailPaymentOrder payment = payments.findLatestOrder(tenantId, orderId);
        String providerName = payment != null && payment.getProvider() != null
            ? payment.getProvider()
            : paymentProperties.getActiveProvider();
        return new CashierView(orderId, prepay.paymentOrderId(), prepay.amount(), prepay.currency(),
            prepay.prepayToken(), providers.require(providerName).cashierParams(tenantId, prepay.prepayToken()));
    }

    public PaymentStatusView paymentStatus(String tenantId, Long consumerId, Long orderId) {
        NailOrder order = states.require(tenantId, orderId);
        if (!order.getConsumerId().equals(consumerId)) {
            throw new NailBusinessException(NailErrorCode.TRADE_ORDER_NOT_FOUND);
        }
        NailPaymentOrder payment = payments.findLatestOrder(tenantId, orderId);
        return new PaymentStatusView(orderId, order.getOrderStatus(), order.getPaymentStatus(),
            payment == null ? null : payment.getStatus(), payment == null ? null : payment.getAmount(),
            payment == null ? null : payment.getPrepayToken(), payment == null ? null : payment.getPaidTime());
    }

    private PrepayView prepayView(NailPaymentOrder payment) {
        return new PrepayView(payment.getId(), payment.getPrepayToken(), payment.getAmount(),
            payment.getCurrency(), payment.getExpireTime());
    }

    /**
     * 本地联调专用：以消费者身份模拟"渠道已收款"的回调，让 H5 能走完下单→支付成功。
     *
     * <p>双重门控，任一条不满足一律拒绝：{@code nail.payment.mock-checkout-enabled=true}
     * 且当前 activeProvider 必须是 MOCK（生产用 WECHAT，天然不满足）。实现上不伪造本地状态，
     * 而是先做一次幂等预支付（真实回调也只会发生在已有支付单之后），再走与真实回调完全相同的
     * {@link #handleNotification} 入口，因此签名校验、金额校验、幂等与账本记录都和线上一致。
     * notifyId 由订单号派生，重复点击只是重放同一条通知。</p>
     */
    public PaymentStatusView mockCheckoutPaid(String tenantId, Long consumerId, Long orderId) {
        if (!paymentProperties.isMockCheckoutEnabled() || !"MOCK".equals(paymentProperties.getActiveProvider())) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
        }
        NailOrder order = states.require(tenantId, orderId);
        if (!order.getConsumerId().equals(consumerId)) {
            throw new NailBusinessException(NailErrorCode.TRADE_ORDER_NOT_FOUND);
        }
        if (alreadyPaid(tenantId, orderId)) {
            return paymentStatus(tenantId, consumerId, orderId);
        }
        prepay(tenantId, consumerId, orderId, "dev-mock-checkout-" + orderId);
        PaymentProvider channel = providers.require("MOCK");
        String notifyId = "dev-consumer-checkout-" + order.getOrderNo();
        String payload = writeJson(Map.of(
            "orderNo", order.getOrderNo(),
            "amountCents", order.getTotalAmount(),
            "notifyId", notifyId,
            "success", true));
        handleNotification(tenantId, channel,
            new PaymentProvider.ProviderNotification(payload, Map.of("x-mock-signature", paymentProperties.getMockSecret())),
            notifyId);
        return paymentStatus(tenantId, consumerId, orderId);
    }

    private NailPaymentTransaction transactionRow(String tenantId, NailPaymentOrder paymentOrder, Long orderId,
        String providerName, String providerTxnId, Long amountCents, String notifyId, Date paidTime) {
        NailPaymentTransaction transaction = new NailPaymentTransaction();
        transaction.setId(IdWorker.getId());
        transaction.setTenantId(tenantId);
        transaction.setPaymentOrderId(paymentOrder.getId());
        transaction.setOrderId(orderId);
        transaction.setProvider(providerName);
        transaction.setProviderTxnId(providerTxnId);
        transaction.setAmount(amountCents);
        transaction.setRefundedAmount(0L);
        transaction.setStatus("SUCCESS");
        transaction.setNotifyId(notifyId);
        transaction.setPaidTime(paidTime);
        return transaction;
    }

    /** Ledger writes for failure outcomes must survive the following exception, hence their own transaction. */
    private void recordNotification(String tenantId, String providerName, String kind, String notifyId,
        String rawPayload, String outcome, boolean signatureValid) {
        tx.executeWithoutResult(status -> {
            NailPaymentNotification existing = payments.findNotification(tenantId, providerName, kind, notifyId);
            if (existing == null) {
                NailPaymentNotification row = new NailPaymentNotification();
                row.setId(IdWorker.getId());
                row.setTenantId(tenantId);
                row.setProvider(providerName);
                row.setNotifyId(notifyId);
                row.setKind(kind);
                row.setPayload(rawPayload);
                row.setOutcome(outcome);
                row.setSignatureValid(signatureValid);
                try {
                    payments.insertNotification(row);
                } catch (DuplicateKeyException raced) {
                    // Another worker ledgered the same callback first; leave its outcome untouched.
                }
            } else if (!"PROCESSED".equals(existing.getOutcome()) && !outcome.equals(existing.getOutcome())) {
                payments.updateNotificationOutcome(tenantId, existing.getId(), outcome);
            }
        });
    }

    private boolean alreadyPaid(String tenantId, Long orderId) {
        NailPaymentOrder payment = payments.findLatestOrder(tenantId, orderId);
        return payment != null && "PAID".equals(payment.getStatus());
    }

    private PaymentProvider.ProviderEvent parseQuietly(PaymentProvider paymentProvider,
        PaymentProvider.ProviderNotification notification) {
        try {
            return paymentProvider.parseNotification(notification);
        } catch (RuntimeException malformed) {
            return null;
        }
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot serialize payment JSON", e);
        }
    }
}
