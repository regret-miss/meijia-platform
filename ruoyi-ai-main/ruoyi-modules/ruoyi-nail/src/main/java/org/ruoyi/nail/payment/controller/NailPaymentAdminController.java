package org.ruoyi.nail.payment.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.payment.config.PaymentProperties;
import org.ruoyi.nail.payment.domain.NailReconciliationRecord;
import org.ruoyi.nail.payment.service.PaymentService;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** Admin payment operations: refunds and daily reconciliation; tenant comes from the session. */
@RestController
@RequestMapping("/nail/payments")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.trade", name = "enabled", havingValue = "true", matchIfMissing = true)
public class NailPaymentAdminController {

    private final PaymentService payments;
    private final NailOperatorProvider operators;
    private final PaymentProperties paymentProperties;

    @PostMapping("/orders/{orderId}/refunds")
    @SaCheckPermission("nail:payment:refund")
    public R<PaymentService.RefundView> refund(@PathVariable long orderId, @Valid @RequestBody RefundBody body,
        @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(payments.createRefund(TenantHelper.getTenantId(), orderId, body.amountCents(), body.reason(),
            requestId, operators.currentUserId()));
    }

    @GetMapping("/reconciliation/{bizDate}")
    @SaCheckPermission("nail:payment:list")
    public R<List<NailReconciliationRecord>> reconciliation(@PathVariable LocalDate bizDate) {
        return R.ok(payments.reconciliations(TenantHelper.getTenantId(), bizDate));
    }

    @PostMapping("/reconciliation/{bizDate}")
    @SaCheckPermission("nail:payment:reconcile")
    public R<NailReconciliationRecord> reconcile(@PathVariable LocalDate bizDate,
        @Valid @RequestBody ReconcileBody body) {
        return R.ok(payments.generateRecord(TenantHelper.getTenantId(), paymentProperties.getActiveProvider(),
            bizDate, body.actualCents()));
    }

    /** 主动查单：向支付渠道确认支付单真实状态，回调丢失时按渠道结果落账，不覆盖人工无法判断的差异。 */
    @PostMapping("/{paymentOrderId}/query-provider")
    @SaCheckPermission("nail:payment:query-provider")
    public R<PaymentService.ProviderQueryView> queryProvider(@PathVariable long paymentOrderId) {
        return R.ok(payments.queryProvider(TenantHelper.getTenantId(), paymentOrderId));
    }

    /** 退款审计视图：按订单查看退款单（含 saga 受理/结算/失败状态），或租户级最近退款流水。 */
    @GetMapping("/refunds")
    @SaCheckPermission("nail:payment:list")
    public R<List<PaymentService.RefundView>> refunds(
        @RequestParam(value = "orderId", required = false) Long orderId,
        @RequestParam(value = "limit", defaultValue = "20") int limit) {
        return R.ok(payments.listRefunds(TenantHelper.getTenantId(), orderId, limit));
    }

    /** 收款流水审计视图：按订单查看到账事实（含已退金额），或租户级最近流水。 */
    @GetMapping("/transactions")
    @SaCheckPermission("nail:payment:list")
    public R<List<PaymentService.TransactionView>> transactions(
        @RequestParam(value = "orderId", required = false) Long orderId,
        @RequestParam(value = "limit", defaultValue = "20") int limit) {
        return R.ok(payments.listTransactions(TenantHelper.getTenantId(), orderId, limit));
    }

    public record RefundBody(@NotNull @Positive Long amountCents, String reason) {}
    public record ReconcileBody(@NotNull Long actualCents) {}
}
