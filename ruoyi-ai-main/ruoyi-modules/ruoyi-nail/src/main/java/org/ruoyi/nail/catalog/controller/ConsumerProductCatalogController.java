package org.ruoyi.nail.catalog.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.catalog.service.ConsumerCatalogService;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * 消费者商品目录；商品池与租户均由已登录会话决定，请求不能传租户。
 * 需要登录（不在 ConsumerWebConfiguration 的匿名白名单里），与报价/下单一致。
 */
@SaIgnore
@RestController
@RequestMapping("/open/nail/products")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerProductCatalogController {
    private final ConsumerCatalogService catalog;

    private static final String DEFAULT_TENANT = "000000";

    @GetMapping
    public R<ConsumerCatalogService.CatalogPage> list(
        @RequestAttribute(value = ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, required = false) ConsumerPrincipal principal,
        @RequestParam(defaultValue = "0") Long afterId) {
        String tenantId = principal != null ? principal.tenantId() : DEFAULT_TENANT;
        return R.ok(catalog.list(tenantId, afterId));
    }

    @GetMapping("/{productId}")
    public R<ConsumerCatalogService.ProductDetail> detail(
        @RequestAttribute(value = ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, required = false) ConsumerPrincipal principal,
        @PathVariable long productId) {
        String tenantId = principal != null ? principal.tenantId() : DEFAULT_TENANT;
        return R.ok(catalog.detail(tenantId, productId));
    }
}