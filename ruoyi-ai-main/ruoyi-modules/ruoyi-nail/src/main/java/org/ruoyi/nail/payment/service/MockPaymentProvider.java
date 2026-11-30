package org.ruoyi.nail.payment.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.ruoyi.nail.payment.config.PaymentProperties;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Deterministic dev/mock channel: prepay tokens and transaction ids derive from the order number,
 * callback signatures are the shared mock secret and refunds succeed immediately unless a dev
 * failure seam is armed.
 *
 * <p>Active query semantics: the mock keeps an in-memory set of order numbers that finished paying
 * on the provider side. {@link #markPaid(String)} simulates that (dev QA replay of a lost
 * callback); {@link #queryOrder(QueryCommand)} then reports PAID exactly for those orders and
 * NOT_PAID otherwise. Submitted refunds are tracked so {@link #queryRefund(QueryRefundCommand)}
 * answers exactly like a real channel. All state is process-local with amortized idle eviction —
 * a dev affordance, never a source of truth.
 */
public class MockPaymentProvider implements PaymentProvider {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final long ENTRY_TTL_MILLIS = 30 * 60 * 1000L;
    private static final int EVICTION_THRESHOLD = 1000;

    private final PaymentProperties properties;
    private final Map<String, Long> paidOrderNos = new ConcurrentHashMap<>();
    private final Map<String, MockRefund> submittedRefunds = new ConcurrentHashMap<>();
    /** Remaining N refund() calls that answer a definitive channel rejection (success=false). */
    private final AtomicInteger definitiveFailuresRemaining = new AtomicInteger();
    /** When armed, refund() throws as if the channel were unreachable (unknown outcome). */
    private final AtomicBoolean transportFailureMode = new AtomicBoolean();

    public MockPaymentProvider(PaymentProperties properties) {
        this.properties = properties;
    }

    /** Dev/test seam: the next {@code times} refund submissions are definitively rejected. */
    public void armDefinitiveFailure(int times) {
        definitiveFailuresRemaining.set(Math.max(0, times));
    }

    /** Dev/test seam: while armed, refund submissions fail with unknown outcome (transport). */
    public void armTransportFailure(boolean armed) {
        transportFailureMode.set(armed);
    }

    /** Dev/test seam: rewrite the tracked provider-side state of a submitted refund. */
    public void markRefundState(String refundNo, String state) {
        submittedRefunds.put(refundNo, new MockRefund("MOCKRF-" + refundNo, state));
    }

    @Override
    public String provider() {
        return "MOCK";
    }

    @Override
    public PrepayResult createPrepay(PrepayCommand command) {
        return new PrepayResult("MOCK-" + command.orderNo());
    }

    /** Dev-only scheme: the caller presents the shared mock secret as the x-mock-signature header. */
    @Override
    public boolean verifyNotification(ProviderNotification notification) {
        if (properties.getMockSecret() == null || notification == null || notification.headers() == null) {
            return false;
        }
        return properties.getMockSecret().equals(notification.headers().get("x-mock-signature"));
    }

    @Override
    public ProviderEvent parseNotification(ProviderNotification notification) {
        String rawPayload = notification == null ? null : notification.rawPayload();
        if (rawPayload == null || rawPayload.isBlank()) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(rawPayload);
            if (node == null || !node.isObject()) {
                return null;
            }
            String orderNo = node.path("orderNo").asText("");
            if (orderNo.isBlank()) {
                return null;
            }
            return new ProviderEvent(
                node.path("notifyId").asText(null),
                node.path("kind").asText("PAYMENT"),
                orderNo,
                node.hasNonNull("amountCents") ? node.path("amountCents").asLong() : null,
                node.path("providerTxnId").asText("MOCKTX-" + orderNo),
                node.path("success").asBoolean(true));
        } catch (Exception malformed) {
            return null;
        }
    }

    @Override
    public RefundResult refund(RefundCommand command) {
        if (transportFailureMode.get()) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
        }
        if (definitiveFailuresRemaining.getAndUpdate(remaining -> remaining > 0 ? remaining - 1 : 0) > 0) {
            return new RefundResult(false, null);
        }
        submittedRefunds.put(command.refundNo(), new MockRefund("MOCKRF-" + command.refundNo(), "SUCCESS"));
        return new RefundResult(true, "MOCKRF-" + command.refundNo());
    }

    @Override
    public RefundQueryResult queryRefund(QueryRefundCommand command) {
        MockRefund refund = submittedRefunds.get(command.refundNo());
        if (refund == null) {
            return new RefundQueryResult(null, "NOT_FOUND", null);
        }
        return new RefundQueryResult(refund.providerRefundId(), refund.state(), command.refundCents());
    }

    /** Dev simulation of provider-side payment without delivering the callback (lost-callback replay). */
    public void markPaid(String orderNo) {
        paidOrderNos.put(orderNo, System.currentTimeMillis());
        evictExpired();
    }

    @Override
    public QueryResult queryOrder(QueryCommand command) {
        Long paidAt = paidOrderNos.get(command.orderNo());
        if (paidAt == null) {
            return new QueryResult(null, "NOT_PAID", null);
        }
        return new QueryResult("MOCKTX-" + command.orderNo(), "PAID", command.amountCents());
    }

    /** The mock has no bill feed: automated reconciliation has nothing to compare against. */
    @Override
    public DailyBill queryDailyBill(String tenantId, String provider, LocalDate bizDate) {
        return null;
    }

    /** Amortized eviction of stale dev entries so the map cannot grow without bound. */
    private void evictExpired() {
        if (paidOrderNos.size() < EVICTION_THRESHOLD) {
            return;
        }
        long now = System.currentTimeMillis();
        paidOrderNos.entrySet().removeIf(entry -> now - entry.getValue() > ENTRY_TTL_MILLIS);
    }

    private record MockRefund(String providerRefundId, String state) {
    }
}