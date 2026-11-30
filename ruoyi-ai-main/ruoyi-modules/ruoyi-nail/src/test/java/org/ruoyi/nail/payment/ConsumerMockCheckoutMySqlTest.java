package org.ruoyi.nail.payment;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 消费者侧 dev 模拟支付闭环的门控与幂等：只在 MOCK 渠道 + 显式开关下可用，
 * 且必须走与真实回调相同的账本入口。
 */
@Tag("dev")
class ConsumerMockCheckoutMySqlTest extends PaymentMySqlTestSupport {

    @BeforeEach void gate() {
        paymentProperties.setMockCheckoutEnabled(false);
        paymentProperties.setActiveProvider("MOCK");
    }

    @Test void switchOffRejectsAndLeavesTheOrderUnpaid() {
        long orderId = createOrder("req-mock-checkout-off");
        var failure = assertThrows(NailBusinessException.class,
            () -> payments.mockCheckoutPaid(TENANT, CONSUMER, orderId));
        assertEquals(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE, failure.getErrorCode());
        assertEquals("UNPAID", orderField(orderId, "payment_status"));
        assertEquals(0, count("nail_payment_notification"));
    }

    @Test void realChannelRejectsEvenWhenTheSwitchIsOn() {
        long orderId = createOrder("req-mock-checkout-wechat");
        paymentProperties.setMockCheckoutEnabled(true);
        paymentProperties.setActiveProvider("WECHAT");
        var failure = assertThrows(NailBusinessException.class,
            () -> payments.mockCheckoutPaid(TENANT, CONSUMER, orderId));
        assertEquals(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE, failure.getErrorCode());
        assertEquals("UNPAID", orderField(orderId, "payment_status"));
    }

    @Test void otherConsumersCannotPaySomeoneElsesOrder() {
        long orderId = createOrder("req-mock-checkout-owner");
        paymentProperties.setMockCheckoutEnabled(true);
        var failure = assertThrows(NailBusinessException.class,
            () -> payments.mockCheckoutPaid(TENANT, CONSUMER + 1, orderId));
        assertEquals(NailErrorCode.TRADE_ORDER_NOT_FOUND, failure.getErrorCode());
        assertEquals("UNPAID", orderField(orderId, "payment_status"));
    }

    @Test void checkoutMarksTheOrderPaidAndReplaysIdempotently() {
        long orderId = createOrder("req-mock-checkout-ok");
        paymentProperties.setMockCheckoutEnabled(true);

        var paid = payments.mockCheckoutPaid(TENANT, CONSUMER, orderId);
        assertEquals("PAID", paid.paymentStatus());
        assertEquals("PAID", orderField(orderId, "payment_status"));
        assertEquals(1, count("nail_payment_order"));
        assertEquals(1, count("nail_payment_transaction"));

        var replay = payments.mockCheckoutPaid(TENANT, CONSUMER, orderId);
        assertEquals("PAID", replay.paymentStatus());
        assertEquals(1, count("nail_payment_order"));
        assertEquals(1, count("nail_payment_transaction"));
        assertEquals(1, count("nail_payment_notification"));
    }
}