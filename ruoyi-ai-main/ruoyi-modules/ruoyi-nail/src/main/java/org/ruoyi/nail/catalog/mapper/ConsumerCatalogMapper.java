package org.ruoyi.nail.catalog.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 消费者商品目录只读投影。
 *
 * <p>{@code /open/nail} 请求没有管理端租户上下文，因此这里关闭租户行拦截器，租户一律由调用方
 * 显式传入（来源是消费者会话 principal）。SQL 只返回 {@code status='0' AND del_flag='0'} 且
 * 至少有一个在售 SKU 的商品：没有可售 SKU 的商品无法下单，不应出现在对客目录里。</p>
 */
@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface ConsumerCatalogMapper {

    @Select("""
        SELECT p.id AS productId, p.name AS name, p.product_type AS productType, p.description AS description, p.cover_asset_id AS coverAssetId,
               COUNT(s.id) AS skuCount, MIN(s.price_cent) AS minPriceCent, MAX(s.price_cent) AS maxPriceCent
        FROM nail_product p
        JOIN nail_product_sku s ON s.tenant_id = p.tenant_id AND s.product_id = p.id
             AND s.status = '0' AND s.del_flag = '0'
        WHERE p.tenant_id = #{tenantId} AND p.status = '0' AND p.del_flag = '0' AND p.id > #{afterId}
        GROUP BY p.id, p.name, p.product_type, p.description, p.cover_asset_id
        ORDER BY p.id LIMIT #{size}
        """)
    List<ProductCardRow> cards(@Param("tenantId") String tenantId, @Param("afterId") long afterId,
        @Param("size") int size);

    @Select("""
        SELECT p.id AS productId, p.name AS name, p.product_type AS productType, p.description AS description, p.cover_asset_id AS coverAssetId,
               COUNT(s.id) AS skuCount, MIN(s.price_cent) AS minPriceCent, MAX(s.price_cent) AS maxPriceCent
        FROM nail_product p
        JOIN nail_product_sku s ON s.tenant_id = p.tenant_id AND s.product_id = p.id
             AND s.status = '0' AND s.del_flag = '0'
        WHERE p.tenant_id = #{tenantId} AND p.id = #{productId} AND p.status = '0' AND p.del_flag = '0'
        GROUP BY p.id, p.name, p.product_type, p.description, p.cover_asset_id
        """)
    ProductCardRow card(@Param("tenantId") String tenantId, @Param("productId") long productId);

    @Select("""
        SELECT s.id AS skuId, s.name AS name, s.price_cent AS priceCent, s.stock_quantity AS stockQuantity
        FROM nail_product_sku s
        WHERE s.tenant_id = #{tenantId} AND s.product_id = #{productId}
              AND s.status = '0' AND s.del_flag = '0'
        ORDER BY s.price_cent, s.id
        """)
    List<SkuRow> activeSkus(@Param("tenantId") String tenantId, @Param("productId") long productId);

    @Data
    class ProductCardRow {
        private Long productId;
        private String name;
        private String productType;
        private String description;
        private Long coverAssetId;
        private Integer skuCount;
        private Long minPriceCent;
        private Long maxPriceCent;
    }

    @Data
    class SkuRow {
        private Long skuId;
        private String name;
        private Long priceCent;
        private Integer stockQuantity;
    }
}