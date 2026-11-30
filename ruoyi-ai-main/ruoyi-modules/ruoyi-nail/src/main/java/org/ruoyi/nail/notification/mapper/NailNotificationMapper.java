package org.ruoyi.nail.notification.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.Data;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.notification.domain.NailNotification;
import org.ruoyi.nail.notification.domain.NailNotificationDelivery;

import java.util.List;

/** Consumer notification and delivery SQL against V058; tenant filters are always explicit. */
@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailNotificationMapper {

    /** Read-only order projection for outbox handlers; nail_order itself is never written here. */
    @Select("""
        SELECT id, consumer_id, order_no FROM nail_order WHERE tenant_id = #{tenantId} AND id = #{orderId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    OrderRef orderForEvent(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    @Insert("""
        INSERT INTO nail_notification (id, tenant_id, consumer_id, template_code, title, body, biz_type, biz_id, read_flag)
        VALUES (#{n.id}, #{n.tenantId}, #{n.consumerId}, #{n.templateCode}, #{n.title}, #{n.body}, #{n.bizType},
        #{n.bizId}, #{n.readFlag})
        """)
    int insertNotification(@Param("n") NailNotification notification);

    @Insert("""
        INSERT INTO nail_notification_delivery (id, tenant_id, notification_id, channel, status, attempt_count)
        VALUES (#{d.id}, #{d.tenantId}, #{d.notificationId}, #{d.channel}, #{d.status}, #{d.attemptCount})
        """)
    int insertDelivery(@Param("d") NailNotificationDelivery delivery);

    @Select("""
        SELECT * FROM nail_notification_delivery
        WHERE tenant_id = #{tenantId} AND notification_id = #{notificationId} AND channel = #{channel}
        """)
    NailNotificationDelivery findDelivery(@Param("tenantId") String tenantId,
        @Param("notificationId") Long notificationId, @Param("channel") String channel);

    /** FAILED rows can re-enter SENT on a successful outbox redelivery, hence the widened CAS. */
    @Update("""
        UPDATE nail_notification_delivery SET status = 'SENT', attempt_count = attempt_count + 1, sent_time = #{sentTime}
        WHERE tenant_id = #{tenantId} AND notification_id = #{notificationId} AND channel = #{channel}
        AND status IN ('PENDING', 'FAILED')
        """)
    int markDeliverySent(@Param("tenantId") String tenantId, @Param("notificationId") Long notificationId,
        @Param("channel") String channel, @Param("sentTime") java.util.Date sentTime);

    @Update("""
        UPDATE nail_notification_delivery SET status = 'SKIPPED', attempt_count = attempt_count + 1
        WHERE tenant_id = #{tenantId} AND notification_id = #{notificationId} AND channel = #{channel}
        AND status IN ('PENDING', 'FAILED')
        """)
    int markDeliverySkipped(@Param("tenantId") String tenantId, @Param("notificationId") Long notificationId,
        @Param("channel") String channel);

    /** Marks a retryable channel failure; the outbox backoff schedules the next attempt. */
    @Update("""
        UPDATE nail_notification_delivery SET status = 'FAILED', attempt_count = attempt_count + 1,
        last_error = #{lastError}
        WHERE tenant_id = #{tenantId} AND notification_id = #{notificationId} AND channel = #{channel}
        AND status IN ('PENDING', 'FAILED')
        """)
    int markDeliveryFailed(@Param("tenantId") String tenantId, @Param("notificationId") Long notificationId,
        @Param("channel") String channel, @Param("lastError") String lastError);

    @Select("""
        SELECT * FROM nail_notification WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
        ORDER BY id DESC LIMIT #{limit}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailNotification> listByConsumer(@Param("tenantId") String tenantId,
        @Param("consumerId") Long consumerId, @Param("limit") int limit);

    @Select("""
        SELECT COUNT(*) FROM nail_notification
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId} AND read_flag = 0
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Long unreadCount(@Param("tenantId") String tenantId, @Param("consumerId") Long consumerId);

    /** 运营侧站内通知审计：按租户（可选消费者、业务类型）倒序分页；计数与 LIMIT 由分页插件处理。 */
    @Select("""
        <script>
        SELECT * FROM nail_notification
        WHERE tenant_id = #{tenantId}
        <if test="consumerId != null"> AND consumer_id = #{consumerId} </if>
        <if test="bizType != null and bizType != ''"> AND biz_type = #{bizType} </if>
        ORDER BY id DESC
        </script>
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Page<NailNotification> selectPageByTenant(Page<NailNotification> page, @Param("tenantId") String tenantId,
        @Param("consumerId") Long consumerId, @Param("bizType") String bizType);

    /** 运营侧投递审计：按租户（可选渠道/状态/通知）倒序分页，用于定位"用户没收到"的通道失败。 */
    @Select("""
        <script>
        SELECT * FROM nail_notification_delivery
        WHERE tenant_id = #{tenantId}
        <if test="channel != null and channel != ''"> AND channel = #{channel} </if>
        <if test="status != null and status != ''"> AND status = #{status} </if>
        <if test="notificationId != null"> AND notification_id = #{notificationId} </if>
        ORDER BY id DESC
        </script>
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Page<NailNotificationDelivery> selectPageDeliveries(Page<NailNotificationDelivery> page,
        @Param("tenantId") String tenantId, @Param("channel") String channel, @Param("status") String status,
        @Param("notificationId") Long notificationId);

    @Update("""
        <script>
        UPDATE nail_notification SET read_flag = 1, read_time = NOW(3)
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId} AND read_flag = 0
        AND id IN <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
        </script>
        """)
    int markRead(@Param("tenantId") String tenantId, @Param("consumerId") Long consumerId,
        @Param("ids") List<Long> ids);

    @Data
    class OrderRef {
        private Long id;
        private Long consumerId;
        private String orderNo;
    }
}
