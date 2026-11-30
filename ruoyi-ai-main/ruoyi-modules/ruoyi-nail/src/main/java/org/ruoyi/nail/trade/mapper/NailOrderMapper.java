package org.ruoyi.nail.trade.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.domain.NailOrderItem;
import org.ruoyi.nail.trade.domain.NailOrderTransition;

import java.util.List;
import java.util.Map;

@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailOrderMapper {

    @Select("""
        SELECT * FROM nail_order WHERE tenant_id = #{tenantId} AND id = #{orderId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailOrder find(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    @Select("""
        SELECT * FROM nail_order WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId} AND create_request_id = #{requestId}
        """)
    NailOrder findByCreateRequest(@Param("tenantId") String tenantId, @Param("consumerId") Long consumerId,
        @Param("requestId") String requestId);

    /** Locking current read: after a duplicate-key race the REPEATABLE READ snapshot may predate the winner's commit. */
    @Select("""
        SELECT * FROM nail_order WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId} AND create_request_id = #{requestId} FOR UPDATE
        """)
    NailOrder findWinnerAfterRace(@Param("tenantId") String tenantId, @Param("consumerId") Long consumerId,
        @Param("requestId") String requestId);

    @Select("""
        SELECT * FROM nail_order WHERE tenant_id = #{tenantId} AND order_no = #{orderNo}
        """)
    NailOrder findByOrderNo(@Param("tenantId") String tenantId, @Param("orderNo") String orderNo);

    @Insert("""
        INSERT INTO nail_order (id, tenant_id, consumer_id, order_no, short_no, order_status, payment_status, fulfillment_status,
        after_sale_status, quote_id, design_version_id, hand_profile_version_id, item_amount, fee_amount, shipping_amount,
        total_amount, currency, design_snapshot, size_snapshot, price_snapshot, address_snapshot, version, create_request_id)
        VALUES (#{o.id}, #{o.tenantId}, #{o.consumerId}, #{o.orderNo}, #{o.shortNo}, #{o.orderStatus}, #{o.paymentStatus},
        #{o.fulfillmentStatus}, #{o.afterSaleStatus}, #{o.quoteId}, #{o.designVersionId}, #{o.handProfileVersionId},
        #{o.itemAmount}, #{o.feeAmount}, #{o.shippingAmount}, #{o.totalAmount}, #{o.currency}, #{o.designSnapshot},
        #{o.sizeSnapshot}, #{o.priceSnapshot}, #{o.addressSnapshot}, 0, #{o.createRequestId})
        """)
    int insert(@Param("o") NailOrder order);

    @Insert("""
        INSERT INTO nail_order_item (id, tenant_id, order_id, sku_id, product_id, name, unit_amount, quantity, amount)
        VALUES (#{i.id}, #{i.tenantId}, #{i.orderId}, #{i.skuId}, #{i.productId}, #{i.name}, #{i.unitAmount}, #{i.quantity}, #{i.amount})
        """)
    int insertItem(@Param("i") NailOrderItem item);

    @Select("""
        SELECT * FROM nail_order_item WHERE tenant_id = #{tenantId} AND order_id = #{orderId} ORDER BY id
        """)
    List<NailOrderItem> items(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    /** Optimistic multi-status CAS; the single mutation path for the four order state dimensions. */
    @Update("""
        <script>
        UPDATE nail_order SET version = version + 1
        <if test="changes.orderStatus != null">, order_status = #{changes.orderStatus}</if>
        <if test="changes.paymentStatus != null">, payment_status = #{changes.paymentStatus}</if>
        <if test="changes.fulfillmentStatus != null">, fulfillment_status = #{changes.fulfillmentStatus}</if>
        <if test="changes.afterSaleStatus != null">, after_sale_status = #{changes.afterSaleStatus}</if>
        <if test="changes.cancelReason != null">, cancel_reason = #{changes.cancelReason}</if>
        <if test="completeTime != null">, complete_time = #{completeTime}</if>
        WHERE tenant_id = #{tenantId} AND id = #{orderId} AND version = #{version}
        <if test="expect.orderStatus != null"> AND order_status = #{expect.orderStatus}</if>
        <if test="expect.paymentStatus != null"> AND payment_status = #{expect.paymentStatus}</if>
        <if test="expect.fulfillmentStatus != null"> AND fulfillment_status = #{expect.fulfillmentStatus}</if>
        <if test="expect.afterSaleStatus != null"> AND after_sale_status = #{expect.afterSaleStatus}</if>
        </script>
        """)
    int cas(@Param("tenantId") String tenantId, @Param("orderId") Long orderId, @Param("version") Integer version,
        @Param("expect") Map<String, String> expect, @Param("changes") Map<String, String> changes,
        @Param("completeTime") java.util.Date completeTime);

    @Insert("""
        INSERT INTO nail_order_transition (id, tenant_id, order_id, request_id, request_hash, operation,
        order_from, order_to, payment_from, payment_to, fulfillment_from, fulfillment_to, aftersale_from, aftersale_to,
        reason, operator_type, operator_id)
        VALUES (#{t.id}, #{t.tenantId}, #{t.orderId}, #{t.requestId}, #{t.requestHash}, #{t.operation},
        #{t.orderFrom}, #{t.orderTo}, #{t.paymentFrom}, #{t.paymentTo}, #{t.fulfillmentFrom}, #{t.fulfillmentTo},
        #{t.aftersaleFrom}, #{t.aftersaleTo}, #{t.reason}, #{t.operatorType}, #{t.operatorId})
        """)
    int insertTransition(@Param("t") NailOrderTransition transition);

    /**
     * 支付成功时的承诺快照：只在还没有承诺时间时写入（首次写入生效），因此 outbox/回调重放
     * 不会把承诺时间往后推。返回 0 表示"已有承诺或订单不存在"，两种情况都不需要补偿。
     */
    @Update("""
        UPDATE nail_order SET promised_ship_time = #{promisedShipTime}, promised_ship_source = 'SLA',
        version = version + 1
        WHERE tenant_id = #{tenantId} AND id = #{orderId} AND promised_ship_time IS NULL
        """)
    int markPromisedShipTime(@Param("tenantId") String tenantId, @Param("orderId") Long orderId,
        @Param("promisedShipTime") java.util.Date promisedShipTime);

    /** 管理端人工覆盖：无条件改写并标记来源 MANUAL；原因与操作人由调用方写入订单审计。 */
    @Update("""
        UPDATE nail_order SET promised_ship_time = #{promisedShipTime}, promised_ship_source = 'MANUAL',
        version = version + 1
        WHERE tenant_id = #{tenantId} AND id = #{orderId}
        """)
    int overridePromisedShipTime(@Param("tenantId") String tenantId, @Param("orderId") Long orderId,
        @Param("promisedShipTime") java.util.Date promisedShipTime);

    @Select("""
        SELECT order_id FROM nail_order_transition
        WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND request_id = #{requestId} AND operation = #{operation}
        """)
    Long findTransition(@Param("tenantId") String tenantId, @Param("orderId") Long orderId,
        @Param("requestId") String requestId, @Param("operation") String operation);

    @Select("""
        SELECT * FROM nail_order_transition WHERE tenant_id = #{tenantId} AND order_id = #{orderId} ORDER BY id
        """)
    List<NailOrderTransition> timeline(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    /**
     * 管理端订单列表：status 可选（null = 不限状态），overdueUnshipped 为 true 时叠加"逾期未发货"过滤，
     * 两者是可组合的 AND，因此调用方既能只看逾期、也能看"某个状态里的逾期"。计数与 LIMIT 由分页插件处理，
     * ORDER BY id DESC 落在唯一主键上，保证翻页过程中顺序稳定。
     *
     * <p>逾期口径与看板待办块一致（见 {@code NailDashboardMapper#selectTodo}）：承诺发货时间非空、
     * 库内 {@code NOW(3)} 逐时刻比较（严格小于，当天到期的订单不算逾期）、仍是"欠交付"的已收款订单
     * （payment_status 属于 PAID/PART_REFUNDED；退款中与已全额退款不算）、订单未取消、且没有运单行
     * （V056 保证一单一运单）。
     *
     * <p>承诺时间在库内比较，不下发 Java 时间参数：Date 参数会经 JDBC 会话时区换算，跨时区部署会把
     * 边界整体平移。该过滤复用 V065 的 {@code idx_order_promised_ship(tenant_id, promised_ship_time)}
     * 做前缀范围扫描，运单存在性走 {@code uk_shipment_order(tenant_id, order_id)}，无需新增索引。
     */
    @Select("""
        <script>
        SELECT * FROM nail_order
        WHERE tenant_id = #{tenantId}
        <if test="status != null"> AND order_status = #{status}</if>
        <if test="overdueUnshipped">
          AND promised_ship_time IS NOT NULL AND promised_ship_time &lt; NOW(3)
          AND payment_status IN ('PAID','PART_REFUNDED')
          AND order_status &lt;&gt; 'CANCELLED'
          AND NOT EXISTS (SELECT 1 FROM nail_shipment s
                          WHERE s.tenant_id = nail_order.tenant_id AND s.order_id = nail_order.id)
        </if>
        ORDER BY id DESC
        </script>
        """)
    Page<NailOrder> selectPageOrders(Page<NailOrder> page, @Param("tenantId") String tenantId,
        @Param("status") String status, @Param("overdueUnshipped") boolean overdueUnshipped);

    @Select("""
        SELECT * FROM nail_order WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId} ORDER BY id DESC LIMIT #{limit}
        """)
    List<NailOrder> listByConsumer(@Param("tenantId") String tenantId, @Param("consumerId") Long consumerId, @Param("limit") int limit);

    /** 取消待支付订单后原子回补对应 SKU 库存。 */
    @Update("""
        UPDATE nail_product_sku
        SET stock_quantity = stock_quantity + #{qty}, update_time = NOW()
        WHERE tenant_id = #{tenantId} AND id = #{skuId} AND del_flag = '0'
        """)
    int restoreSkuStock(@Param("tenantId") String tenantId, @Param("skuId") Long skuId, @Param("qty") int qty);

    /** 扫描超时未支付的真实消费者订单（跳过小于 1e18 的演示种子订单）。 */
    @Select("""
        SELECT * FROM nail_order
        WHERE order_status = 'PENDING_PAYMENT' AND payment_status = 'UNPAID'
          AND id > 1000000000000000000
          AND create_time < DATE_SUB(NOW(3), INTERVAL #{minutes} MINUTE)
        ORDER BY id ASC LIMIT #{limit}
        """)
    List<NailOrder> findExpiredPendingOrders(@Param("minutes") int minutes, @Param("limit") int limit);
}
