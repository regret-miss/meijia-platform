package org.ruoyi.nail.reception.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.ruoyi.nail.catalog.domain.NailProduct;
import org.ruoyi.nail.catalog.domain.NailProductSku;
import org.ruoyi.nail.catalog.domain.NailService;
import org.ruoyi.nail.catalog.domain.NailServiceVariant;
import org.ruoyi.nail.catalog.mapper.NailProductMapper;
import org.ruoyi.nail.catalog.mapper.NailProductSkuMapper;
import org.ruoyi.nail.catalog.mapper.NailServiceMapper;
import org.ruoyi.nail.catalog.mapper.NailServiceVariantMapper;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.ruoyi.nail.shared.domain.NailRecordStatus;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class PriceQueryTool implements ReceptionTool {
    private final NailServiceMapper serviceMapper;
    private final NailServiceVariantMapper variantMapper;
    private final NailProductMapper productMapper;
    private final NailProductSkuMapper productSkuMapper;

    public PriceQueryTool(NailServiceMapper serviceMapper, NailServiceVariantMapper variantMapper) {
        this(serviceMapper, variantMapper, (NailProductMapper) null, (NailProductSkuMapper) null);
    }

    @Autowired
    public PriceQueryTool(NailServiceMapper serviceMapper, NailServiceVariantMapper variantMapper,
                          ObjectProvider<NailProductMapper> productMapperProvider,
                          ObjectProvider<NailProductSkuMapper> productSkuMapperProvider) {
        this(serviceMapper, variantMapper,
            productMapperProvider == null ? null : productMapperProvider.getIfAvailable(),
            productSkuMapperProvider == null ? null : productSkuMapperProvider.getIfAvailable());
    }

    public PriceQueryTool(NailServiceMapper serviceMapper, NailServiceVariantMapper variantMapper,
                          NailProductMapper productMapper, NailProductSkuMapper productSkuMapper) {
        this.serviceMapper = serviceMapper;
        this.variantMapper = variantMapper;
        this.productMapper = productMapper;
        this.productSkuMapper = productSkuMapper;
    }

    @Override
    public ReceptionCapability capability() {
        return ReceptionCapability.QUERY_PRICE;
    }

    @Override
    public ReceptionToolResult execute(ReceptionToolRequest request) {
        String question = request.question() == null ? "" : request.question().toLowerCase(Locale.ROOT);
        List<KnowledgeEvidence> productCards = new ArrayList<>();
        List<String> productLines = queryProductLines(request.tenantId(), question, productCards);
        List<String> serviceLines = queryServiceLines(request.tenantId(), question);

        if (productLines.isEmpty() && serviceLines.isEmpty()) {
            return new ReceptionToolResult("", List.of());
        }

        boolean prefersProduct = question.contains("穿戴甲") || question.contains("款式") || question.contains("甲片")
            || question.contains("定制");
        StringBuilder answer = new StringBuilder();
        if (!productLines.isEmpty() && (prefersProduct || serviceLines.isEmpty())) {
            answer.append("穿戴甲在售款式价目：");
            productLines.stream().limit(5).forEach(line -> answer.append("\n- ").append(line));
            if (!serviceLines.isEmpty()) {
                answer.append("\n\n到店美甲服务价目：");
                serviceLines.stream().limit(3).forEach(line -> answer.append("\n- ").append(line));
            }
        } else {
            if (!serviceLines.isEmpty()) {
                answer.append("当前价目：");
                serviceLines.stream().limit(5).forEach(line -> answer.append("\n- ").append(line));
            }
            if (!productLines.isEmpty()) {
                if (answer.length() > 0) {
                    answer.append("\n\n穿戴甲在售款式价目：");
                } else {
                    answer.append("穿戴甲在售款式价目：");
                }
                productLines.stream().limit(3).forEach(line -> answer.append("\n- ").append(line));
            }
        }
        if (productLines.size() + serviceLines.size() > 5) {
            answer.append("\n还有其他项目/款式，告诉我想做的具体款式名可以继续帮您查价。");
        }
        return new ReceptionToolResult(answer.toString(), List.copyOf(productCards));
    }

    private List<String> queryProductLines(String tenantId, String question, List<KnowledgeEvidence> cardsOut) {
        if (productMapper == null || productSkuMapper == null) {
            return List.of();
        }
        List<NailProduct> products = productMapper.selectList(Wrappers.<NailProduct>lambdaQuery()
            .eq(NailProduct::getTenantId, tenantId)
            .eq(NailProduct::getStatus, NailRecordStatus.ENABLED)
            .eq(NailProduct::getDelFlag, "0")
            .orderByAsc(NailProduct::getSort).last("limit 100"));
        if (products == null || products.isEmpty()) {
            return List.of();
        }
        Map<Long, NailProduct> productById = new HashMap<>();
        products.forEach(p -> productById.put(p.getId(), p));
        List<NailProductSku> skus = productSkuMapper.selectList(Wrappers.<NailProductSku>lambdaQuery()
            .eq(NailProductSku::getTenantId, tenantId)
            .in(NailProductSku::getProductId, productById.keySet())
            .eq(NailProductSku::getStatus, NailRecordStatus.ENABLED)
            .eq(NailProductSku::getDelFlag, "0")
            .orderByAsc(NailProductSku::getPriceCent).last("limit 200"));
        if (skus == null || skus.isEmpty()) {
            return List.of();
        }
        List<NailProductSku> matched = skus.stream().filter(sku -> {
            NailProduct p = productById.get(sku.getProductId());
            return matches(question, sku.getName())
                || (p != null && (matches(question, p.getName()) || matches(question, p.getProductCode())));
        }).toList();
        List<NailProductSku> display = matched.isEmpty() ? skus : matched;
        List<String> lines = new ArrayList<>();
        java.util.Set<Long> addedCardProducts = new java.util.HashSet<>();
        for (NailProductSku sku : display) {
            NailProduct p = productById.get(sku.getProductId());
            String productName = p == null ? "穿戴甲" : p.getName();
            String skuLabel = (sku.getName() == null || sku.getName().isBlank() || sku.getName().equals(productName))
                ? "" : (" / " + sku.getName());
            String priceText = "¥" + yuan(sku.getPriceCent());
            lines.add(productName + skuLabel + "：" + priceText);
            if (p != null && p.getId() != null && addedCardProducts.size() < 2 && addedCardProducts.add(p.getId())) {
                String meta = "{\"productId\":" + p.getId()
                    + ",\"name\":\"" + escape(productName)
                    + "\",\"skuName\":\"" + escape(sku.getName() == null ? "" : sku.getName())
                    + "\",\"price\":\"" + priceText + "\"}";
                cardsOut.add(new KnowledgeEvidence(p.getId(), 1, productName, meta, "CARD_PRODUCT", 1.0D));
            }
        }
        return lines;
    }

    private static String escape(String value) {
        return (value == null ? "" : value).replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private List<String> queryServiceLines(String tenantId, String question) {
        List<NailService> services = serviceMapper.selectList(Wrappers.<NailService>lambdaQuery()
            .eq(NailService::getTenantId, tenantId)
            .eq(NailService::getStatus, NailRecordStatus.ENABLED)
            .eq(NailService::getDelFlag, "0").orderByAsc(NailService::getSort).last("limit 100"));
        if (services == null || services.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = new HashMap<>();
        services.forEach(service -> names.put(service.getId(), service.getName()));
        List<NailServiceVariant> variants = variantMapper.selectList(
            Wrappers.<NailServiceVariant>lambdaQuery()
                .eq(NailServiceVariant::getTenantId, tenantId)
                .in(NailServiceVariant::getServiceId, names.keySet())
                .eq(NailServiceVariant::getStatus, NailRecordStatus.ENABLED)
                .eq(NailServiceVariant::getDelFlag, "0")
                .orderByAsc(NailServiceVariant::getSort).last("limit 200"));
        if (variants == null || variants.isEmpty()) {
            return List.of();
        }
        List<NailServiceVariant> matched = variants.stream().filter(variant ->
            matches(question, variant.getName()) || matches(question, names.get(variant.getServiceId()))).toList();
        List<NailServiceVariant> display = matched.isEmpty() ? variants : matched;
        List<String> lines = new ArrayList<>();
        for (NailServiceVariant variant : display) {
            lines.add(names.getOrDefault(variant.getServiceId(), "服务") + " / "
                + variant.getName() + "：¥" + yuan(variant.getPriceCent())
                + "，约" + variant.getDurationMinute() + "分钟");
        }
        return lines;
    }

    private static boolean matches(String question, String candidate) {
        return candidate != null && !candidate.isBlank()
            && question.contains(candidate.toLowerCase(Locale.ROOT));
    }

    private static String yuan(Integer priceCent) {
        int value = priceCent == null ? 0 : priceCent;
        return BigDecimal.valueOf(value, 2).stripTrailingZeros().setScale(
            value % 100 == 0 ? 0 : 2, RoundingMode.UNNECESSARY).toPlainString();
    }
}
