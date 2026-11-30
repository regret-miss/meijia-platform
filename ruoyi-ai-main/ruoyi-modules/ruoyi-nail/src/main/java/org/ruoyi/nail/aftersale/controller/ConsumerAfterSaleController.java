package org.ruoyi.nail.aftersale.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.aftersale.domain.NailAfterSale;
import org.ruoyi.nail.aftersale.domain.NailAfterSaleEvidence;
import org.ruoyi.nail.aftersale.rule.NailAfterSaleRuleService;
import org.ruoyi.nail.aftersale.service.AfterSaleEvidenceStorage;
import org.ruoyi.nail.aftersale.service.AfterSaleService;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Consumer after-sale endpoints; the principal always wins over any client-supplied identity. */
@SaIgnore
@RestController
@RequestMapping("/open/nail/aftersales")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerAfterSaleController {

    private final AfterSaleService aftersales;
    private final AfterSaleEvidenceStorage evidenceStorage;
    private final NailAfterSaleRuleService rules;

    /** 规则预览（只读）：买家在申请页要知道的窗口与举证要求，见 {@link NailAfterSaleRuleService.ConsumerRulePreview}。 */
    @GetMapping("/rule-preview")
    public R<NailAfterSaleRuleService.ConsumerRulePreview> rulePreview(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        return R.ok(rules.consumerPreview(principal.tenantId()));
    }

    /** 消费者凭证上传（≤5MB JPEG/PNG），返回可直接用于 POST /{afterSaleId}/evidence 的 fileKey。 */
    @PostMapping("/evidence-files")
    public R<EvidenceFileView> uploadEvidence(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId,
        @RequestPart("file") MultipartFile file) {
        byte[] bytes;
        try (var input = file.getInputStream()) {
            bytes = input.readNBytes(AfterSaleEvidenceStorage.MAX_BYTES + 1);
        } catch (java.io.IOException unreadable) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID);
        }
        var stored = evidenceStorage.upload(principal.tenantId(), bytes, file.getContentType());
        return R.ok(new EvidenceFileView(stored.fileKey(), stored.mediaType(), stored.sizeBytes(), stored.sha256()));
    }

    /**
     * 申请：{@code evidence} 可空；租户规则要求举证时至少要带一件（先 POST /evidence-files 拿 fileKey），
     * 否则按 422 拒绝。举证齐全且金额命中自动通过阈值时，服务端直接把状态推进到审核通过。
     */
    @PostMapping
    public R<NailAfterSale> apply(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId,
        @Valid @RequestBody ApplyBody body) {
        List<AfterSaleService.ApplyItem> items = body.items() == null ? List.of()
            : body.items().stream()
                .map(line -> new AfterSaleService.ApplyItem(line.orderItemId(), line.quantity(), line.amount()))
                .toList();
        List<AfterSaleService.ApplyEvidence> evidence = body.evidence() == null ? List.of()
            : body.evidence().stream()
                .map(proof -> new AfterSaleService.ApplyEvidence(proof.fileKey(), proof.mediaType()))
                .toList();
        return R.ok(aftersales.apply(principal.tenantId(), principal.consumerId(), body.orderId(), body.type(),
            body.reason(), items, evidence, requestId));
    }

    @PostMapping("/{afterSaleId}/evidence")
    public R<NailAfterSaleEvidence> addEvidence(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId,
        @PathVariable long afterSaleId,
        @Valid @RequestBody EvidenceBody body) {
        return R.ok(aftersales.addEvidence(principal.tenantId(), principal.consumerId(), afterSaleId,
            body.fileKey(), body.mediaType(), requestId));
    }

    @GetMapping("/{afterSaleId}")
    public R<AfterSaleService.AfterSaleDetail> detail(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long afterSaleId) {
        return R.ok(aftersales.detailForConsumer(principal.tenantId(), principal.consumerId(), afterSaleId));
    }

    @GetMapping
    public R<List<NailAfterSale>> list(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestParam(defaultValue = "20") int limit) {
        return R.ok(aftersales.listMine(principal.tenantId(), principal.consumerId(), limit));
    }

    public record ApplyItemBody(Long orderItemId, Integer quantity, Long amount) {}
    public record ApplyEvidenceBody(String fileKey, String mediaType) {}
    public record ApplyBody(@NotNull Long orderId, @NotNull String type, @NotNull String reason,
        List<ApplyItemBody> items, List<ApplyEvidenceBody> evidence) {}
    public record EvidenceBody(@NotNull String fileKey, @NotNull String mediaType) {}
    public record EvidenceFileView(String fileKey, String mediaType, long sizeBytes, String sha256) {}
}
