package org.ruoyi.nail.consumer.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.merge.ConsumerMergeProofService;
import org.ruoyi.nail.consumer.merge.ConsumerMergeRequestService;
import org.ruoyi.nail.consumer.merge.ConsumerMergeVerificationService;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.consumer.service.ConsumerAuthenticationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@SaIgnore
@RestController
@RequestMapping("/open/nail/me/identity-merges")
@ConditionalOnProperty(prefix="nail.consumer", name="enabled", havingValue="true")
@RequiredArgsConstructor
public class ConsumerMergeController {
    private final ConsumerMergeVerificationService verification;
    private final ConsumerMergeRequestService requests;
    private final ConsumerDataCipher cipher;

    @PostMapping("/proofs/sms/send")
    public R<Void> send(@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody ConsumerAuthController.Phone input, @RequestHeader("X-Request-Id") String requestId, HttpServletRequest http) {
        verification.sendSms(principal, input.phone(), trace(requestId, http)); return R.ok();
    }

    @PostMapping("/proofs/sms")
    public R<ConsumerMergeProofService.Ticket> sms(@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody ConsumerAuthController.PhoneCode input, @RequestHeader("X-Request-Id") String requestId, HttpServletRequest http) {
        return R.ok(verification.verifySms(principal, input.phone(), input.code(), trace(requestId, http)));
    }

    @PostMapping("/proofs/wechat-mini")
    public R<ConsumerMergeProofService.Ticket> wechat(@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody ConsumerAuthController.WechatLogin input, @RequestHeader("X-Request-Id") String requestId, HttpServletRequest http) {
        return R.ok(verification.verifyWechat(principal, input.siteKey(), input.code(), trace(requestId, http)));
    }

    @PostMapping
    public R<ConsumerMergeRequestService.RequestView> open(@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody Open input, @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(requests.open(principal, input.targetProof(), input.sourceProof(), requestId));
    }

    @GetMapping
    public R<List<ConsumerMergeRequestService.RequestView>> list(@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestParam(required=false) Long beforeId) { return R.ok(requests.list(principal, beforeId)); }

    @GetMapping("/{id}")
    public R<ConsumerMergeRequestService.RequestView> get(@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable Long id) { return R.ok(requests.get(principal, id)); }

    @PostMapping("/{id}/cancel")
    public R<ConsumerMergeRequestService.RequestView> cancel(@RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable Long id, @Valid @RequestBody Version input, @RequestHeader("X-Request-Id") String requestId) {
        return R.ok(requests.cancel(principal, id, input.version(), requestId));
    }

    private ConsumerAuthenticationService.Trace trace(String id, HttpServletRequest http) {
        return new ConsumerAuthenticationService.Trace(id, cipher.fingerprint("network", http.getRemoteAddr()));
    }
    public record Open(@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{43}") String targetProof,
                       @NotBlank @Pattern(regexp="[A-Za-z0-9_-]{43}") String sourceProof) {
        @Override public String toString() { return "IdentityMergeOpen[redacted]"; }
    }
    public record Version(@NotNull @Min(0) Integer version) { }
}
