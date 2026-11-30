package org.ruoyi.nail.payment.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.payment.domain.NailPaymentNotification;
import org.ruoyi.nail.payment.domain.NailPaymentOrder;
import org.ruoyi.nail.payment.domain.NailPaymentQueryCandidate;
import org.ruoyi.nail.payment.domain.NailPaymentTransaction;

import java.util.Date;
import java.util.List;

/** Payment order, transaction and callback-ledger SQL against V053; tenant filters are always explicit. */
@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailPaymentMapper {

    @Select("""
        SELECT * FROM nail_payment_order
        WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND pay_request_id = #{payRequestId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailPaymentOrder findOrderByRequest(@Param("tenantId") String tenantId, @Param("orderId") Long orderId,
        @Param("payRequestId") String payRequestId);

    @Select("""
        SELECT * FROM nail_payment_order
        WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND status = 'CREATED'
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailPaymentOrder findActiveOrder(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    /** Locking current read: after a duplicate-key race the REPEATABLE READ snapshot may predate the winner's commit. */
    @Select("""
        SELECT * FROM nail_payment_order
        WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND status = 'CREATED' FOR UPDATE
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailPaymentOrder findActiveOrderForUpdate(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    @Select("""
        SELECT * FROM nail_payment_order WHERE tenant_id = #{tenantId} AND order_id = #{orderId} ORDER BY id DESC LIMIT 1
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailPaymentOrder findLatestOrder(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    @Select("""
        SELECT * FROM nail_payment_order WHERE tenant_id = #{tenantId} AND id = #{id}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailPaymentOrder findById(@Param("tenantId") String tenantId, @Param("id") Long id);

    /** Cross-tenant sweep pick used by the reconciliation job; the mapper skips the tenant interceptor. */
    @Select("""
        SELECT id, tenant_id FROM nail_payment_order
        WHERE status IN ('CREATED','PAYING') AND expire_time > NOW(3) ORDER BY id LIMIT #{limit}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailPaymentQueryCandidate> findPendingSweep(@Param("limit") int limit);

    @Insert("""
        INSERT INTO nail_payment_order (id, tenant_id, order_id, consumer_id, amount, currency, provider,
        prepay_token, status, pay_request_id, expire_time, version)
        VALUES (#{p.id}, #{p.tenantId}, #{p.orderId}, #{p.consumerId}, #{p.amount}, #{p.currency}, #{p.provider},
        #{p.prepayToken}, #{p.status}, #{p.payRequestId}, #{p.expireTime}, 0)
        """)
    int insertOrder(@Param("p") NailPaymentOrder paymentOrder);

    @Update("""
        UPDATE nail_payment_order SET status = 'PAID', paid_time = #{paidTime}, version = version + 1
        WHERE tenant_id = #{tenantId} AND id = #{id} AND status = 'CREATED'
        """)
    int markOrderPaid(@Param("tenantId") String tenantId, @Param("id") Long id, @Param("paidTime") Date paidTime);

    @Select("""
        SELECT * FROM nail_payment_transaction WHERE tenant_id = #{tenantId} AND notify_id = #{notifyId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailPaymentTransaction findTransactionByNotifyId(@Param("tenantId") String tenantId,
        @Param("notifyId") String notifyId);

    @Select("""
        SELECT * FROM nail_payment_transaction
        WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND status = 'SUCCESS' ORDER BY id DESC LIMIT 1
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailPaymentTransaction findTransactionByOrder(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    @Insert("""
        INSERT INTO nail_payment_transaction (id, tenant_id, payment_order_id, order_id, provider, provider_txn_id,
        amount, refunded_amount, status, notify_id, paid_time)
        VALUES (#{t.id}, #{t.tenantId}, #{t.paymentOrderId}, #{t.orderId}, #{t.provider}, #{t.providerTxnId},
        #{t.amount}, #{t.refundedAmount}, #{t.status}, #{t.notifyId}, #{t.paidTime})
        """)
    int insertTransaction(@Param("t") NailPaymentTransaction transaction);

    /** 收款流水（审计用）：按订单过滤或租户级最近流水，均由 id 倒序保证"最新在前"。 */
    @Select("""
        <script>
        SELECT * FROM nail_payment_transaction
        WHERE tenant_id = #{tenantId}
        <if test="orderId != null"> AND order_id = #{orderId} </if>
        ORDER BY id DESC LIMIT #{limit}
        </script>
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailPaymentTransaction> listTransactions(@Param("tenantId") String tenantId,
        @Param("orderId") Long orderId, @Param("limit") int limit);

    @Update("""
        UPDATE nail_payment_transaction SET refunded_amount = refunded_amount + #{amountCents}
        WHERE tenant_id = #{tenantId} AND id = #{transactionId}
        """)
    int addRefundedAmount(@Param("tenantId") String tenantId, @Param("transactionId") Long transactionId,
        @Param("amountCents") Long amountCents);

    @Select("""
        SELECT COALESCE(SUM(amount), 0) FROM nail_payment_transaction
        WHERE tenant_id = #{tenantId} AND status = 'SUCCESS'
        AND paid_time >= #{startTime} AND paid_time < #{endTime}
        """)
    Long sumTransactionAmount(@Param("tenantId") String tenantId,
        @Param("startTime") java.util.Date startTime, @Param("endTime") java.util.Date endTime);

    @Select("""
        SELECT * FROM nail_payment_notification
        WHERE tenant_id = #{tenantId} AND provider = #{provider} AND kind = #{kind} AND notify_id = #{notifyId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailPaymentNotification findNotification(@Param("tenantId") String tenantId, @Param("provider") String provider,
        @Param("kind") String kind, @Param("notifyId") String notifyId);

    @Insert("""
        INSERT INTO nail_payment_notification (id, tenant_id, provider, notify_id, kind, payload, outcome, signature_valid)
        VALUES (#{n.id}, #{n.tenantId}, #{n.provider}, #{n.notifyId}, #{n.kind}, #{n.payload}, #{n.outcome}, #{n.signatureValid})
        """)
    int insertNotification(@Param("n") NailPaymentNotification notification);

    @Update("""
        UPDATE nail_payment_notification SET outcome = #{outcome}
        WHERE tenant_id = #{tenantId} AND id = #{id}
        """)
    int updateNotificationOutcome(@Param("tenantId") String tenantId, @Param("id") Long id,
        @Param("outcome") String outcome);
}
