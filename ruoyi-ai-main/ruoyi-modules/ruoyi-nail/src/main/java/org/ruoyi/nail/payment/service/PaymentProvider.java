package org.ruoyi.nail.payment.service;

import java.time.LocalDate;
import java.util.Map;

/**
 * Provider seam for payment channels. P0 ships the deterministic MOCK provider; a WECHAT
 * implementation plugs in by implementing this interface and registering it as a bean. All
 * providers are resolved through {@link PaymentProviderRouter}; never inject this interface
 * by type once more than one provider bean exists.
 */
public interface PaymentProvider {

    /** Provider identifier stored on payment rows, e.g. MOCK / WECHAT. */
    String provider();

    PrepayResult createPrepay(PrepayCommand command);

    /**
     * Signature check seam; implementations decide the verification scheme (platform certs,
     * shared secrets, ...). The raw payload is passed verbatim together with the (lowercased)
     * request headers so cert-based schemes can read their signature/timestamp/nonce headers.
     */
    boolean verifyNotification(ProviderNotification notification);

    /** Parses a verified callback; returns null when the payload is unreadable. */
    ProviderEvent parseNotification(ProviderNotification notification);

    RefundResult refund(RefundCommand command);

    /**
     * Active refund-side status query ("退款查单"), used by the recovery scheduler to disambiguate
     * a refund whose submission outcome is unknown (transport failure / crash window). Channels
     * without a refund-query API (the MOCK provider still tracks its own submissions) must return
     * {@code NOT_FOUND} when the refundNo is unknown. Never mutates local state.
     */
    RefundQueryResult queryRefund(QueryRefundCommand command);

    /**
     * Active provider-side status query ("主动查单"). Used by the admin endpoint and the
     * reconciliation sweep to recover payments whose callback was lost. Never advances local state
     * on its own; the caller settles only on a PAID result.
     */
    QueryResult queryOrder(QueryCommand command);

    /**
     * Provider bill for a business day, used by the automated reconciliation loop. The provider
     * name is passed explicitly so callers reconcile the candidate scope's provider rather than a
     * global bean's name. Returns null when the channel cannot supply bills (the MOCK provider has
     * no bill feed); then no record is auto-generated and the daily reconciliation stays manual.
     */
    DailyBill queryDailyBill(String tenantId, String provider, LocalDate bizDate);

    /**
     * Callback intake envelope: raw payload plus lowercased request headers. Routed channels put
     * their internal routing key in an {@code x-nail-route-key} header so stateless implementations
     * can resolve credentials without extra context.
     */
    record ProviderNotification(String rawPayload, Map<String, String> headers) {}

    record PrepayCommand(String tenantId, Long consumerId, String orderNo, long amountCents,
        String description) {}

    record PrepayResult(String prepayToken) {}

    /** kind is PAYMENT or REFUND; orderNo locates the merchant order for PAYMENT callbacks. */
    record ProviderEvent(String notifyId, String kind, String orderNo, Long amountCents,
        String providerTxnId, boolean success) {}

    /**
     * refundCents is the amount to return, totalCents the original transaction amount (both in
     * cents); channels that require the original order/transaction reference take them from
     * orderNo / providerTxnId.
     */
    record RefundCommand(String tenantId, String orderNo, String providerTxnId, String refundNo,
        long refundCents, long totalCents, String reason) {}

    record RefundResult(boolean success, String providerRefundId) {}

    record QueryRefundCommand(String tenantId, String refundNo, long refundCents) {}

    /**
     * state is SUCCESS / PROCESSING / NOT_FOUND / FAILED; refundCents is the provider-confirmed
     * refund amount when the channel reports it (SUCCESS only), null otherwise.
     */
    record RefundQueryResult(String providerRefundId, String state, Long refundCents) {}

    record QueryCommand(String tenantId, String orderNo, long amountCents) {}

    /** state is PAID / NOT_PAID / CLOSED; amountCents is authoritative only on PAID. */
    record QueryResult(String providerTxnId, String state, Long amountCents) {}

    record DailyBill(long totalCents) {}

    /**
     * Cashier invocation parameters for consumer frontends, following the WeChat mini-program
     * wx.requestPayment contract (timeStamp/nonceStr/package/signType/paySign). tenantId selects
     * the merchant credentials when a channel hosts several merchants. Return an empty map when
     * the channel offers no direct cashier invocation (the MOCK provider); consumers then rely on
     * status polling instead.
     */
    default Map<String, Object> cashierParams(String tenantId, String prepayToken) {
        return Map.of();
    }
}
