package org.ruoyi.nail.payment.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wechat.pay.java.core.notification.NotificationParser;
import com.wechat.pay.java.core.notification.RequestParam;
import com.wechat.pay.java.service.payments.jsapi.JsapiServiceExtension;
import com.wechat.pay.java.service.payments.jsapi.model.Amount;
import com.wechat.pay.java.service.payments.jsapi.model.Payer;
import com.wechat.pay.java.service.payments.jsapi.model.PrepayRequest;
import com.wechat.pay.java.service.payments.jsapi.model.PrepayWithRequestPaymentResponse;
import com.wechat.pay.java.service.payments.jsapi.model.QueryOrderByOutTradeNoRequest;
import com.wechat.pay.java.service.payments.model.Transaction;
import com.wechat.pay.java.service.payments.model.TransactionAmount;
import com.wechat.pay.java.service.refund.RefundService;
import com.wechat.pay.java.service.refund.model.CreateRequest;
import com.wechat.pay.java.service.refund.model.Refund;
import com.wechat.pay.java.service.refund.model.RefundNotification;
import com.wechat.pay.java.service.refund.model.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.ruoyi.nail.payment.config.WechatPayProperties;
import org.ruoyi.nail.payment.service.PaymentPayerResolver;
import org.ruoyi.nail.payment.service.PaymentProvider;
import org.ruoyi.nail.payment.service.WechatPaymentProvider;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.beans.factory.ObjectProvider;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies the WeChat channel glue with mocked SDK services: request mapping, payer resolution,
 * route selection, cashier signing (real crypto over a generated keypair) and callback envelope
 * parsing. The SDK's own certificate handling is exercised only against the live channel.
 */
@Tag("dev")
class WechatPaymentProviderTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private WechatPayProperties properties;
    private KeyPair merchantKeys;
    private NotificationParser parser;
    private JsapiServiceExtension jsapi;
    private RefundService refunds;
    private WechatPaymentProvider provider;
    private WechatPaymentProvider.SdkBundle bundle;

    @BeforeEach
    void setUp() throws Exception {
        merchantKeys = KeyPairGenerator.getInstance("RSA").genKeyPair();
        properties = new WechatPayProperties();
        properties.setEnabled(true);
        properties.getRoutes().put("main", route("tenant-a"));
        properties.getRoutes().put("other", route("tenant-b"));
        parser = mock(NotificationParser.class);
        jsapi = mock(JsapiServiceExtension.class);
        refunds = mock(RefundService.class);
        bundle = new WechatPaymentProvider.SdkBundle(merchantKeys.getPrivate(), parser, jsapi, refunds);
        provider = new WechatPaymentProvider(properties, payerProvider((consumerId, appId) -> "oX-openid-1"),
            JSON, anyRoute -> bundle);
    }

    @Test
    void createPrepayMapsRequestAndRequiresOpenid() throws Exception {
        PrepayWithRequestPaymentResponse response = new PrepayWithRequestPaymentResponse();
        response.setPackageVal("prepay_id=wx20260915");
        when(jsapi.prepayWithRequestPayment(any())).thenReturn(response);

        PaymentProvider.PrepayResult result = provider.createPrepay(new PaymentProvider.PrepayCommand(
            "tenant-a", 9001L, "NO-2026-0001", 19900L, "穿戴甲定制"));

        assertEquals("prepay_id=wx20260915", result.prepayToken());
        ArgumentCaptor<PrepayRequest> captor = ArgumentCaptor.forClass(PrepayRequest.class);
        verify(jsapi).prepayWithRequestPayment(captor.capture());
        PrepayRequest sent = captor.getValue();
        assertEquals("wxa111", sent.getAppid());
        assertEquals("1900000001", sent.getMchid());
        assertEquals("NO-2026-0001", sent.getOutTradeNo());
        assertEquals("https://cb.example/notify", sent.getNotifyUrl());
        assertEquals(19900, sent.getAmount().getTotal());
        assertEquals("oX-openid-1", sent.getPayer().getOpenid());
    }

    @Test
    void createPrepayWithoutPayerIsRejectedBeforeChannelCall() {
        WechatPaymentProvider anonymous = new WechatPaymentProvider(properties,
            payerProvider((consumerId, appId) -> null), JSON, anyRoute -> bundle);
        NailBusinessException denied = assertThrows(NailBusinessException.class,
            () -> anonymous.createPrepay(new PaymentProvider.PrepayCommand(
                "tenant-a", 9001L, "NO-2026-0002", 19900L, "穿戴甲定制")));
        assertEquals(NailErrorCode.PAYMENT_PAYER_MISSING, denied.getErrorCode());
    }

    @Test
    void createPrepayWithoutTenantRouteFailsFast() {
        NailBusinessException denied = assertThrows(NailBusinessException.class,
            () -> provider.createPrepay(new PaymentProvider.PrepayCommand(
                "tenant-x", 9001L, "NO-2026-0003", 19900L, "穿戴甲定制")));
        assertEquals(NailErrorCode.PAYMENT_ROUTE_INVALID, denied.getErrorCode());
    }

    @Test
    void refundAcceptsProcessingAndRejectsAbnormal() {
        Refund processing = new Refund();
        processing.setStatus(Status.PROCESSING);
        processing.setRefundId("re-123");
        when(refunds.create(any())).thenReturn(processing);
        PaymentProvider.RefundResult accepted = provider.refund(new PaymentProvider.RefundCommand(
            "tenant-a", "NO-2026-0001", "txn-1", "RF1", 5000L, 19900L, "部分退款"));
        assertTrue(accepted.success());
        assertEquals("re-123", accepted.providerRefundId());

        Refund abnormal = new Refund();
        abnormal.setStatus(Status.ABNORMAL);
        when(refunds.create(any())).thenReturn(abnormal);
        PaymentProvider.RefundResult rejected = provider.refund(new PaymentProvider.RefundCommand(
            "tenant-a", "NO-2026-0001", "txn-1", "RF2", 5000L, 19900L, "部分退款"));
        assertFalse(rejected.success());

        ArgumentCaptor<CreateRequest> captor = ArgumentCaptor.forClass(CreateRequest.class);
        verify(refunds, org.mockito.Mockito.times(2)).create(captor.capture());
        assertEquals("RF1", captor.getAllValues().get(0).getOutRefundNo());
        assertEquals(5000L, captor.getAllValues().get(0).getAmount().getRefund());
        assertEquals(19900L, captor.getAllValues().get(0).getAmount().getTotal());
    }

    @Test
    void queryOrderMapsChannelStates() {
        Transaction paid = new Transaction();
        paid.setTradeState(Transaction.TradeStateEnum.SUCCESS);
        paid.setTransactionId("wx-txn-1");
        TransactionAmount amount = new TransactionAmount();
        amount.setTotal(19900);
        amount.setPayerTotal(19900);
        paid.setAmount(amount);
        when(jsapi.queryOrderByOutTradeNo(any())).thenReturn(paid);
        PaymentProvider.QueryResult paidResult = provider.queryOrder(
            new PaymentProvider.QueryCommand("tenant-a", "NO-2026-0001", 19900L));
        assertEquals("PAID", paidResult.state());
        assertEquals("wx-txn-1", paidResult.providerTxnId());
        assertEquals(19900L, paidResult.amountCents());

        Transaction notPaid = new Transaction();
        notPaid.setTradeState(Transaction.TradeStateEnum.NOTPAY);
        when(jsapi.queryOrderByOutTradeNo(any())).thenReturn(notPaid);
        assertEquals("NOT_PAID", provider.queryOrder(
            new PaymentProvider.QueryCommand("tenant-a", "NO-2026-0001", 19900L)).state());

        Transaction closed = new Transaction();
        closed.setTradeState(Transaction.TradeStateEnum.CLOSED);
        when(jsapi.queryOrderByOutTradeNo(any())).thenReturn(closed);
        assertEquals("CLOSED", provider.queryOrder(
            new PaymentProvider.QueryCommand("tenant-a", "NO-2026-0001", 19900L)).state());
    }

    @Test
    void paymentCallbackParsesAndVerifies() throws Exception {
        Transaction transaction = new Transaction();
        transaction.setTradeState(Transaction.TradeStateEnum.SUCCESS);
        transaction.setOutTradeNo("NO-2026-0001");
        transaction.setTransactionId("wx-txn-9");
        TransactionAmount amount = new TransactionAmount();
        amount.setTotal(19900);
        amount.setPayerTotal(19800);
        transaction.setAmount(amount);
        when(parser.parse(any(RequestParam.class), eq(Transaction.class))).thenReturn(transaction);

        PaymentProvider.ProviderNotification notification = new PaymentProvider.ProviderNotification(
            JSON.writeValueAsString(Map.of("id", "EV-1", "event_type", "TRANSACTION.SUCCESS")),
            Map.of(WechatPaymentProvider.ROUTE_HEADER, "main", "wechatpay-serial", "S", "wechatpay-nonce", "n",
                "wechatpay-signature", "sig", "wechatpay-timestamp", "123"));
        assertTrue(provider.verifyNotification(notification));
        PaymentProvider.ProviderEvent event = provider.parseNotification(notification);
        assertEquals("EV-1", event.notifyId());
        assertEquals("PAYMENT", event.kind());
        assertEquals("NO-2026-0001", event.orderNo());
        // The buyer's actual payment (after discounts) is the authoritative amount.
        assertEquals(19800L, event.amountCents());
        assertEquals("wx-txn-9", event.providerTxnId());
        assertTrue(event.success());
    }

    @Test
    void refundCallbackSucceedsOnlyForRefundSuccess() throws Exception {
        RefundNotification refund = new RefundNotification();
        refund.setOutTradeNo("NO-2026-0002");
        refund.setRefundId("re-9");
        com.wechat.pay.java.service.refund.model.Amount refundAmount =
            new com.wechat.pay.java.service.refund.model.Amount();
        refundAmount.setRefund(5000L);
        refund.setAmount(refundAmount);
        when(parser.parse(any(RequestParam.class), eq(RefundNotification.class))).thenReturn(refund);

        PaymentProvider.ProviderNotification notification = new PaymentProvider.ProviderNotification(
            JSON.writeValueAsString(Map.of("id", "EV-2", "event_type", "REFUND.SUCCESS")),
            Map.of(WechatPaymentProvider.ROUTE_HEADER, "main"));
        PaymentProvider.ProviderEvent event = provider.parseNotification(notification);
        assertEquals("REFUND", event.kind());
        assertEquals("NO-2026-0002", event.orderNo());
        assertEquals(5000L, event.amountCents());
        assertTrue(event.success());

        PaymentProvider.ProviderNotification abnormal = new PaymentProvider.ProviderNotification(
            JSON.writeValueAsString(Map.of("id", "EV-3", "event_type", "REFUND.ABNORMAL")),
            Map.of(WechatPaymentProvider.ROUTE_HEADER, "main"));
        assertFalse(provider.parseNotification(abnormal).success());
    }

    @Test
    void tamperedOrUnroutableCallbacksAreRejected() throws Exception {
        when(parser.parse(any(RequestParam.class), eq(Transaction.class)))
            .thenThrow(new IllegalStateException("signature mismatch"));
        String envelope = JSON.writeValueAsString(Map.of("id", "EV-4", "event_type", "TRANSACTION.SUCCESS"));
        // Any parser failure (bad signature, undecryptable payload) must reject the callback.
        assertFalse(provider.verifyNotification(new PaymentProvider.ProviderNotification(envelope,
            Map.of(WechatPaymentProvider.ROUTE_HEADER, "main"))));
        // Missing internal route header: nothing to verify against.
        assertFalse(provider.verifyNotification(new PaymentProvider.ProviderNotification(envelope, Map.of())));
        assertNull(provider.parseNotification(new PaymentProvider.ProviderNotification(envelope,
            Map.of(WechatPaymentProvider.ROUTE_HEADER, "unknown"))));
    }

    @Test
    void cashierParamsCarryVerifiableSignature() throws Exception {
        Map<String, Object> params = provider.cashierParams("tenant-a", "prepay_id=wx20260915");
        assertEquals("prepay_id=wx20260915", params.get("package"));
        assertEquals("RSA", params.get("signType"));
        String message = "wxa111\n" + params.get("timeStamp") + "\n" + params.get("nonceStr") + "\n"
            + params.get("package") + "\n";
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(merchantKeys.getPublic());
        verifier.update(message.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(verifier.verify(Base64.getDecoder().decode((String) params.get("paySign"))));
    }

    private WechatPayProperties.Route route(String tenantId) {
        WechatPayProperties.Route route = new WechatPayProperties.Route();
        route.setTenantId(tenantId);
        route.setMchId("1900000001");
        route.setMerchantSerialNo("SERIAL-1");
        route.setPrivateKey(pem(merchantKeys.getPrivate()));
        route.setApiV3Key("0123456789abcdef0123456789abcdef");
        route.setAppId("wxa111");
        route.setNotifyUrl("https://cb.example/notify");
        return route;
    }

    @SuppressWarnings("unchecked")
    private ObjectProvider<PaymentPayerResolver> payerProvider(PaymentPayerResolver resolver) {
        ObjectProvider<PaymentPayerResolver> objectProvider = mock(ObjectProvider.class);
        when(objectProvider.getIfAvailable()).thenReturn(resolver);
        return objectProvider;
    }

    private static String pem(java.security.PrivateKey key) {
        String base64 = Base64.getMimeEncoder(64, "\n".getBytes())
            .encodeToString(key.getEncoded());
        return "-----BEGIN PRIVATE KEY-----\n" + base64 + "\n-----END PRIVATE KEY-----\n";
    }
}
