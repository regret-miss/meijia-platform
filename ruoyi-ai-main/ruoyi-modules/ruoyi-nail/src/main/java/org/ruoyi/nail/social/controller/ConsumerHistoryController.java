package org.ruoyi.nail.social.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.social.mapper.ConsumerSocialMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@SaIgnore
@RestController
@RequestMapping("/open/nail/history")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerHistoryController {
    private final ConsumerSocialMapper mapper;

    @GetMapping
    public R<List<HistoryView>> list(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestParam(required = false) String historyType) {
        return R.ok(mapper.listHistory(principal.tenantId(), principal.consumerId(), historyType).stream()
            .map(r -> new HistoryView(
                String.valueOf(r.getId()), r.getHistoryType(), String.valueOf(r.getProductId()),
                r.getTitle(), r.getCoverUrl(), r.getPriceCent(), r.getShapeLabel(),
                r.getLastViewedAt() == null ? "" : r.getLastViewedAt().toString()
            )).toList());
    }

    @PostMapping
    public R<Void> record(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody RecordHistoryRequest body) {
        var row = new ConsumerSocialMapper.HistoryRow();
        row.setTenantId(principal.tenantId());
        row.setConsumerId(principal.consumerId());
        row.setHistoryType(body.historyType() == null || body.historyType().isBlank() ? "VIEW" : body.historyType());
        row.setProductId(body.productId());
        row.setTitle(body.title() == null ? "" : body.title());
        row.setCoverUrl(body.coverUrl() == null ? "" : body.coverUrl());
        row.setPriceCent(body.priceCent() == null ? 0L : body.priceCent());
        row.setShapeLabel(body.shapeLabel() == null ? "" : body.shapeLabel());
        mapper.upsertHistory(row);
        return R.ok();
    }

    @DeleteMapping
    public R<Void> clear(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        mapper.clearHistory(principal.tenantId(), principal.consumerId());
        return R.ok();
    }

    public record RecordHistoryRequest(String historyType, @NotNull Long productId, String title,
                                       String coverUrl, Long priceCent, String shapeLabel) {}
    public record HistoryView(String id, String historyType, String productId, String title,
                              String coverUrl, long priceCent, String shapeLabel, String lastViewedAt) {}
}
