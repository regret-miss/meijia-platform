package org.ruoyi.nail.consumer.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import org.ruoyi.nail.consumer.domain.ConsumerIdentity;
import org.ruoyi.nail.consumer.merge.ConsumerMergeProof;
import org.ruoyi.nail.consumer.merge.ConsumerMergeRequest;
import java.time.LocalDateTime;
import java.util.List;

@InterceptorIgnore(tenantLine = "true")
public interface ConsumerMergeMapper {
    record Action(String tenantId, String operation, String payloadHash, Long resourceId) { }
    record ProofIdentity(Long identityId, String externalHash) { }

    @Insert("""
        INSERT INTO nail_consumer_merge_action (id,actor_type,actor_id,tenant_id,request_id,operation,payload_hash,reason_code,create_time)
        VALUES (#{id},#{type},#{actor},#{tenant},#{request},#{operation},#{hash},#{reason},UTC_TIMESTAMP(3)) ON DUPLICATE KEY UPDATE id=id
        """)
    int reserve(@Param("id") Long id, @Param("type") String type, @Param("actor") Long actor,
        @Param("tenant") String tenant, @Param("request") String request, @Param("operation") String operation,
        @Param("hash") String hash, @Param("reason") String reason);

    @Select("SELECT tenant_id,operation,payload_hash,resource_id FROM nail_consumer_merge_action WHERE actor_type=#{type} AND actor_id=#{actor} AND request_id=#{request}")
    Action action(@Param("type") String type, @Param("actor") Long actor, @Param("request") String request);

    @Select("SELECT tenant_id,operation,payload_hash,resource_id FROM nail_consumer_merge_action WHERE actor_type=#{type} AND actor_id=#{actor} AND request_id=#{request} FOR UPDATE")
    Action lockAction(@Param("type") String type, @Param("actor") Long actor, @Param("request") String request);

    @Update("UPDATE nail_consumer_merge_action SET resource_id=#{resource} WHERE actor_type=#{type} AND actor_id=#{actor} AND request_id=#{request} AND resource_id IS NULL")
    int finish(@Param("type") String type, @Param("actor") Long actor, @Param("request") String request, @Param("resource") Long resource);

    @Select("SELECT * FROM nail_consumer_identity WHERE external_hash=#{hash}")
    ConsumerIdentity identity(@Param("hash") String hash);

    @Insert("""
        INSERT INTO nail_consumer_merge_proof (id,requester_id,verified_consumer_id,requester_epoch,verified_epoch,tenant_id,site_key,proof_hash,token_cipher,method,expires_at,create_time)
        VALUES (#{id},#{requesterId},#{verifiedConsumerId},#{requesterEpoch},#{verifiedEpoch},#{tenantId},#{siteKey},#{proofHash},#{tokenCipher},#{method},#{expiresAt},UTC_TIMESTAMP(3))
        """)
    int insertProof(ConsumerMergeProof proof);

    @Insert("INSERT INTO nail_consumer_merge_proof_identity (proof_id,identity_id,external_hash) VALUES (#{proof},#{identity},#{hash})")
    int proofIdentity(@Param("proof") Long proof, @Param("identity") Long identity, @Param("hash") String hash);

    @Select("SELECT identity_id,external_hash FROM nail_consumer_merge_proof_identity WHERE proof_id=#{proof} ORDER BY external_hash")
    List<ProofIdentity> proofIdentities(@Param("proof") Long proof);

    @Select("SELECT * FROM nail_consumer_merge_proof WHERE id=#{id} AND requester_id=#{owner}")
    ConsumerMergeProof proof(@Param("id") Long id, @Param("owner") Long owner);

    @Select("SELECT * FROM nail_consumer_merge_proof WHERE proof_hash=#{hash} FOR UPDATE")
    ConsumerMergeProof lockProof(@Param("hash") String hash);

    @Select("SELECT COUNT(*) FROM nail_consumer_merge_proof WHERE requester_id=#{owner} AND expires_at>#{now}")
    int freshProofCount(@Param("owner") Long owner, @Param("now") LocalDateTime now);

    @Update("UPDATE nail_consumer_merge_proof SET consumed_by=#{request},token_cipher=NULL WHERE id=#{proof} AND consumed_by IS NULL")
    int consume(@Param("proof") Long proof, @Param("request") Long request);

    @Insert("""
        INSERT INTO nail_consumer_merge_request (id,tenant_id,site_key,target_consumer_id,source_consumer_id,target_proof_id,source_proof_id,target_epoch,source_epoch,expires_at,create_time,update_time)
        VALUES (#{id},#{tenantId},#{siteKey},#{targetConsumerId},#{sourceConsumerId},#{targetProofId},#{sourceProofId},#{targetEpoch},#{sourceEpoch},#{expiresAt},UTC_TIMESTAMP(3),UTC_TIMESTAMP(3))
        """)
    int insertRequest(ConsumerMergeRequest request);

    @Select("SELECT * FROM nail_consumer_merge_request WHERE id=#{id}")
    ConsumerMergeRequest request(@Param("id") Long id);

    @Select("SELECT * FROM nail_consumer_merge_request WHERE id=#{id} FOR UPDATE")
    ConsumerMergeRequest lockRequest(@Param("id") Long id);

    @Select("""
        SELECT id FROM nail_consumer_merge_request WHERE status='PENDING_REVIEW' AND expires_at>#{now}
        AND (target_consumer_id IN (#{target},#{source}) OR source_consumer_id IN (#{target},#{source}))
        LIMIT 1 FOR UPDATE
        """)
    Long pendingForPair(@Param("target") Long target, @Param("source") Long source, @Param("now") LocalDateTime now);

    @Select("""
        SELECT * FROM nail_consumer_merge_request WHERE tenant_id=#{tenant} AND id<#{before}
        AND (target_consumer_id=#{owner} OR source_consumer_id=#{owner}) ORDER BY id DESC LIMIT 50
        """)
    List<ConsumerMergeRequest> ownedRequests(@Param("tenant") String tenant, @Param("owner") Long owner, @Param("before") Long before);

    @Select("SELECT * FROM nail_consumer_merge_request WHERE tenant_id=#{tenant} AND status=#{status} AND id<#{before} ORDER BY id DESC LIMIT 50")
    List<ConsumerMergeRequest> reviewQueue(@Param("tenant") String tenant, @Param("status") String status, @Param("before") Long before);

    @Update("""
        UPDATE nail_consumer_merge_request SET status=#{status},review_reason=#{reason},reviewed_by=#{actor},version=version+1,update_time=UTC_TIMESTAMP(3)
        WHERE id=#{id} AND version=#{version} AND status='PENDING_REVIEW'
        """)
    int transition(@Param("id") Long id, @Param("version") int version, @Param("status") String status,
        @Param("reason") String reason, @Param("actor") Long actor);

    @Update("UPDATE nail_consumer_merge_proof SET token_cipher=NULL WHERE token_cipher IS NOT NULL AND expires_at<=#{now} LIMIT 100")
    int expireTokens(@Param("now") LocalDateTime now);

    @Select("SELECT id FROM nail_consumer_merge_request WHERE status='PENDING_REVIEW' AND expires_at<=#{now} ORDER BY expires_at,id LIMIT 100")
    List<Long> expiring(@Param("now") LocalDateTime now);

    @Select("SELECT id FROM nail_consumer_merge_request WHERE status='PENDING_REVIEW' AND expires_at>#{now} AND (target_consumer_id=#{owner} OR source_consumer_id=#{owner}) LIMIT 1 FOR UPDATE")
    Long pendingForOwner(@Param("owner") Long owner, @Param("now") LocalDateTime now);

    @Select("SELECT * FROM nail_consumer_merge_request WHERE target_consumer_id=#{owner} OR source_consumer_id=#{owner} ORDER BY id")
    List<ConsumerMergeRequest> exportRequests(@Param("owner") Long owner);

    @Delete("DELETE pi FROM nail_consumer_merge_proof_identity pi JOIN nail_consumer_merge_proof p ON p.id=pi.proof_id WHERE p.requester_id=#{owner} OR p.verified_consumer_id=#{owner}")
    int eraseProofIdentities(@Param("owner") Long owner);

    @Update("UPDATE nail_consumer_merge_proof SET token_cipher=NULL WHERE requester_id=#{owner} OR verified_consumer_id=#{owner}")
    int eraseTokens(@Param("owner") Long owner);
}
