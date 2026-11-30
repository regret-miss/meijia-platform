package org.ruoyi.nail.catalog.service;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.catalog.mapper.ConsumerCatalogMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 消费者商品目录：只读，租户来自消费者会话（调用方传入），请求不得自选租户。
 *
 * <p>对外投影刻意裁剪：不返回商品编码、封面素材 ID、创建/更新时间与库存汇总，
 * 只保留下单需要的字段；ID 沿用全局 Long 序列化（超出 JS 安全整数范围时自动序列化为字符串）。</p>
 */
@Service
@RequiredArgsConstructor
public class ConsumerCatalogService {
    /** 浏览型列表固定页大小，不接受客户端指定页大小，避免一次拉取整库。 */
    private static final int PAGE_SIZE = 20;

    private final ConsumerCatalogMapper catalog;
    private final StyleAssetService styleAssetService;

    public record SkuCard(Long skuId, String name, long priceCent, int stockQuantity) { }

    public record ProductCard(Long productId, String name, String productType, String description, String coverUrl, int skuCount,
        long minPriceCent, long maxPriceCent) { }

    public record ProductDetail(ProductCard product, List<SkuCard> skus) { }

    public record CatalogPage(List<ProductCard> items, String nextAfterId) { }

    public CatalogPage list(String tenantId, Long afterId) {
        long after = afterId == null || afterId < 0 ? 0L : afterId;
        List<ConsumerCatalogMapper.ProductCardRow> rows = catalog.cards(tenantId, after, PAGE_SIZE);
        return new CatalogPage(rows.stream().map(r -> card(tenantId, r)).toList(),
            rows.size() == PAGE_SIZE ? rows.get(PAGE_SIZE - 1).getProductId().toString() : null);
    }

    public ProductDetail detail(String tenantId, long productId) {
        var row = catalog.card(tenantId, productId);
        if (row == null) throw new NailBusinessException(NailErrorCode.CATALOG_ITEM_NOT_FOUND);
        List<SkuCard> skus = catalog.activeSkus(tenantId, productId).stream()
            .map(sku -> new SkuCard(sku.getSkuId(), sku.getName(), sku.getPriceCent(), sku.getStockQuantity()))
            .toList();
        return new ProductDetail(card(tenantId, row), skus);
    }

    private ProductCard card(String tenantId, ConsumerCatalogMapper.ProductCardRow row) {
        String coverUrl = "";
        if (row.getCoverAssetId() != null && styleAssetService != null) {
            try {
                var asset = styleAssetService.getForTenant(tenantId, row.getCoverAssetId());
                if (asset != null) {
                    if (asset.getPreviewUrl() != null && !asset.getPreviewUrl().isBlank()) {
                        coverUrl = asset.getPreviewUrl();
                    } else if (asset.getThumbnailUrl() != null && !asset.getThumbnailUrl().isBlank()) {
                        coverUrl = asset.getThumbnailUrl();
                    }
                }
            } catch (Exception ignored) {}
        }
        return new ProductCard(row.getProductId(), row.getName(), row.getProductType() == null ? "" : row.getProductType(),
            row.getDescription(), coverUrl, row.getSkuCount(), row.getMinPriceCent(), row.getMaxPriceCent());
    }
}