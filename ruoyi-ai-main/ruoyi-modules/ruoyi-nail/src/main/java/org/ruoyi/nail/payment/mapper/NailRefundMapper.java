package org.ruoyi.nail.payment.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.payment.domain.NailReconciliationRecord;
import org.ruoyi.nail.payment.domain.NailRefundOrder;
import org.ruoyi.nail.payment.domain.NailRefundTransition;
import org.ruoyi.nail.payment.domain.ReconciliationCandidate;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;

/** Refund order and reconciliation SQL against V053; tenant filters are always explicit. */
@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailRefundMapper {

    @Select("""
        SELECT * FROM nail_refund_order
        WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND refund_request_id = #{refundRequestId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailRefundOrder findByRequest(@Param("tenantId") String tenantId, @Param("orderId") Long orderId,
        @Param("refundRequestId") String refundRequestId);

    /** Locking current read used after a duplicate-key race to surface the winning refund row. */
    @Select("""
        SELECT * FROM nail_refund_order
        WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND refund_request_id = #{refundRequestId} FOR UPDATE
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailRefundOrder findByRequestForUpdate(@Param("tenantId") String tenantId, @Param("orderId") Long orderId,
        @Param("refundRequestId") String refundRequestId);

    @Insert("""
        INSERT INTO nail_refund_order (id, tenant_id, order_id, transaction_id, refund_no, amount, status, reason,
        refund_request_id, operator_type, operator_id, after_sale_id, attempt_count, next_attempt_time)
        VALUES (#{r.id}, #{r.tenantId}, #{r.orderId}, #{r.transactionId}, #{r.refundNo}, #{r.amount}, #{r.status},
        #{r.reason}, #{r.refundRequestId}, #{r.operatorType}, #{r.operatorId}, #{r.afterSaleId}, #{r.attemptCount},
        #{r.nextAttemptTime})
        """)
    int insert(@Param("r") NailRefundOrder refund);

    @Select("""
        SELECT * FROM nail_refund_order WHERE tenant_id = #{tenantId} AND id = #{id}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailRefundOrder findById(@Param("tenantId") String tenantId, @Param("id") Long id);

    /** Cross-tenant recovery candidates: durable APPLYING rows whose retry window has opened. */
    @Select("""
        SELECT * FROM nail_refund_order
        WHERE status = 'APPLYING' AND (next_attempt_time IS NULL OR next_attempt_time <= NOW(3))
        ORDER BY id LIMIT #{limit}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailRefundOrder> findRecovering(@Param("limit") int limit);

    @Select("""
        SELECT * FROM nail_refund_order WHERE tenant_id = #{tenantId} AND order_id = #{orderId}
        ORDER BY id DESC LIMIT #{limit}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailRefundOrder> listByOrder(@Param("tenantId") String tenantId, @Param("orderId") Long orderId,
        @Param("limit") int limit);

    @Select("""
        SELECT * FROM nail_refund_order WHERE tenant_id = #{tenantId} ORDER BY id DESC LIMIT #{limit}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailRefundOrder> listRecent(@Param("tenantId") String tenantId, @Param("limit") int limit);

    /** Bounded-retry bookkeeping; only APPLYING rows can be rescheduled (settled/failed stay put). */
    @Update("""
        UPDATE nail_refund_order SET attempt_count = #{attemptCount}, next_attempt_time = #{nextAttemptTime}
        WHERE tenant_id = #{tenantId} AND id = #{id} AND status = 'APPLYING'
        """)
    int markRetry(@Param("tenantId") String tenantId, @Param("id") Long id,
        @Param("attemptCount") int attemptCount, @Param("nextAttemptTime") Date nextAttemptTime);

    @Insert("""
        INSERT INTO nail_refund_transition (id, tenant_id, refund_id, from_status, to_status, operation,
        request_id, operator_type, operator_id, detail)
        VALUES (#{t.id}, #{t.tenantId}, #{t.refundId}, #{t.fromStatus}, #{t.toStatus}, #{t.operation},
        #{t.requestId}, #{t.operatorType}, #{t.operatorId}, #{t.detail})
        """)
    int insertTransition(@Param("t") NailRefundTransition transition);

    @Update("""
        UPDATE nail_refund_order SET status = 'SUCCESS', provider_refund_id = #{providerRefundId},
        settled_time = #{settledTime}, version = version + 1
        WHERE tenant_id = #{tenantId} AND id = #{id} AND status = 'APPLYING'
        """)
    int markSuccess(@Param("tenantId") String tenantId, @Param("id") Long id,
        @Param("providerRefundId") String providerRefundId, @Param("settledTime") java.util.Date settledTime);

    @Update("""
        UPDATE nail_refund_order SET status = 'FAILED', version = version + 1
        WHERE tenant_id = #{tenantId} AND id = #{id} AND status = 'APPLYING'
        """)
    int markFailed(@Param("tenantId") String tenantId, @Param("id") Long id);

    @Select("""
        SELECT * FROM nail_reconciliation_record WHERE tenant_id = #{tenantId} AND biz_date = #{bizDate} ORDER BY provider
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailReconciliationRecord> listReconciliations(@Param("tenantId") String tenantId,
        @Param("bizDate") LocalDate bizDate);

    @Select("""
        SELECT * FROM nail_reconciliation_record
        WHERE tenant_id = #{tenantId} AND biz_date = #{bizDate} AND provider = #{provider}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailReconciliationRecord findReconciliation(@Param("tenantId") String tenantId, @Param("bizDate") LocalDate bizDate,
        @Param("provider") String provider);

    @Insert("""
        INSERT INTO nail_reconciliation_record (id, tenant_id, biz_date, provider, expected_amount, actual_amount,
        diff_amount, status, detail)
        VALUES (#{r.id}, #{r.tenantId}, #{r.bizDate}, #{r.provider}, #{r.expectedAmount}, #{r.actualAmount},
        #{r.diffAmount}, #{r.status}, #{r.detail})
        """)
    int insertReconciliation(@Param("r") NailReconciliationRecord record);

    @Update("""
        UPDATE nail_reconciliation_record SET expected_amount = #{r.expectedAmount}, actual_amount = #{r.actualAmount},
        diff_amount = #{r.diffAmount}, status = #{r.status}, detail = #{r.detail}
        WHERE tenant_id = #{r.tenantId} AND biz_date = #{r.bizDate} AND provider = #{r.provider}
        """)
    int updateReconciliation(@Param("r") NailReconciliationRecord record);

    /** (tenant, provider) scopes with settled transactions inside the business-day window. */
    @Select("""
        SELECT t.tenant_id AS tenant_id, t.provider AS provider
        FROM nail_payment_transaction t
        WHERE t.status = 'SUCCESS' AND t.paid_time >= #{startTime} AND t.paid_time < #{endTime}
        GROUP BY t.tenant_id, t.provider
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<ReconciliationCandidate> findReconCandidates(@Param("startTime") Date startTime,
        @Param("endTime") Date endTime);
}
