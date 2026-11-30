package org.ruoyi.nail.consumer.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;
import org.ruoyi.nail.consumer.domain.ConsumerPrivacyRequest;
import java.util.List;
import java.util.Map;

@InterceptorIgnore(tenantLine = "true")
public interface ConsumerPrivacyMapper {
    @Insert("""
        INSERT INTO nail_consumer_data_request
        (id, consumer_id, tenant_id, request_type, status, reason_cipher, receipt_hash, receipt_cipher, receipt_expires, create_time, next_attempt)
        VALUES (#{id}, #{consumerId}, #{tenantId}, #{requestType}, #{status}, #{reasonCipher}, #{receiptHash}, #{receiptCipher}, #{receiptExpires}, UTC_TIMESTAMP(3), UTC_TIMESTAMP(3))
        """)
    int insert(ConsumerPrivacyRequest request);

    @Select("SELECT * FROM nail_consumer_data_request WHERE consumer_id = #{owner} AND id = #{id}")
    ConsumerPrivacyRequest owned(@Param("owner") Long owner, @Param("id") Long id);

    @Select("SELECT * FROM nail_consumer_data_request WHERE consumer_id = #{owner} ORDER BY id DESC LIMIT #{limit}")
    List<ConsumerPrivacyRequest> listMine(@Param("owner") Long owner, @Param("limit") int limit);

    @Select("SELECT * FROM nail_consumer_data_request WHERE id = #{id}")
    ConsumerPrivacyRequest find(@Param("id") Long id);

    @Select("SELECT * FROM nail_consumer_data_request WHERE id = #{id} FOR UPDATE")
    ConsumerPrivacyRequest lock(@Param("id") Long id);

    @Select("""
        SELECT COUNT(*) FROM nail_consumer_data_request WHERE consumer_id = #{owner} AND request_type = #{type}
        AND status IN ('APPLIED','QUEUED','BLOCKED')
        """)
    int openCount(@Param("owner") Long owner, @Param("type") String type);

    @Select("SELECT COUNT(*) FROM nail_consumer_data_request WHERE consumer_id = #{owner} AND create_time > UTC_TIMESTAMP(3) - INTERVAL 1 DAY")
    int recentCount(@Param("owner") Long owner);

    @Select("SELECT id FROM nail_consumer_data_request WHERE status = 'QUEUED' AND next_attempt <= UTC_TIMESTAMP(3) ORDER BY next_attempt, id LIMIT 20")
    List<Long> ready();

    @Select("""
        SELECT * FROM nail_consumer_data_request WHERE tenant_id = #{tenant} AND id > #{after}
        AND status IN ('APPLIED','BLOCKED','FAILED') ORDER BY id LIMIT 50
        """)
    List<ConsumerPrivacyRequest> reviewQueue(@Param("tenant") String tenant, @Param("after") Long after);

    @Update("""
        UPDATE nail_consumer_data_request SET status = #{status}, outcome = #{outcome}, version = version + 1,
        reason_cipher = #{reasonCipher},
        result_cipher = #{resultCipher}, result_hash = #{resultHash}, result_expires = #{resultExpires},
        attempts = #{attempts}, next_attempt = #{nextAttempt}, completed_time = #{completedTime}
        WHERE id = #{id} AND version = #{version}
        """)
    int update(ConsumerPrivacyRequest request);

    @Select("SELECT command_hash FROM nail_consumer_privacy_action WHERE data_request_id = #{id} AND request_id = #{requestId}")
    String actionHash(@Param("id") Long id, @Param("requestId") String requestId);

    @Insert("""
        INSERT INTO nail_consumer_privacy_action
        (id, data_request_id, actor_type, actor_id, action, reason_code, request_id, command_hash)
        VALUES (#{id}, #{request}, #{actorType}, #{actorId}, #{action}, #{reason}, #{requestId}, #{hash})
        """)
    int action(@Param("id") Long id, @Param("request") Long request, @Param("actorType") String actorType,
        @Param("actorId") Long actorId, @Param("action") String action, @Param("reason") String reason,
        @Param("requestId") String requestId, @Param("hash") String hash);

    @Update("""
        UPDATE nail_consumer_data_request SET result_cipher = NULL, status = 'EXPIRED', version = version + 1
        WHERE request_type = 'EXPORT' AND status = 'COMPLETED' AND result_expires <= UTC_TIMESTAMP(3) LIMIT 100
        """)
    int expireExports();

    @Update("UPDATE nail_consumer_data_request SET receipt_cipher = NULL WHERE receipt_cipher IS NOT NULL AND receipt_expires <= UTC_TIMESTAMP(3) LIMIT 100")
    int expireReceipts();

    @Select("SELECT agreement_type AS type, agreement_id AS agreementId, decision, channel, create_time AS occurredAt FROM nail_consumer_consent WHERE consumer_id = #{owner} ORDER BY event_sequence")
    List<Map<String, Object>> consents(@Param("owner") Long owner);

    @Select("SELECT identity_type AS type, app_id AS appId, create_time AS boundAt FROM nail_consumer_identity WHERE consumer_id = #{owner} ORDER BY id")
    List<Map<String, Object>> identitySummary(@Param("owner") Long owner);

    @Select("SELECT tenant_id AS tenantId, create_time AS joinedAt FROM nail_consumer_tenant WHERE consumer_id = #{owner} ORDER BY tenant_id")
    List<Map<String, Object>> memberships(@Param("owner") Long owner);

    @Delete("DELETE FROM nail_consumer_identity WHERE consumer_id = #{owner}")
    int eraseIdentities(@Param("owner") Long owner);

    @Update("UPDATE nail_consumer_consent SET network_cipher = '', user_agent = '' WHERE consumer_id = #{owner}")
    int redactConsentNetwork(@Param("owner") Long owner);

    @Update("UPDATE nail_consumer_login_log SET network_hash = '' WHERE consumer_id = #{owner}")
    int redactLoginNetwork(@Param("owner") Long owner);

    @Delete("DELETE FROM nail_consumer_tenant WHERE consumer_id = #{owner}")
    int eraseMemberships(@Param("owner") Long owner);

    @Update("UPDATE nail_consumer_data_request SET reason_cipher = '' WHERE consumer_id = #{owner}")
    int redactReasons(@Param("owner") Long owner);

    @Update("UPDATE nail_consumer_data_request SET result_cipher = NULL, reason_cipher = '', status = 'EXPIRED', version = version + 1 WHERE consumer_id = #{owner} AND request_type = 'EXPORT' AND status != 'EXPIRED'")
    int eraseExports(@Param("owner") Long owner);

    @Update("UPDATE nail_consumer SET display_name = '已注销用户', status = 'DELETED', version = version + 1, session_epoch = session_epoch + 1 WHERE id = #{owner} AND status IN ('ACTIVE','MERGED')")
    int anonymize(@Param("owner") Long owner);
}
