package org.ruoyi.nail.dashboard.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Date;

@Mapper
@InterceptorIgnore(tenantLine = "true")
public interface NailDashboardMapper {

    @Select("""
        WITH ranked_inbound AS (
            SELECT m.id, m.conversation_id, m.received_time,
                   ROW_NUMBER() OVER (
                       PARTITION BY m.conversation_id ORDER BY m.received_time, m.id
                   ) AS row_num
            FROM nail_channel_message m
            WHERE m.tenant_id = #{tenantId} AND m.direction = 'INBOUND'
              AND m.conversation_id IS NOT NULL
              AND m.received_time >= #{startTime} AND m.received_time < #{endTime}
        ),
        first_inbound AS (
            SELECT id, conversation_id, received_time
            FROM ranked_inbound
            WHERE row_num = 1
        ),
        first_reply AS (
            SELECT fi.conversation_id, fi.received_time AS first_inbound_time,
                   MIN(reply.sent_time) AS first_reply_time
            FROM first_inbound fi
            JOIN nail_channel_message reply
              ON reply.tenant_id = #{tenantId}
             AND reply.conversation_id = fi.conversation_id
             AND reply.direction = 'OUTBOUND'
             AND reply.processed_status = 'SENT'
             AND reply.sent_time >= fi.received_time
            GROUP BY fi.conversation_id, fi.received_time
        ),
        first_ai_reply AS (
            SELECT fi.conversation_id, fi.received_time AS first_inbound_time,
                   MIN(reply.sent_time) AS first_reply_time
            FROM first_inbound fi
            JOIN nail_channel_message reply
              ON reply.tenant_id = #{tenantId}
             AND reply.reply_to_message_id = fi.id
             AND reply.direction = 'OUTBOUND'
             AND reply.processed_status = 'SENT'
             AND reply.sent_time >= fi.received_time
            GROUP BY fi.conversation_id, fi.received_time
        )
        SELECT
            (SELECT COUNT(DISTINCT COALESCE(CAST(m.conversation_id AS CHAR(64)),
                CONCAT('external:', m.channel_code, ':', m.external_user_id)))
             FROM nail_channel_message m
             WHERE m.tenant_id = #{tenantId} AND m.direction = 'INBOUND'
               AND m.received_time >= #{startTime} AND m.received_time < #{endTime})
                AS `consultationCount`,
            (SELECT COUNT(*) FROM first_reply) AS `respondedConversationCount`,
            COALESCE((SELECT ROUND(AVG(TIMESTAMPDIFF(MICROSECOND, first_inbound_time,
                first_reply_time)) / 1000000, 3) FROM first_reply), 0) AS `averageResponseSeconds`,
            COALESCE((SELECT SUM(CASE WHEN TIMESTAMPDIFF(MICROSECOND, first_inbound_time,
                first_reply_time) <= 30000000 THEN 1 ELSE 0 END) FROM first_ai_reply), 0)
                AS `aiRespondedWithin30SecondsCount`
        """)
    ReceptionRow selectReception(@Param("tenantId") String tenantId,
                                  @Param("startTime") Date startTime,
                                  @Param("endTime") Date endTime);

    @Select("""
        WITH consulting_customers AS (
            SELECT DISTINCT customer.id AS customer_id
            FROM nail_channel_message message
            JOIN nail_customer_profile customer
              ON customer.tenant_id = #{tenantId}
             AND customer.channel_user_id = message.channel_user_id
             AND customer.del_flag = '0'
            WHERE message.tenant_id = #{tenantId} AND message.direction = 'INBOUND'
              AND message.received_time >= #{startTime} AND message.received_time < #{endTime}
        ),
        booked_customers AS (
            SELECT DISTINCT consulted.customer_id
            FROM consulting_customers consulted
            JOIN nail_appointment appointment
              ON appointment.tenant_id = #{tenantId}
             AND appointment.customer_id = consulted.customer_id
             AND appointment.del_flag = '0'
             AND appointment.create_time >= #{startTime} AND appointment.create_time < #{endTime}
        )
        SELECT (SELECT COUNT(*) FROM consulting_customers) AS `consultationCustomerCount`,
               (SELECT COUNT(*) FROM booked_customers) AS `bookedConsultationCustomerCount`
        """)
    ConversionRow selectConversion(@Param("tenantId") String tenantId,
                                   @Param("startTime") Date startTime,
                                   @Param("endTime") Date endTime);

    @Select("""
        SELECT COUNT(*) AS `appointmentCount`,
               COALESCE(SUM(CASE WHEN status IN ('PENDING_CONFIRM','BOOKED') THEN 1 ELSE 0 END), 0)
                   AS `pendingOrBookedCount`,
               COALESCE(SUM(CASE WHEN status = 'CHECKED_IN' THEN 1 ELSE 0 END), 0) AS `checkedInCount`,
               COALESCE(SUM(CASE WHEN status = 'NO_SHOW' THEN 1 ELSE 0 END), 0) AS `noShowCount`,
               COALESCE(SUM(CASE WHEN status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS `cancelledCount`
        FROM nail_appointment
        WHERE tenant_id = #{tenantId} AND del_flag = '0'
          AND appointment_time >= #{startTime} AND appointment_time < #{endTime}
        """)
    AppointmentRow selectAppointments(@Param("tenantId") String tenantId,
                                      @Param("startTime") Date startTime,
                                      @Param("endTime") Date endTime);

    @Select("""
        WITH first_visits AS (
            SELECT customer_id, MIN(checkin_time) AS first_visit_time
            FROM nail_checkin
            WHERE tenant_id = #{tenantId}
            GROUP BY customer_id
            HAVING MIN(checkin_time) >= #{startTime} AND MIN(checkin_time) < #{endTime}
        )
        SELECT COUNT(*) AS `newArrivalCount`,
               COALESCE(SUM(CASE WHEN channel_user.channel_code = 'WECOM' THEN 1 ELSE 0 END), 0)
                   AS `wecomNewCustomerCount`
        FROM first_visits visit
        LEFT JOIN nail_customer_profile customer
          ON customer.tenant_id = #{tenantId} AND customer.id = visit.customer_id
         AND customer.del_flag = '0'
        LEFT JOIN nail_channel_user channel_user
          ON channel_user.tenant_id = #{tenantId} AND channel_user.id = customer.channel_user_id
         AND channel_user.del_flag = '0'
        """)
    RetentionRow selectRetention(@Param("tenantId") String tenantId,
                                 @Param("startTime") Date startTime,
                                 @Param("endTime") Date endTime);

    @Select("""
        SELECT COALESCE(SUM(amount_cent), 0) AS `amountCent`,
               COUNT(DISTINCT customer_id) AS `customerCount`,
               COUNT(*) AS `transactionCount`
        FROM nail_consume_log
        WHERE tenant_id = #{tenantId}
          AND consumed_time >= #{startTime} AND consumed_time < #{endTime}
        """)
    SpendRow selectSpend(@Param("tenantId") String tenantId,
                         @Param("startTime") Date startTime,
                         @Param("endTime") Date endTime);

    @Select("""
        SELECT COUNT(*) AS `reviewableResultCount`,
               COALESCE(SUM(CASE WHEN review_status = 'ADOPTED' THEN 1 ELSE 0 END), 0)
                   AS `adoptedResultCount`
        FROM nail_creation_result
        WHERE tenant_id = #{tenantId} AND del_flag = '0'
          AND review_status IN ('PENDING','ADOPTED','REJECTED')
          AND create_time >= #{startTime} AND create_time < #{endTime}
        """)
    CreationRow selectCreation(@Param("tenantId") String tenantId,
                               @Param("startTime") Date startTime,
                               @Param("endTime") Date endTime);

    /**
     * 待办块：这几项都是"当前时点尚未消解的存量"，因此不按 overview 的日期区间过滤。
     *
     * <p><b>逾期未发货口径（{@code overdueUnshippedCount}）</b>——订单仍欠交付且承诺发货时点已过：
     * <ul>
     *   <li><b>时间基准</b>：由 Java 传入的同一个 {@code now} 逐时刻比较（严格小于），不按日期取整——
     *       当天到期的订单不算逾期；与准时发货率同样按 {@code promised_ship_time} 时点比较，口径一致。</li>
     *   <li><b>时区</b>：{@code promised_ship_time} 由 Java 写入，比较基准也由 Java 传入，
     *       两端走同一条 JDBC 会话时区换算路径；不用库内 {@code NOW(3)}，否则应用与库时区不一致时
     *       边界会整体平移。</li>
     *   <li><b>已支付</b>：{@code payment_status IN ('PAID','PART_REFUNDED')}，即"当前仍欠交付"的已收款订单；
     *       退款中（REFUNDING）与已全额退款（REFUNDED，退款结清时订单转为 CLOSED）不再需要交付，不计入。
     *       注意这与支付转化率的"曾支付"口径<b>故意不同</b>，后者包含退款态。</li>
     *   <li><b>未发货</b>：不存在运单行（V056 保证一单一运单，{@code uk_shipment_order} 唯一）。
     *       取运单事实而非 {@code fulfillment_status}：两者在同一事务写入、正常情况一致，
     *       但事实表不会因派生状态漂移而漏报。</li>
     *   <li><b>已取消</b>：{@code order_status <> 'CANCELLED'}——取消后的承诺不再产生交付义务。</li>
     *   <li><b>承诺日为空</b>：{@code promised_ship_time IS NOT NULL}——没有承诺就无从判定逾期，
     *       既不计入逾期也不计入准时（与准时发货率的 uncoveredOrderCount 同一态度）。</li>
     * </ul>
     */
    @Select("""
        SELECT
            (SELECT COUNT(*) FROM nail_handoff_task
             WHERE tenant_id = #{tenantId} AND status IN ('OPEN','ASSIGNED')) AS `openHandoffCount`,
            (SELECT COUNT(*) FROM nail_channel_message
             WHERE tenant_id = #{tenantId} AND direction = 'INBOUND'
               AND processed_status IN ('PENDING','PROCESSING','FAILED')) AS `receptionBacklogCount`,
            (SELECT COUNT(*) FROM nail_touch_task
             WHERE tenant_id = #{tenantId} AND status = 'FAILED') AS `failedTouchTaskCount`,
            (SELECT COUNT(*) FROM nail_creation_task
             WHERE tenant_id = #{tenantId} AND status = 'FAILED') AS `failedCreationTaskCount`,
            (SELECT COUNT(*) FROM nail_knowledge_entry
             WHERE tenant_id = #{tenantId} AND del_flag = '0' AND vector_status = 'FAILED')
                AS `failedKnowledgeIndexCount`,
            (SELECT COUNT(*) FROM nail_order o
             WHERE o.tenant_id = #{tenantId}
               AND o.promised_ship_time IS NOT NULL AND o.promised_ship_time < #{now}
               AND o.payment_status IN ('PAID','PART_REFUNDED')
               AND o.order_status <> 'CANCELLED'
               AND NOT EXISTS (SELECT 1 FROM nail_shipment s
                               WHERE s.tenant_id = o.tenant_id AND s.order_id = o.id))
                AS `overdueUnshippedCount`
        """)
    TodoRow selectTodo(@Param("tenantId") String tenantId, @Param("now") Date now);

    // ---------- 交易域指标（F12） ----------
    // 这些表的时间列由 NOW(3) 写入，所以区间直接把 LocalDate 交给 MySQL 比较（左闭右开），
    // 不做 Java 侧时区换算：换算会在服务端与数据库时区不一致时把整段数据平移。

    @Select("""
        SELECT COUNT(*) AS `invocationCount`,
               COALESCE(SUM(CASE WHEN state = 'SUCCEEDED' THEN 1 ELSE 0 END), 0) AS `succeededCount`,
               COALESCE(ROUND(AVG(duration_ms), 0), 0) AS `averageDurationMs`,
               COALESCE(SUM(estimated_cost_cent), 0) AS `estimatedCostCent`
        FROM nail_design_ai_call
        WHERE tenant_id = #{tenantId}
          AND start_time >= #{startDate} AND start_time < #{endDateExclusive}
        """)
    TradeDesignRow selectTradeDesignGeneration(@Param("tenantId") String tenantId,
                                               @Param("startDate") LocalDate startDate,
                                               @Param("endDateExclusive") LocalDate endDateExclusive);

    /** 设计确认率：区间内产生的设计版本中，文化+工艺均通过并确认的比例。 */
    @Select("""
        SELECT COUNT(*) AS `totalCount`,
               COALESCE(SUM(CASE WHEN confirmed_time IS NOT NULL THEN 1 ELSE 0 END), 0) AS `matchedCount`
        FROM nail_design_version
        WHERE tenant_id = #{tenantId}
          AND create_time >= #{startDate} AND create_time < #{endDateExclusive}
        """)
    TradeRatioRow selectTradeDesignConfirmation(@Param("tenantId") String tenantId,
                                                @Param("startDate") LocalDate startDate,
                                                @Param("endDateExclusive") LocalDate endDateExclusive);

    /** 支付转化率：区间内创建的订单中，已收款（含后续退款状态，退款不改变"曾支付"事实）的比例。 */
    @Select("""
        SELECT COUNT(*) AS `totalCount`,
               COALESCE(SUM(CASE WHEN payment_status IN ('PAID','REFUNDING','PART_REFUNDED','REFUNDED')
                   THEN 1 ELSE 0 END), 0) AS `matchedCount`
        FROM nail_order
        WHERE tenant_id = #{tenantId}
          AND create_time >= #{startDate} AND create_time < #{endDateExclusive}
        """)
    TradeRatioRow selectTradePaymentConversion(@Param("tenantId") String tenantId,
                                               @Param("startDate") LocalDate startDate,
                                               @Param("endDateExclusive") LocalDate endDateExclusive);

    /** 派单时长：区间内被技师接单的派单，从派发到响应的平均秒数。 */
    @Select("""
        SELECT COUNT(*) AS `sampleCount`,
               COALESCE(ROUND(AVG(TIMESTAMPDIFF(SECOND, offered_time, respond_time)), 0), 0) AS `averageSeconds`
        FROM nail_order_assignment
        WHERE tenant_id = #{tenantId} AND status = 'ACCEPTED' AND respond_time IS NOT NULL
          AND respond_time >= #{startDate} AND respond_time < #{endDateExclusive}
        """)
    TradeDurationRow selectTradeAssignmentAcceptance(@Param("tenantId") String tenantId,
                                                     @Param("startDate") LocalDate startDate,
                                                     @Param("endDateExclusive") LocalDate endDateExclusive);

    /** 制作周期：区间内发出的运单，从首次支付成功到发货的平均秒数（只统计"先付后发"的样本）。 */
    @Select("""
        SELECT COUNT(*) AS `sampleCount`,
               COALESCE(ROUND(AVG(TIMESTAMPDIFF(SECOND, paid.paid_time, shipment.shipped_time)), 0), 0)
                   AS `averageSeconds`
        FROM nail_shipment shipment
        JOIN (
            SELECT order_id, MIN(paid_time) AS paid_time
            FROM nail_payment_transaction
            WHERE tenant_id = #{tenantId} AND status = 'SUCCESS'
            GROUP BY order_id
        ) paid ON paid.order_id = shipment.order_id
        WHERE shipment.tenant_id = #{tenantId}
          AND shipment.shipped_time >= #{startDate} AND shipment.shipped_time < #{endDateExclusive}
          AND paid.paid_time <= shipment.shipped_time
        """)
    TradeDurationRow selectTradeProductionCycle(@Param("tenantId") String tenantId,
                                                @Param("startDate") LocalDate startDate,
                                                @Param("endDateExclusive") LocalDate endDateExclusive);

    /**
     * 质检一次通过率：以"生产任务"为单位，看首轮质检（该任务最小 round）是否为 PASS。
     * 同一 (task,round) 可能因重放存在多行，故按 task 去重计数。
     */
    @Select("""
        SELECT COUNT(DISTINCT inspection.task_id) AS `totalCount`,
               COUNT(DISTINCT CASE WHEN inspection.result = 'PASS' THEN inspection.task_id END)
                   AS `matchedCount`
        FROM nail_quality_inspection inspection
        JOIN (
            SELECT task_id, MIN(round) AS first_round
            FROM nail_quality_inspection
            WHERE tenant_id = #{tenantId}
              AND create_time >= #{startDate} AND create_time < #{endDateExclusive}
            GROUP BY task_id
        ) first ON first.task_id = inspection.task_id AND first.first_round = inspection.round
        WHERE inspection.tenant_id = #{tenantId}
        """)
    TradeRatioRow selectTradeQualityFirstPass(@Param("tenantId") String tenantId,
                                              @Param("startDate") LocalDate startDate,
                                              @Param("endDateExclusive") LocalDate endDateExclusive);

    /** 区间内实收金额（渠道成功交易），作为退款率的分母。 */
    @Select("""
        SELECT COALESCE(SUM(amount), 0)
        FROM nail_payment_transaction
        WHERE tenant_id = #{tenantId} AND status = 'SUCCESS'
          AND paid_time >= #{startDate} AND paid_time < #{endDateExclusive}
        """)
    Long selectTradePaidAmountCent(@Param("tenantId") String tenantId,
                                   @Param("startDate") LocalDate startDate,
                                   @Param("endDateExclusive") LocalDate endDateExclusive);

    /**
     * 区间内渠道确认结算的退款金额（现金口径）。这些退款可能来自往期收款的订单，
     * 所以它会与"本期实收"错期，只能作为现金流参考，不能当退款率的分子。
     */
    @Select("""
        SELECT COALESCE(SUM(amount), 0)
        FROM nail_refund_order
        WHERE tenant_id = #{tenantId} AND status = 'SUCCESS'
          AND settled_time >= #{startDate} AND settled_time < #{endDateExclusive}
        """)
    Long selectTradeSettledRefundAmountCent(@Param("tenantId") String tenantId,
                                            @Param("startDate") LocalDate startDate,
                                            @Param("endDateExclusive") LocalDate endDateExclusive);

    /**
     * 退款率的分子（同口径）：退款的归属期不看结算时间，而看它对应那笔收款的 paid_time，
     * 因此分子分母都落在"本期收到的钱"上，比率不会因为往期订单在本期退款而超过 100%。
     */
    @Select("""
        SELECT COALESCE(SUM(refund.amount), 0)
        FROM nail_refund_order refund
        JOIN nail_payment_transaction paid
          ON paid.tenant_id = refund.tenant_id AND paid.id = refund.transaction_id
        WHERE refund.tenant_id = #{tenantId} AND refund.status = 'SUCCESS'
          AND paid.status = 'SUCCESS'
          AND paid.paid_time >= #{startDate} AND paid.paid_time < #{endDateExclusive}
        """)
    Long selectTradeAttributedRefundAmountCent(@Param("tenantId") String tenantId,
                                               @Param("startDate") LocalDate startDate,
                                               @Param("endDateExclusive") LocalDate endDateExclusive);

    /**
     * 售后率：分子是区间内发起过售后的订单数，分母是区间内已收款的订单数。
     * 这是"当期发生"口径——售后的观察窗按发起时间截断，不等同于同一批订单的售后比例；
     * 要做同批次口径必须由业务先定义观察窗（付款后 N 天），否则分母不可追溯。
     */
    @Select("""
        SELECT
            (SELECT COUNT(DISTINCT order_id) FROM nail_payment_transaction
             WHERE tenant_id = #{tenantId} AND status = 'SUCCESS'
               AND paid_time >= #{startDate} AND paid_time < #{endDateExclusive}) AS `totalCount`,
            (SELECT COUNT(DISTINCT order_id) FROM nail_after_sale
             WHERE tenant_id = #{tenantId}
               AND create_time >= #{startDate} AND create_time < #{endDateExclusive}) AS `matchedCount`
        """)
    TradeRatioRow selectTradeAfterSale(@Param("tenantId") String tenantId,
                                       @Param("startDate") LocalDate startDate,
                                       @Param("endDateExclusive") LocalDate endDateExclusive);

    /**
     * 准时发货率：以"区间内已发货的订单"为单位（V056 保证一单一运单），
     * 分子是 shipped_time ≤ promised_ship_time 的订单，分母只含<b>有承诺时间</b>的订单。
     * 没有承诺时间的订单单独计入 uncoveredCount：它们既不能算准时也不能算超时，
     * 混进分母会把"没承诺"洗成"很准时"。
     */
    @Select("""
        SELECT
            COALESCE(SUM(CASE WHEN o.promised_ship_time IS NOT NULL THEN 1 ELSE 0 END), 0) AS `totalCount`,
            COALESCE(SUM(CASE WHEN o.promised_ship_time IS NOT NULL
                AND s.shipped_time <= o.promised_ship_time THEN 1 ELSE 0 END), 0) AS `matchedCount`,
            COALESCE(SUM(CASE WHEN o.promised_ship_time IS NULL THEN 1 ELSE 0 END), 0) AS `uncoveredCount`
        FROM nail_shipment s
        JOIN nail_order o ON o.tenant_id = s.tenant_id AND o.id = s.order_id
        WHERE s.tenant_id = #{tenantId}
          AND s.shipped_time >= #{startDate} AND s.shipped_time < #{endDateExclusive}
        """)
    TradeOnTimeRow selectTradeOnTimeShipment(@Param("tenantId") String tenantId,
                                             @Param("startDate") LocalDate startDate,
                                             @Param("endDateExclusive") LocalDate endDateExclusive);

    @Data
    class TradeOnTimeRow {
        private long totalCount;
        private long matchedCount;
        private long uncoveredCount;
    }

    @Data
    class TradeDesignRow {
        private long invocationCount;
        private long succeededCount;
        private BigDecimal averageDurationMs;
        private long estimatedCostCent;
    }

    /** 通用的"分子/分母"计数：totalCount 是分母，matchedCount 是分子，语义见各方法注释。 */
    @Data
    class TradeRatioRow {
        private long totalCount;
        private long matchedCount;
    }

    @Data
    class TradeDurationRow {
        private long sampleCount;
        private BigDecimal averageSeconds;
    }

    @Data
    class ReceptionRow {
        private long consultationCount;
        private long respondedConversationCount;
        private BigDecimal averageResponseSeconds;
        private long aiRespondedWithin30SecondsCount;
    }

    @Data
    class ConversionRow {
        private long consultationCustomerCount;
        private long bookedConsultationCustomerCount;
    }

    @Data
    class AppointmentRow {
        private long appointmentCount;
        private long pendingOrBookedCount;
        private long checkedInCount;
        private long noShowCount;
        private long cancelledCount;
    }

    @Data
    class RetentionRow {
        private long newArrivalCount;
        private long wecomNewCustomerCount;
    }

    @Data
    class SpendRow {
        private long amountCent;
        private long customerCount;
        private long transactionCount;
    }

    @Data
    class CreationRow {
        private long reviewableResultCount;
        private long adoptedResultCount;
    }

    @Data
    class TodoRow {
        private long openHandoffCount;
        private long receptionBacklogCount;
        private long failedTouchTaskCount;
        private long failedCreationTaskCount;
        private long failedKnowledgeIndexCount;
        /** 逾期未发货：已收款、未发货、且承诺发货时点已过（口径见 {@link #selectTodo}）。 */
        private long overdueUnshippedCount;
    }
}
