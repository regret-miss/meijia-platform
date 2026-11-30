package org.ruoyi.nail.consumer.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;
import java.util.List;

@InterceptorIgnore(tenantLine = "true")
public interface ConsumerMergeIdentityMapper {
    record Batch(Long requestId, Long targetConsumerId, Long sourceConsumerId, String status, int identityCount, int membershipCount) { }
    record Item(Long requestId, Long identityId, Long originalOwner, String appliedHash) { }
    record Membership(Long consumerId, String tenantId, LocalDateTime createTime) { }
    record MembershipItem(Long requestId, Long originalOwner, String tenantId, LocalDateTime originalTime) { }

    @Select("SELECT request_id,target_consumer_id,source_consumer_id,status,identity_count,membership_count FROM nail_consumer_merge_identity_batch WHERE request_id=#{id} FOR UPDATE")
    Batch lockBatch(@Param("id") Long id);

    @Insert("""
        INSERT INTO nail_consumer_merge_identity_batch
        (request_id,target_consumer_id,source_consumer_id,status,identity_count,membership_count,create_time)
        VALUES (#{requestId},#{targetConsumerId},#{sourceConsumerId},'APPLIED',#{identityCount},#{membershipCount},UTC_TIMESTAMP(3))
        """)
    int insertBatch(Batch batch);

    @Insert("INSERT INTO nail_consumer_merge_identity_item (request_id,identity_id,original_owner,applied_hash) VALUES (#{requestId},#{identityId},#{originalOwner},#{appliedHash})")
    int insertItem(Item item);

    @Select("SELECT request_id,identity_id,original_owner,applied_hash FROM nail_consumer_merge_identity_item WHERE request_id=#{id} ORDER BY identity_id FOR UPDATE")
    List<Item> items(@Param("id") Long id);

    @Update("UPDATE nail_consumer_identity SET consumer_id=#{target} WHERE id=#{id} AND consumer_id=#{source}")
    int moveIdentity(@Param("id") Long id, @Param("source") Long source, @Param("target") Long target);

    @Select("SELECT consumer_id,tenant_id,create_time FROM nail_consumer_tenant WHERE consumer_id=#{owner} ORDER BY tenant_id FOR UPDATE")
    List<Membership> memberships(@Param("owner") Long owner);

    @Insert("INSERT INTO nail_consumer_merge_membership_item (request_id,original_owner,tenant_id,original_time) VALUES (#{requestId},#{originalOwner},#{tenantId},#{originalTime})")
    int insertMembershipItem(MembershipItem item);

    @Select("SELECT request_id,original_owner,tenant_id,original_time FROM nail_consumer_merge_membership_item WHERE request_id=#{id} ORDER BY original_owner,tenant_id FOR UPDATE")
    List<MembershipItem> membershipItems(@Param("id") Long id);

    @Insert("INSERT INTO nail_consumer_tenant (consumer_id,tenant_id,create_time) VALUES (#{consumerId},#{tenantId},#{createTime})")
    int insertMembership(Membership membership);

    @Delete("DELETE FROM nail_consumer_tenant WHERE consumer_id=#{owner} AND tenant_id=#{tenant}")
    int deleteMembership(@Param("owner") Long owner, @Param("tenant") String tenant);

    @Update("UPDATE nail_consumer_merge_identity_batch SET status='ROLLED_BACK',rollback_time=UTC_TIMESTAMP(3) WHERE request_id=#{id} AND status='APPLIED'")
    int finishRollback(@Param("id") Long id);

    @Select("SELECT request_id FROM nail_consumer_merge_identity_batch WHERE status='APPLIED' AND (target_consumer_id=#{owner} OR source_consumer_id=#{owner}) LIMIT 1 FOR UPDATE")
    Long pendingForOwner(@Param("owner") Long owner);

    @Delete("""
        DELETE i FROM nail_consumer_merge_identity_item i JOIN nail_consumer_merge_identity_batch b ON b.request_id=i.request_id
        WHERE b.status IN ('ROLLED_BACK','ERASED') AND (b.target_consumer_id=#{owner} OR b.source_consumer_id=#{owner})
        """)
    int eraseClosedIdentities(@Param("owner") Long owner);

    @Delete("""
        DELETE i FROM nail_consumer_merge_membership_item i JOIN nail_consumer_merge_identity_batch b ON b.request_id=i.request_id
        WHERE b.status IN ('ROLLED_BACK','ERASED') AND (b.target_consumer_id=#{owner} OR b.source_consumer_id=#{owner})
        """)
    int eraseClosedMemberships(@Param("owner") Long owner);
}
