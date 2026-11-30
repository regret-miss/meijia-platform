package org.ruoyi.nail.trade.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** Read-only projections from catalog, design, hand-profile and consumer-address tables. */
@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface TradeCatalogMapper {

    @Select("""
        SELECT s.id AS skuId, s.product_id AS productId, s.name, s.price_cent AS priceCent
        FROM nail_product_sku s JOIN nail_product p ON p.tenant_id = s.tenant_id AND p.id = s.product_id
        WHERE s.tenant_id = #{tenantId} AND s.id = #{skuId} AND s.status = '0' AND s.del_flag = '0'
        AND p.status = '0' AND p.del_flag = '0'
        """)
    SellableSku sellableSku(@Param("tenantId") String tenantId, @Param("skuId") Long skuId);

    /** Order requires a design candidate that passed both reviews and was confirmed by this consumer. */
    @Select("""
        SELECT v.id FROM nail_design_version v JOIN nail_consumer_design_session s
        ON s.tenant_id = v.tenant_id AND s.id = v.session_id
        WHERE v.tenant_id = #{tenantId} AND v.id = #{versionId} AND v.confirmed_time IS NOT NULL
        AND v.culture_review = 'APPROVE' AND v.craft_review = 'APPROVE'
        AND s.consumer_id = #{consumerId} AND s.status = 'CONFIRMED'
        """)
    Long confirmedDesignVersion(@Param("tenantId") String tenantId, @Param("versionId") Long versionId,
        @Param("consumerId") Long consumerId);

    /** V048 里设计版本的冻结快照列名是 result_snapshot（手部版本才是 snapshot_json）。 */
    @Select("""
        SELECT result_snapshot AS snapshotJson, snapshot_hash AS snapshotHash FROM nail_design_version
        WHERE tenant_id = #{tenantId} AND id = #{versionId}
        """)
    DesignSnapshotRef designSnapshot(@Param("tenantId") String tenantId, @Param("versionId") Long versionId);

    @Select("""
        SELECT snapshot_json, snapshot_hash FROM nail_hand_profile_version
        WHERE tenant_id = #{tenantId} AND id = #{versionId} AND confirmed_time IS NOT NULL
        """)
    DesignSnapshotRef handSnapshot(@Param("tenantId") String tenantId, @Param("versionId") Long versionId);

    @Select("""
        SELECT id, payload_cipher FROM nail_consumer_address
        WHERE consumer_id = #{consumerId} AND id = #{addressId} AND deleted = 0
        """)
    ConsumerAddressRef consumerAddress(@Param("consumerId") Long consumerId, @Param("addressId") Long addressId);

    @Data
    class SellableSku {
        private Long skuId;
        private Long productId;
        private String name;
        private Long priceCent;
    }

    @Data
    class DesignSnapshotRef {
        private String snapshotJson;
        private String snapshotHash;
    }

    @Data
    class ConsumerAddressRef {
        private Long id;
        private String payloadCipher;
    }
}
