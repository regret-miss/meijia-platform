package org.ruoyi.nail.consumer.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.privacy.ConsumerPrivacyService;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@SaIgnore
@RestController
@RequestMapping("/open/nail/privacy")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerPrivacyController {
    private final ConsumerPrivacyService privacy;

    @PostMapping("/export-requests")
    public R<ConsumerPrivacyService.Submission> export(@Valid @RequestBody Reason reason,
        @RequestHeader("X-Request-Id") String requestId,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(privacy.submit(principal, ConsumerPrivacyService.RequestType.EXPORT, reason.reason(), requestId));
    }

    @PostMapping("/deletion-requests")
    public R<ConsumerPrivacyService.Submission> delete(@Valid @RequestBody Reason reason,
        @RequestHeader("X-Request-Id") String requestId,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(privacy.submit(principal, ConsumerPrivacyService.RequestType.DELETE, reason.reason(), requestId));
    }

    @GetMapping("/requests/{id}")
    public R<ConsumerPrivacyService.RequestView> get(@PathVariable Long id,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(privacy.get(principal.consumerId(), id));
    }

    @GetMapping("/requests")
    public R<java.util.List<ConsumerPrivacyService.RequestView>> list(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestParam(defaultValue = "20") int limit) {
        return R.ok(privacy.listMine(principal.consumerId(), limit));
    }

    @GetMapping("/receipts/{id}")
    public R<ConsumerPrivacyService.RequestView> receipt(@PathVariable Long id,
        @RequestHeader(value = "X-Nail-Privacy-Receipt", required = false) String receipt) {
        return R.ok(privacy.receipt(id, receipt));
    }

    @GetMapping("/requests/{id}/download")
    public ResponseEntity<byte[]> download(@PathVariable Long id,
        @RequestAttribute(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE) String requestId,
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).header("Cache-Control", "no-store")
            .header("Content-Disposition", "attachment; filename=consumer-data-" + id + ".json")
            .body(privacy.download(principal, id, requestId));
    }
    public record Reason(@NotBlank @Size(max = 500) String reason) {
        @Override public String toString() { return "PrivacyReason[redacted]"; }
    }
}
