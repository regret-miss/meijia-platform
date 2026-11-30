package org.ruoyi.nail.payment.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.payment.service.PaymentService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Consumer payment endpoints; the principal always wins over any client-supplied identity. */
@SaIgnore
@RestController
@RequestMapping("/open/nail/payments")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerPaymentController {

    private final PaymentService payments;

    @PostMapping("/orders/{orderId}/prepay")
    public R<PaymentService.PrepayView> prepay(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId,
        @PathVariable long orderId) {
        return R.ok(payments.prepay(principal.tenantId(), principal.consumerId(), orderId, requestId));
    }

    @GetMapping("/orders/{orderId}")
    public R<PaymentService.PaymentStatusView> status(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long orderId) {
        return R.ok(payments.paymentStatus(principal.tenantId(), principal.consumerId(), orderId));
    }

    /** 拉起收银台：幂等预支付并返回渠道调用参数；MOCK 渠道参数为空，前端转为状态轮询。 */
    @PostMapping("/orders/{orderId}/cashier")
    public R<PaymentService.CashierView> cashier(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId,
        @PathVariable long orderId) {
        return R.ok(payments.cashier(principal.tenantId(), principal.consumerId(), orderId, requestId));
    }

    /**
     * 本地联调专用：模拟渠道已收款，让 H5 走完"下单→支付成功"。
     * 仅当 {@code nail.payment.mock-checkout-enabled=true} 且 activeProvider=MOCK 时才可用，
     * 生产（WECHAT）必然拒绝；实现复用真实回调入口，不绕过签名/金额校验与幂等。
     */
    @PostMapping("/orders/{orderId}/mock-success")
    public R<PaymentService.PaymentStatusView> mockSuccess(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long orderId) {
        return R.ok(payments.mockCheckoutPaid(principal.tenantId(), principal.consumerId(), orderId));
    }
}
