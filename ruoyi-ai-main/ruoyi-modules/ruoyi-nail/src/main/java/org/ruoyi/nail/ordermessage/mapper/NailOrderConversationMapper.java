package org.ruoyi.nail.ordermessage.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import lombok.Data;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.ordermessage.domain.NailMessageReadCursor;
import org.ruoyi.nail.ordermessage.domain.NailOrderConversation;
import org.ruoyi.nail.ordermessage.domain.NailOrderMessage;

import java.util.List;

@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailOrderConversationMapper {

    @Select("""
        SELECT * FROM nail_order_conversation WHERE tenant_id = #{tenantId} AND order_id = #{orderId}
        """)
    NailOrderConversation find(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    /** Locking current read: after a duplicate-key race the REPEATABLE READ snapshot may predate the winner's commit. */
    @Select("""
        SELECT * FROM nail_order_conversation WHERE tenant_id = #{tenantId} AND order_id = #{orderId} FOR UPDATE
        """)
    NailOrderConversation findForUpdate(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    @Insert("""
        INSERT INTO nail_order_conversation (id, tenant_id, order_id, consumer_id, artisan_id, status)
        VALUES (#{c.id}, #{c.tenantId}, #{c.orderId}, #{c.consumerId}, #{c.artisanId}, #{c.status})
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int insert(@Param("c") NailOrderConversation conversation);

    @Update("""
        UPDATE nail_order_conversation SET status = 'CLOSED', close_reason = #{reason}
        WHERE tenant_id = #{tenantId} AND id = #{conversationId} AND status = 'OPEN'
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int close(@Param("tenantId") String tenantId, @Param("conversationId") Long conversationId,
        @Param("reason") String reason);

    @Insert("""
        INSERT INTO nail_order_message (id, tenant_id, conversation_id, sender_type, sender_id,
        client_message_id, event_type, body, payload)
        VALUES (#{m.id}, #{m.tenantId}, #{m.conversationId}, #{m.senderType}, #{m.senderId},
        #{m.clientMessageId}, #{m.eventType}, #{m.body}, #{m.payload})
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int insertMessage(@Param("m") NailOrderMessage message);

    /** Idempotent-replay lookup after a client-key duplicate; locking read sees the winner's committed row. */
    @Select("""
        SELECT * FROM nail_order_message
        WHERE tenant_id = #{tenantId} AND conversation_id = #{conversationId}
        AND sender_type = #{senderType} AND sender_id = #{senderId} AND client_message_id = #{clientMessageId}
        FOR UPDATE
        """)
    NailOrderMessage findMessageForUpdate(@Param("tenantId") String tenantId, @Param("conversationId") Long conversationId,
        @Param("senderType") String senderType, @Param("senderId") Long senderId,
        @Param("clientMessageId") String clientMessageId);

    /** 按主键读单条消息；调用方仍需校验它属于目标订单的会话。 */
    @Select("""
        SELECT * FROM nail_order_message WHERE tenant_id = #{tenantId} AND id = #{messageId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailOrderMessage findMessage(@Param("tenantId") String tenantId, @Param("messageId") Long messageId);

    @Select("""
        SELECT * FROM nail_order_message
        WHERE tenant_id = #{tenantId} AND conversation_id = #{conversationId} AND id > #{afterMessageId}
        ORDER BY id ASC LIMIT #{limit}
        """)
    List<NailOrderMessage> messagesAfter(@Param("tenantId") String tenantId,
        @Param("conversationId") Long conversationId, @Param("afterMessageId") long afterMessageId,
        @Param("limit") int limit);

    @Select("""
        SELECT COUNT(*) FROM nail_order_message
        WHERE tenant_id = #{tenantId} AND conversation_id = #{conversationId} AND id > #{afterMessageId}
        """)
    long countAfter(@Param("tenantId") String tenantId, @Param("conversationId") Long conversationId,
        @Param("afterMessageId") long afterMessageId);

    @Select("""
        SELECT * FROM nail_message_read_cursor
        WHERE tenant_id = #{tenantId} AND conversation_id = #{conversationId}
        AND reader_type = #{readerType} AND reader_id = #{readerId}
        """)
    NailMessageReadCursor findCursor(@Param("tenantId") String tenantId, @Param("conversationId") Long conversationId,
        @Param("readerType") String readerType, @Param("readerId") Long readerId);

    @Insert("""
        INSERT INTO nail_message_read_cursor (id, tenant_id, conversation_id, reader_type, reader_id, last_read_message_id)
        VALUES (#{c.id}, #{c.tenantId}, #{c.conversationId}, #{c.readerType}, #{c.readerId}, #{c.lastReadMessageId})
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int insertCursor(@Param("c") NailMessageReadCursor cursor);

    @Update("""
        UPDATE nail_message_read_cursor SET last_read_message_id = GREATEST(last_read_message_id, #{lastReadMessageId})
        WHERE tenant_id = #{tenantId} AND conversation_id = #{conversationId}
        AND reader_type = #{readerType} AND reader_id = #{readerId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int advanceCursor(@Param("tenantId") String tenantId, @Param("conversationId") Long conversationId,
        @Param("readerType") String readerType, @Param("readerId") Long readerId,
        @Param("lastReadMessageId") long lastReadMessageId);

    /** Read-only order projection for participant resolution; never exposes money or snapshot detail. */
    @Select("""
        SELECT id, consumer_id, order_status FROM nail_order WHERE tenant_id = #{tenantId} AND id = #{orderId}
        """)
    OrderContext findOrderContext(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    /** Artisan participant is the user behind the latest ACCEPTED assignment attempt; null when unassigned. */
    @Select("""
        SELECT ar.user_id FROM nail_order_assignment a
        JOIN nail_artisan ar ON ar.tenant_id = a.tenant_id AND ar.id = a.artisan_id
        WHERE a.tenant_id = #{tenantId} AND a.order_id = #{orderId} AND a.status = 'ACCEPTED'
        ORDER BY a.attempt DESC LIMIT 1
        """)
    Long findAcceptedArtisanUserId(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    @Data
    class OrderContext {
        private Long id;
        private Long consumerId;
        private String orderStatus;
    }
}
