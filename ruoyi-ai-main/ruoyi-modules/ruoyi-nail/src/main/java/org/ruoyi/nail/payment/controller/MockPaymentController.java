package org.ruoyi.nail.payment.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.payment.service.MockPaymentProvider;
import org.ruoyi.nail.payment.service.PaymentProvider;
import org.ruoyi.nail.payment.service.PaymentProviderRouter;
import org.ruoyi.nail.payment.service.PaymentService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * Dev/admin mock provider callback endpoint; it only exists while the MOCK provider is wired.
 * The raw payload is rebuilt server-side so handleNotification sees exactly what a provider sends.
 *
 * <p>{@code nail:payment:mock} is intentionally not bound to any role in the menu migrations: this
 * endpoint fabricates a paid order and must stay reachable only by the super administrator.
 */
@RestController
@RequestMapping("/nail/payments/mock")
@SaCheckPermission("nail:payment:mock")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.trade", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MockPaymentController {

    private final PaymentService payments;
    private final PaymentProviderRouter providers;
    private final ObjectMapper json;

    @PostMapping("/notify")
    public R<Map<String, Object>> notify(@Valid @RequestBody MockNotifyBody body,
        @RequestHeader("X-Mock-Signature") String signature) throws Exception {
        String payload = json.writeValueAsString(Map.of(
            "orderNo", body.orderNo(),
            "amountCents", body.amountCents(),
            "notifyId", body.notifyId(),
            "success", body.success() == null || body.success()));
        PaymentProvider.ProviderNotification notification = new PaymentProvider.ProviderNotification(
            payload, Map.of("x-mock-signature", signature));
        String outcome = payments.handleNotification(TenantHelper.getTenantId(), providers.require("MOCK"),
            notification, body.notifyId());
        return R.ok(Map.of("outcome", outcome));
    }

    /**
     * Dev simulation of provider-side payment WITHOUT delivering the callback, so QA can replay the
     * lost-callback recovery flow (admin 主动查单 / reconciliation sweep) end to end.
     */
    @PostMapping("/mark-paid")
    public R<Map<String, Object>> markPaid(@Valid @RequestBody MarkPaidBody body) {
        PaymentProvider provider = providers.find("MOCK").orElse(null);
        if (!(provider instanceof MockPaymentProvider mock)) {
            throw new NailBusinessException(NailErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
        }
        mock.markPaid(body.orderNo());
        return R.ok(Map.of("orderNo", body.orderNo(), "marked", true));
    }

    public record MockNotifyBody(@NotBlank String orderNo, @NotNull Long amountCents,
        @NotBlank String notifyId, Boolean success) {}

    public record MarkPaidBody(@NotBlank String orderNo) {}
}
