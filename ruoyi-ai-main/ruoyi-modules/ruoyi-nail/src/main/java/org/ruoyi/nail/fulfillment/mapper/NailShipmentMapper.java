package org.ruoyi.nail.fulfillment.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.fulfillment.domain.NailLogisticsEvent;
import org.ruoyi.nail.fulfillment.domain.NailShipment;

import java.util.List;

@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailShipmentMapper {

    @Select("""
        SELECT * FROM nail_shipment WHERE tenant_id = #{tenantId} AND id = #{shipmentId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailShipment find(@Param("tenantId") String tenantId, @Param("shipmentId") Long shipmentId);

    @Select("""
        SELECT * FROM nail_shipment WHERE tenant_id = #{tenantId} AND order_id = #{orderId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailShipment findByOrder(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    @Select("""
        SELECT * FROM nail_shipment WHERE tenant_id = #{tenantId} AND carrier_code = #{carrierCode} AND tracking_no = #{trackingNo}
        """)
    NailShipment findByTracking(@Param("tenantId") String tenantId, @Param("carrierCode") String carrierCode,
        @Param("trackingNo") String trackingNo);

    @Insert("""
        INSERT INTO nail_shipment (id, tenant_id, order_id, carrier_code, tracking_no, status, ship_request_id,
        shipped_time, auto_confirm_deadline, operator_id)
        VALUES (#{s.id}, #{s.tenantId}, #{s.orderId}, #{s.carrierCode}, #{s.trackingNo}, #{s.status},
        #{s.shipRequestId}, #{s.shippedTime}, #{s.autoConfirmDeadline}, #{s.operatorId})
        """)
    int insert(@Param("s") NailShipment shipment);

    /** CAS SHIPPED->DELIVERED stamps delivered_time; rows==0 means another path already completed it. */
    @Update("""
        <script>
        UPDATE nail_shipment SET status = #{toStatus}
        <if test="stampDelivered">, delivered_time = NOW(3)</if>
        WHERE tenant_id = #{tenantId} AND id = #{shipmentId} AND status = #{fromStatus}
        </script>
        """)
    int casStatus(@Param("tenantId") String tenantId, @Param("shipmentId") Long shipmentId,
        @Param("fromStatus") String fromStatus, @Param("toStatus") String toStatus,
        @Param("stampDelivered") boolean stampDelivered);

    /** Shipments past their auto-confirm deadline, across tenants; the auto-receive job owns this. */
    @Select("""
        SELECT * FROM nail_shipment WHERE status = 'SHIPPED' AND auto_confirm_deadline <= NOW(3) ORDER BY id LIMIT 200
        """)
    List<NailShipment> findAutoReceiveDue();

    @Insert("""
        INSERT INTO nail_logistics_event (id, tenant_id, shipment_id, event_time, status, description, event_hash)
        VALUES (#{e.id}, #{e.tenantId}, #{e.shipmentId}, #{e.eventTime}, #{e.status}, #{e.description}, #{e.eventHash})
        """)
    int insertEvent(@Param("e") NailLogisticsEvent event);

    @Select("""
        SELECT * FROM nail_logistics_event WHERE tenant_id = #{tenantId} AND shipment_id = #{shipmentId}
        AND event_hash = #{eventHash}
        """)
    NailLogisticsEvent findEventByHash(@Param("tenantId") String tenantId, @Param("shipmentId") Long shipmentId,
        @Param("eventHash") String eventHash);

    @Select("""
        SELECT * FROM nail_logistics_event WHERE tenant_id = #{tenantId} AND shipment_id = #{shipmentId} ORDER BY id
        """)
    List<NailLogisticsEvent> listEvents(@Param("tenantId") String tenantId, @Param("shipmentId") Long shipmentId);
}
