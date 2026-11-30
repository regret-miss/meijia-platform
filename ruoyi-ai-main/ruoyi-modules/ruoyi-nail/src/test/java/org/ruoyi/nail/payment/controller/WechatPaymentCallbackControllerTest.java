package org.ruoyi.nail.payment.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.ruoyi.nail.payment.config.WechatPayProperties;
import org.ruoyi.nail.payment.controller.WechatPaymentCallbackController;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Verifies the WeChat callback contract: server-side routing, verbatim intake, v3 ack bodies. */
@Tag("dev")
class WechatPaymentCallbackControllerTest {

    private PaymentService payments;
    private WechatPaymentCallbackController controller;

    @BeforeEach
    void setUp() {
        payments = mock(PaymentService.class);
        PaymentProviderRouter providers = mock(PaymentProviderRouter.class);
        when(providers.require("WECHAT")).thenReturn(mock(PaymentProvider.class));
        WechatPayProperties properties = new WechatPayProperties();
        WechatPayProperties.Route route = new WechatPayProperties.Route();
        route.setTenantId("tenant-a");
        properties.getRoutes().put("main", route);
        controller = new WechatPaymentCallbackController(payments, providers, properties);
    }

    @Test
    void validCallbackIsLedgeredWithRouteContextAndAcked() throws Exception {
        when(payments.handleNotification(eq("tenant-a"), any(PaymentProvider.class),
            any(PaymentProvider.ProviderNotification.class), isNull())).thenReturn("PROCESSED");

        ResponseEntity<String> response = controller.notify("main", "{\"id\":\"EV-1\"}", request());

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().contains("\"code\":\"SUCCESS\""));
        ArgumentCaptor<PaymentProvider.ProviderNotification> captor =
            ArgumentCaptor.forClass(PaymentProvider.ProviderNotification.class);
        org.mockito.Mockito.verify(payments).handleNotification(eq("tenant-a"), any(PaymentProvider.class),
            captor.capture(), isNull());
        assertEquals("{\"id\":\"EV-1\"}", captor.getValue().rawPayload());
        assertEquals("main", captor.getValue().headers().get(WechatPaymentProvider.ROUTE_HEADER));
        assertEquals("123", captor.getValue().headers().get("wechatpay-timestamp"));
        assertEquals("SIG", captor.getValue().headers().get("wechatpay-signature"));
    }

    @Test
    void unknownRouteAnswersUnauthorizedFailWithoutDetail() {
        ResponseEntity<String> response = controller.notify("nope", "{}", request());
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertTrue(response.getBody().contains("\"code\":\"FAIL\""));
    }

    @Test
    void businessRejectionAnswersFailForRetry() {
        when(payments.handleNotification(eq("tenant-a"), any(PaymentProvider.class),
            any(PaymentProvider.ProviderNotification.class), isNull()))
            .thenThrow(new NailBusinessException(NailErrorCode.PAYMENT_AMOUNT_MISMATCH));
        ResponseEntity<String> response = controller.notify("main", "{\"id\":\"EV-2\"}", request());
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertTrue(response.getBody().contains("\"code\":\"FAIL\""));
    }

    @Test
    void unexpectedFailureAlsoAnswersFail() {
        when(payments.handleNotification(eq("tenant-a"), any(PaymentProvider.class),
            any(PaymentProvider.ProviderNotification.class), isNull()))
            .thenThrow(new IllegalStateException("db down"));
        ResponseEntity<String> response = controller.notify("main", "{\"id\":\"EV-3\"}", request());
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertTrue(response.getBody().contains("\"code\":\"FAIL\""));
    }

    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Wechatpay-Timestamp", "123");
        request.addHeader("Wechatpay-Signature", "SIG");
        request.addHeader("Wechatpay-Nonce", "n1");
        request.addHeader("Wechatpay-Serial", "S1");
        return request;
    }
}
