package org.ruoyi.nail.consumer.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.domain.AgreementType;
import org.ruoyi.nail.consumer.domain.ConsumerAgreement;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.consumer.service.ConsumerAgreementService;
import org.ruoyi.nail.consumer.service.ConsumerConsentService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@SaIgnore
@RestController
@RequestMapping("/open/nail")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerConsentController {
    private final ConsumerAgreementService agreements;
    private final ConsumerConsentService consents;

    @GetMapping("/agreements/current")
    public R<List<PublicAgreement>> current() {
        return R.ok(agreements.current().stream().map(PublicAgreement::from).toList());
    }

    @GetMapping("/consents")
    public R<List<ConsumerConsentService.ConsentState>> states(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(consents.states(principal.consumerId()));
    }

    @PostMapping("/consents")
    public R<ConsumerConsentService.Receipt> accept(@Valid @RequestBody AcceptConsent request,
        @RequestHeader("X-Request-Id") String requestId,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        HttpServletRequest http) {
        return R.ok(consents.accept(principal, request.type(), request.agreementId(), requestId, evidence(http)));
    }

    @PostMapping("/consents/{type}/withdraw")
    public R<ConsumerConsentService.Receipt> withdraw(@PathVariable AgreementType type,
        @RequestHeader("X-Request-Id") String requestId,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        HttpServletRequest http) {
        return R.ok(consents.withdraw(principal, type, requestId, evidence(http)));
    }

    private static ConsumerConsentService.Evidence evidence(HttpServletRequest request) {
        return new ConsumerConsentService.Evidence(request.getRemoteAddr(), request.getHeader("User-Agent"));
    }
    public record AcceptConsent(@NotNull AgreementType type, @NotNull Long agreementId) { }
    public record PublicAgreement(String id, AgreementType type, String version, String title, String content, String contentHash) {
        static PublicAgreement from(ConsumerAgreement agreement) {
            return new PublicAgreement(agreement.getId().toString(), agreement.getAgreementType(), agreement.getVersion(),
                agreement.getTitle(), agreement.getContent(), agreement.getContentHash());
        }
    }
}
