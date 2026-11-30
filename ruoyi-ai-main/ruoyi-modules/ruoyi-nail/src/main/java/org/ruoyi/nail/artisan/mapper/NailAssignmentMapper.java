package org.ruoyi.nail.artisan.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import lombok.Data;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.artisan.domain.NailAssignmentEvent;
import org.ruoyi.nail.artisan.domain.NailOrderAssignment;

import java.util.List;

@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailAssignmentMapper {

    @Select("""
        SELECT * FROM nail_order_assignment WHERE tenant_id = #{tenantId} AND id = #{assignmentId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailOrderAssignment find(@Param("tenantId") String tenantId, @Param("assignmentId") Long assignmentId);

    /** Dispatch replay lookup: the offer request id is unique per (tenant, order). */
    @Select("""
        SELECT * FROM nail_order_assignment WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND offer_request_id = #{requestId}
        """)
    NailOrderAssignment findByOrderAndRequest(@Param("tenantId") String tenantId, @Param("orderId") Long orderId,
        @Param("requestId") String requestId);

    @Select("""
        SELECT MAX(attempt) FROM nail_order_assignment WHERE tenant_id = #{tenantId} AND order_id = #{orderId}
        """)
    Integer maxAttempt(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    @Select("""
        SELECT * FROM nail_order_assignment WHERE tenant_id = #{tenantId} AND order_id = #{orderId} ORDER BY attempt, id
        """)
    List<NailOrderAssignment> listByOrder(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    @Select("""
        SELECT * FROM nail_order_assignment WHERE tenant_id = #{tenantId} AND artisan_id = #{artisanId}
        AND status = 'OFFERED' AND deadline_time > NOW(3) ORDER BY id
        """)
    List<NailOrderAssignment> listPending(@Param("tenantId") String tenantId, @Param("artisanId") Long artisanId);

    @Insert("""
        INSERT INTO nail_order_assignment (id, tenant_id, order_id, artisan_id, attempt, status, offer_request_id,
        offered_time, deadline_time, operator_id)
        VALUES (#{a.id}, #{a.tenantId}, #{a.orderId}, #{a.artisanId}, #{a.attempt}, #{a.status}, #{a.offerRequestId},
        #{a.offeredTime}, #{a.deadlineTime}, #{a.operatorId})
        """)
    int insert(@Param("a") NailOrderAssignment assignment);

    /** CAS on the offer lifecycle; acceptance additionally requires the deadline to still be open. */
    @Update("""
        <script>
        UPDATE nail_order_assignment SET status = #{toStatus}, respond_time = NOW(3)
        <if test="reason != null">, reason = #{reason}</if>
        WHERE tenant_id = #{tenantId} AND id = #{assignmentId} AND status = #{fromStatus}
        <if test="deadlineRequired"> AND deadline_time &gt; NOW(3)</if>
        </script>
        """)
    int casStatus(@Param("tenantId") String tenantId, @Param("assignmentId") Long assignmentId,
        @Param("fromStatus") String fromStatus, @Param("toStatus") String toStatus,
        @Param("reason") String reason, @Param("deadlineRequired") boolean deadlineRequired);

    /** Overdue offers across all tenants; the expiry job owns this transition. */
    @Select("""
        SELECT * FROM nail_order_assignment WHERE status = 'OFFERED' AND deadline_time <= NOW(3) ORDER BY id LIMIT 200
        """)
    List<NailOrderAssignment> findOverdue();

    @Insert("""
        INSERT INTO nail_assignment_event (id, tenant_id, assignment_id, operation, from_status, to_status,
        request_id, reason, operator_type, operator_id)
        VALUES (#{e.id}, #{e.tenantId}, #{e.assignmentId}, #{e.operation}, #{e.fromStatus}, #{e.toStatus},
        #{e.requestId}, #{e.reason}, #{e.operatorType}, #{e.operatorId})
        """)
    int insertEvent(@Param("e") NailAssignmentEvent event);

    @Select("""
        SELECT * FROM nail_assignment_event WHERE tenant_id = #{tenantId} AND assignment_id = #{assignmentId} ORDER BY id
        """)
    List<NailAssignmentEvent> events(@Param("tenantId") String tenantId, @Param("assignmentId") Long assignmentId);

    /** Minimal read-only order projection used to gate dispatch on CONFIRMED + UNASSIGNED. */
    @Select("""
        SELECT id, tenant_id, order_status, fulfillment_status, total_amount FROM nail_order
        WHERE tenant_id = #{tenantId} AND id = #{orderId}
        """)
    DispatchOrder findOrderForDispatch(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    @Data
    class DispatchOrder {
        private Long id;
        private String tenantId;
        private String orderStatus;
        private String fulfillmentStatus;
        private Long totalAmount;
    }
}
