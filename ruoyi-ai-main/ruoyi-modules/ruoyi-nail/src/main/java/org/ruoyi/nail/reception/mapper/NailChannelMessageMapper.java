package org.ruoyi.nail.reception.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.reception.domain.NailChannelMessage;

import java.util.Date;
import java.util.List;

public interface NailChannelMessageMapper extends BaseMapperPlus<NailChannelMessage, NailChannelMessage> {

    @Select("""
        SELECT COUNT(1)
        FROM nail_channel_message
        WHERE tenant_id = #{tenantId} AND direction = 'INBOUND'
          AND channel_code = #{channelCode} AND external_user_id = #{externalUserId}
          AND processed_status NOT IN ('PROCESSED','DEAD_LETTER')
          AND (received_time < #{receivedTime} OR (received_time = #{receivedTime} AND id < #{messageId}))
        """)
    long countEarlierUnprocessed(@Param("tenantId") String tenantId,
                                 @Param("channelCode") String channelCode,
                                 @Param("externalUserId") String externalUserId,
                                 @Param("receivedTime") Date receivedTime,
                                 @Param("messageId") Long messageId);

    @Update("""
        UPDATE nail_channel_message
        SET processed_status = 'PROCESSING', attempt_count = attempt_count + 1,
            processing_started_time = #{now}, processing_owner = #{owner},
            lease_expires_time = #{leaseExpiresTime}, failure_reason = '', update_time = #{now}
        WHERE id = #{messageId} AND tenant_id = #{tenantId} AND direction = 'INBOUND'
          AND attempt_count < max_attempts
          AND ((processed_status IN ('PENDING','FAILED')
                AND (next_attempt_time IS NULL OR next_attempt_time <= #{now}))
               OR (processed_status = 'PROCESSING' AND lease_expires_time < #{now}))
        """)
    int claimForProcessing(@Param("tenantId") String tenantId, @Param("messageId") Long messageId,
                           @Param("owner") String owner, @Param("now") Date now,
                           @Param("leaseExpiresTime") Date leaseExpiresTime);

    @Update("""
        UPDATE nail_channel_message
        SET processed_status = 'PROCESSED', processed_time = #{now}, next_attempt_time = NULL,
            processing_owner = NULL, lease_expires_time = NULL, failure_reason = '', update_time = #{now}
        WHERE id = #{messageId} AND tenant_id = #{tenantId} AND processed_status = 'PROCESSING'
          AND processing_owner = #{owner}
        """)
    int markProcessed(@Param("tenantId") String tenantId, @Param("messageId") Long messageId,
                      @Param("owner") String owner, @Param("now") Date now);

    @Update("""
        UPDATE nail_channel_message
        SET processed_status = CASE WHEN attempt_count >= max_attempts THEN 'DEAD_LETTER' ELSE 'FAILED' END,
            failure_reason = #{reason},
            next_attempt_time = CASE WHEN attempt_count >= max_attempts THEN NULL ELSE #{nextAttemptTime} END,
            dead_letter_time = CASE WHEN attempt_count >= max_attempts THEN #{now} ELSE dead_letter_time END,
            processing_owner = NULL, lease_expires_time = NULL, update_time = #{now}
        WHERE id = #{messageId} AND tenant_id = #{tenantId} AND processed_status = 'PROCESSING'
          AND processing_owner = #{owner}
        """)
    int markFailed(@Param("tenantId") String tenantId, @Param("messageId") Long messageId,
                   @Param("owner") String owner, @Param("reason") String reason,
                   @Param("nextAttemptTime") Date nextAttemptTime,
                   @Param("now") Date now);

    @InterceptorIgnore(tenantLine = "true")
    @Select("""
        SELECT id, tenant_id, processed_status, attempt_count, max_attempts, lease_expires_time, update_time
        FROM nail_channel_message
        WHERE direction = 'INBOUND' AND attempt_count < max_attempts
          AND ((processed_status IN ('PENDING','FAILED')
                AND (next_attempt_time IS NULL OR next_attempt_time <= #{now}))
               OR (processed_status = 'PROCESSING' AND lease_expires_time < #{now}))
        ORDER BY received_time ASC, id ASC
        LIMIT #{limit}
        """)
    List<NailChannelMessage> selectRecoveryCandidates(@Param("now") Date now, @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_channel_message
        SET processed_status = 'DEAD_LETTER', dead_letter_time = #{now}, next_attempt_time = NULL,
            processing_owner = NULL, lease_expires_time = NULL,
            failure_reason = 'PROCESSING_LEASE_EXHAUSTED', update_time = #{now}
        WHERE direction = 'INBOUND' AND processed_status = 'PROCESSING'
          AND lease_expires_time < #{now} AND attempt_count >= max_attempts
        """)
    int deadLetterExhaustedLeases(@Param("now") Date now);

    /**
     * 阶段 B：按会话加载最近 N 条消息（INBOUND + OUTBOUND，按时间正序）。
     * 用于多轮上下文。conversationId 为空时返回空列表。
     */
    @Select("""
        SELECT id, tenant_id, channel_code, channel_user_id, conversation_id,
               direction, message_type, content, reply_to_message_id,
               received_time, create_time
        FROM nail_channel_message
        WHERE tenant_id = #{tenantId} AND conversation_id = #{conversationId}
          AND ((direction = 'INBOUND' AND processed_status = 'PROCESSED')
            OR (direction = 'OUTBOUND' AND processed_status = 'SENT'))
        ORDER BY create_time DESC, id DESC
        LIMIT #{limit}
        """)
    List<NailChannelMessage> selectRecentByConversation(@Param("tenantId") String tenantId,
                                                        @Param("conversationId") Long conversationId,
                                                        @Param("limit") int limit);

    /**
     * 阶段 F：找出"沉默 N 天"的 AI_ACTIVE 会话最近一条消息，用于主动唤醒候选。
     * 简化实现：按会话最新消息 create_time 倒序，返回阈值前仍未更新的会话最新消息。
     */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
        SELECT m.id, m.tenant_id, m.conversation_id, m.channel_code, m.external_user_id,
               m.content, m.create_time
        FROM nail_channel_message m
        INNER JOIN nail_conversation c ON c.id = m.conversation_id AND c.tenant_id = m.tenant_id
        INNER JOIN (
            SELECT tenant_id, conversation_id, MAX(id) AS last_id
            FROM nail_channel_message
            WHERE tenant_id IS NOT NULL AND conversation_id IS NOT NULL
            GROUP BY tenant_id, conversation_id
        ) latest ON latest.tenant_id = m.tenant_id AND latest.conversation_id = m.conversation_id
            AND latest.last_id = m.id
        WHERE m.create_time <= #{silenceBefore} AND c.status = #{status}
        ORDER BY m.create_time ASC
        LIMIT #{limit}
        """)
    List<NailChannelMessage> selectSilentCandidates(@Param("silenceBefore") Date silenceBefore,
                                                    @Param("status") String conversationStatus,
                                                    @Param("limit") int limit);
}
