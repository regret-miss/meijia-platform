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
import java.util.Map;

@SaIgnore
@RestController
@RequestMapping("/open/nail/favorites")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerFavoriteController {
    private final ConsumerSocialMapper mapper;

    @GetMapping
    public R<List<FavoriteView>> list(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestParam(required = false) String targetType) {
        return R.ok(mapper.listFavorites(principal.tenantId(), principal.consumerId(), targetType).stream()
            .map(r -> new FavoriteView(
                String.valueOf(r.getId()), r.getTargetType(), String.valueOf(r.getTargetId()),
                r.getTitle(), r.getSubtitle(), r.getCoverUrl(), r.getPriceCent(),
                r.getCreateTime() == null ? "" : r.getCreateTime().toString()
            )).toList());
    }

    @GetMapping("/check")
    public R<Map<String, Boolean>> check(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestParam(defaultValue = "PRODUCT") String targetType,
        @RequestParam long targetId) {
        boolean favored = mapper.existsFavorite(principal.tenantId(), principal.consumerId(), targetType, targetId) > 0;
        return R.ok(Map.of("favored", favored));
    }

    @PostMapping("/toggle")
    public R<Map<String, Boolean>> toggle(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody ToggleFavoriteRequest body) {
        String type = (body.targetType() == null || body.targetType().isBlank()) ? "PRODUCT" : body.targetType();
        boolean exists = mapper.existsFavorite(principal.tenantId(), principal.consumerId(), type, body.targetId()) > 0;
        if (exists) {
            mapper.deleteFavorite(principal.tenantId(), principal.consumerId(), type, body.targetId());
            return R.ok(Map.of("favored", false));
        }
        var row = new ConsumerSocialMapper.FavoriteRow();
        row.setTenantId(principal.tenantId());
        row.setConsumerId(principal.consumerId());
        row.setTargetType(type);
        row.setTargetId(body.targetId());
        row.setTitle(body.title() == null ? "" : body.title());
        row.setSubtitle(body.subtitle() == null ? "" : body.subtitle());
        row.setCoverUrl(body.coverUrl() == null ? "" : body.coverUrl());
        row.setPriceCent(body.priceCent() == null ? 0L : body.priceCent());
        mapper.insertFavorite(row);
        return R.ok(Map.of("favored", true));
    }

    public record ToggleFavoriteRequest(String targetType, @NotNull Long targetId, String title,
                                        String subtitle, String coverUrl, Long priceCent) {}
    public record FavoriteView(String id, String targetType, String targetId, String title,
                               String subtitle, String coverUrl, long priceCent, String createTime) {}
}
