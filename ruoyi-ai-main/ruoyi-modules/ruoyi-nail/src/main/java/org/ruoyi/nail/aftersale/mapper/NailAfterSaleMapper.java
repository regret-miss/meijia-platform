package org.ruoyi.nail.aftersale.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.Data;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.aftersale.domain.NailAfterSale;
import org.ruoyi.nail.aftersale.domain.NailAfterSaleEvidence;
import org.ruoyi.nail.aftersale.domain.NailAfterSaleItem;

import java.util.List;

/** After-sale case, item and evidence SQL against V057; tenant filters are always explicit. */
@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailAfterSaleMapper {

    @Select("""
        SELECT * FROM nail_after_sale WHERE tenant_id = #{tenantId} AND id = #{afterSaleId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailAfterSale find(@Param("tenantId") String tenantId, @Param("afterSaleId") Long afterSaleId);

    /** Locking current read: conflict replays must observe the winner's committed status, not a stale snapshot. */
    @Select("""
        SELECT * FROM nail_after_sale WHERE tenant_id = #{tenantId} AND id = #{afterSaleId} FOR UPDATE
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailAfterSale findForUpdate(@Param("tenantId") String tenantId, @Param("afterSaleId") Long afterSaleId);

    @Select("""
        SELECT * FROM nail_after_sale
        WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND apply_request_id = #{requestId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailAfterSale findByRequest(@Param("tenantId") String tenantId, @Param("orderId") Long orderId,
        @Param("requestId") String requestId);

    /** Locking current read: after a duplicate-key race the REPEATABLE READ snapshot may predate the winner's commit. */
    @Select("""
        SELECT * FROM nail_after_sale
        WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND apply_request_id = #{requestId} FOR UPDATE
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailAfterSale findByRequestForUpdate(@Param("tenantId") String tenantId, @Param("orderId") Long orderId,
        @Param("requestId") String requestId);

    @Insert("""
        INSERT INTO nail_after_sale (id, tenant_id, order_id, consumer_id, type, status, reason, expected_amount,
        rules_version, apply_request_id)
        VALUES (#{s.id}, #{s.tenantId}, #{s.orderId}, #{s.consumerId}, #{s.type}, #{s.status}, #{s.reason},
        #{s.expectedAmount}, #{s.rulesVersion}, #{s.applyRequestId})
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int insert(@Param("s") NailAfterSale sale);

    /** Case-status CAS; the single mutation path for nail_after_sale.status. */
    @Update("""
        <script>
        UPDATE nail_after_sale SET status = #{toStatus}
        <if test="resolvedTime != null">, resolved_time = #{resolvedTime}</if>
        WHERE tenant_id = #{tenantId} AND id = #{afterSaleId} AND status = #{fromStatus}
        </script>
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int casStatus(@Param("tenantId") String tenantId, @Param("afterSaleId") Long afterSaleId,
        @Param("fromStatus") String fromStatus, @Param("toStatus") String toStatus,
        @Param("resolvedTime") java.util.Date resolvedTime);

    @Insert("""
        INSERT INTO nail_after_sale_item (id, tenant_id, after_sale_id, order_item_id, quantity, amount)
        VALUES (#{i.id}, #{i.tenantId}, #{i.afterSaleId}, #{i.orderItemId}, #{i.quantity}, #{i.amount})
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int insertItem(@Param("i") NailAfterSaleItem item);

    @Select("""
        SELECT * FROM nail_after_sale_item WHERE tenant_id = #{tenantId} AND after_sale_id = #{afterSaleId} ORDER BY id
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailAfterSaleItem> items(@Param("tenantId") String tenantId, @Param("afterSaleId") Long afterSaleId);

    @Insert("""
        INSERT INTO nail_after_sale_evidence (id, tenant_id, after_sale_id, file_key, media_type, uploaded_by, uploaded_by_type)
        VALUES (#{e.id}, #{e.tenantId}, #{e.afterSaleId}, #{e.fileKey}, #{e.mediaType}, #{e.uploadedBy}, #{e.uploadedByType})
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int insertEvidence(@Param("e") NailAfterSaleEvidence evidence);

    @Select("""
        SELECT * FROM nail_after_sale_evidence WHERE tenant_id = #{tenantId} AND after_sale_id = #{afterSaleId} ORDER BY id
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailAfterSaleEvidence> evidence(@Param("tenantId") String tenantId, @Param("afterSaleId") Long afterSaleId);

    @Select("SELECT * FROM nail_after_sale_evidence WHERE tenant_id = #{tenantId} AND id = #{evidenceId}")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailAfterSaleEvidence findEvidence(@Param("tenantId") String tenantId, @Param("evidenceId") Long evidenceId);

    /**
     * Read-only order projection used for the after-sale gates; never written through this mapper.
     * {@code paidTime} 取首次支付成功时间：申请窗口按"付款后 N 天"计算，只有付款的订单才有售后资格。
     */
    @Select("""
        SELECT id, consumer_id AS consumerId, order_status AS orderStatus, payment_status AS paymentStatus,
        fulfillment_status AS fulfillmentStatus, after_sale_status AS afterSaleStatus, total_amount AS totalAmount,
        (SELECT MIN(paid_time) FROM nail_payment_transaction
         WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND status = 'SUCCESS') AS paidTime
        FROM nail_order WHERE tenant_id = #{tenantId} AND id = #{orderId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    OrderContext findOrderContext(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    /** Membership check: a claimed line must belong to the after-sale's own order. */
    @Select("""
        SELECT id FROM nail_order_item WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND id = #{orderItemId}
        """)
    Long findOrderItem(@Param("tenantId") String tenantId, @Param("orderId") Long orderId,
        @Param("orderItemId") Long orderItemId);

    @Select("""
        SELECT * FROM nail_after_sale WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
        ORDER BY id DESC LIMIT #{limit}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailAfterSale> listByConsumer(@Param("tenantId") String tenantId, @Param("consumerId") Long consumerId,
        @Param("limit") int limit);

    /** 运营工作台：按状态筛选分页；计数与 LIMIT 由分页插件处理。 */
    @Select("""
        <script>
        SELECT * FROM nail_after_sale WHERE tenant_id = #{tenantId}
        <if test="status != null"> AND status = #{status}</if>
        ORDER BY id DESC
        </script>
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Page<NailAfterSale> selectPageByStatus(Page<NailAfterSale> page, @Param("tenantId") String tenantId,
        @Param("status") String status);

    /** Open (unresolved) cases on one order, newest first; used by the direct-refund guard. */
    @Select("""
        SELECT * FROM nail_after_sale
        WHERE tenant_id = #{tenantId} AND order_id = #{orderId}
        AND status IN ('APPLIED', 'PROCESSING', 'WAITING_CUSTOMER')
        ORDER BY id DESC
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailAfterSale> listOpenByOrder(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    /** Cross-tenant stale watch: open cases untouched for too long, for operator escalation. */
    @Select("""
        SELECT * FROM nail_after_sale
        WHERE status IN ('APPLIED', 'PROCESSING', 'WAITING_CUSTOMER') AND create_time <= #{before}
        ORDER BY create_time LIMIT #{limit}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailAfterSale> findStaleDue(@Param("before") java.util.Date before, @Param("limit") int limit);

    /** 滞留看板：分页返回超时未办结的售后单，最久的在前；id 兜底保证翻页稳定。 */
    @Select("""
        SELECT * FROM nail_after_sale
        WHERE tenant_id = #{tenantId}
        AND status IN ('APPLIED', 'PROCESSING', 'WAITING_CUSTOMER') AND create_time <= #{before}
        ORDER BY create_time, id
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Page<NailAfterSale> selectPageStale(Page<NailAfterSale> page, @Param("tenantId") String tenantId,
        @Param("before") java.util.Date before);

    @Data
    class OrderContext {
        private Long id;
        private Long consumerId;
        private String orderStatus;
        private String paymentStatus;
        private String fulfillmentStatus;
        private String afterSaleStatus;
        private Long totalAmount;
        private java.util.Date paidTime;
    }
}
