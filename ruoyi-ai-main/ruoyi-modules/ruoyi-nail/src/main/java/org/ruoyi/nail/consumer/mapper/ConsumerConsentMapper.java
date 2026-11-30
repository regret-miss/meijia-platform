package org.ruoyi.nail.consumer.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import org.ruoyi.nail.consumer.domain.AgreementType;
import org.ruoyi.nail.consumer.domain.ConsumerAgreement;
import org.ruoyi.nail.consumer.domain.ConsumerConsent;
import java.util.List;

/** Agreement and consent ownership is platform-wide; every consent query includes the consumer. */
@InterceptorIgnore(tenantLine = "true")
public interface ConsumerConsentMapper {
    @Select("""
        SELECT id, agreement_type, version, title, content, content_hash, effective_from, published_by
        FROM nail_agreement WHERE agreement_type = #{type} AND effective_from <= UTC_TIMESTAMP(3)
        ORDER BY publication_sequence DESC LIMIT 1
        """)
    ConsumerAgreement current(@Param("type") AgreementType type);

    @Select("""
        SELECT id, agreement_type, version, title, content, content_hash, effective_from, published_by
        FROM nail_agreement WHERE agreement_type = #{type} ORDER BY publication_sequence DESC LIMIT 100
        """)
    List<ConsumerAgreement> history(@Param("type") AgreementType type);

    @Insert("""
        INSERT INTO nail_agreement (id, agreement_type, version, title, content, content_hash, effective_from, published_by)
        VALUES (#{id}, #{agreementType}, #{version}, #{title}, #{content}, #{contentHash}, UTC_TIMESTAMP(3), #{publishedBy})
        """)
    int publish(ConsumerAgreement agreement);

    @Select("SELECT * FROM nail_consumer_consent WHERE consumer_id = #{consumerId} AND request_id = #{requestId}")
    ConsumerConsent byRequest(@Param("consumerId") Long consumerId, @Param("requestId") String requestId);

    @Select("""
        SELECT * FROM nail_consumer_consent WHERE consumer_id = #{consumerId} AND agreement_type = #{type}
        ORDER BY event_sequence DESC LIMIT 1
        """)
    ConsumerConsent latest(@Param("consumerId") Long consumerId, @Param("type") AgreementType type);

    @Insert("""
        INSERT INTO nail_consumer_consent
        (id, consumer_id, tenant_id, agreement_type, agreement_id, decision, request_id, request_hash, channel, network_cipher, user_agent)
        VALUES (#{id}, #{consumerId}, #{tenantId}, #{agreementType}, #{agreementId}, #{decision}, #{requestId},
            #{requestHash}, #{channel}, #{networkCipher}, #{userAgent})
        """)
    int append(ConsumerConsent consent);
}
