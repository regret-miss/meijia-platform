package org.ruoyi.nail.consumer.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import org.ruoyi.nail.consumer.domain.ConsumerAccount;
import org.ruoyi.nail.consumer.domain.ConsumerIdentity;

/** Platform identity tables are global. Tenant membership is always queried explicitly. */
@InterceptorIgnore(tenantLine = "true")
public interface ConsumerIdentityMapper {
    @Insert("""
        INSERT INTO nail_consumer_login_log
        (id, consumer_id, tenant_id, action, identity_type, request_id, network_hash, outcome_code)
        VALUES (#{id}, #{consumerId}, #{tenantId}, #{action}, #{identityType}, #{requestId}, #{networkHash}, #{outcome})
        """)
    int auditOutcome(@Param("id") Long id, @Param("consumerId") Long consumerId, @Param("tenantId") String tenantId,
        @Param("action") String action, @Param("identityType") String identityType,
        @Param("requestId") String requestId, @Param("networkHash") String networkHash, @Param("outcome") String outcome);

    @Select("SELECT id, consumer_id, identity_type, app_id, external_hash, external_cipher FROM nail_consumer_identity WHERE consumer_id = #{owner} ORDER BY id")
    java.util.List<ConsumerIdentity> listForConsumer(@Param("owner") Long owner);

    /** One snapshot for both owners, including a concurrent committed transfer between them. */
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("SELECT id,consumer_id,identity_type,app_id,external_hash,external_cipher FROM nail_consumer_identity WHERE consumer_id IN (#{first},#{second}) ORDER BY external_hash")
    java.util.List<ConsumerIdentity> listForMerge(@Param("first") Long first, @Param("second") Long second);

    /** Bypass the MyBatis session cache when rechecking ownership after acquiring account locks. */
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("SELECT id FROM nail_consumer_identity WHERE consumer_id = #{owner} ORDER BY id")
    java.util.List<Long> currentIdentityIds(@Param("owner") Long owner);

    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
        <script>
        SELECT id,consumer_id,identity_type,app_id,external_hash,external_cipher FROM nail_consumer_identity
        WHERE consumer_id IN <foreach collection="owners" item="owner" open="(" separator="," close=")">#{owner}</foreach>
        ORDER BY external_hash
        </script>
        """)
    java.util.List<ConsumerIdentity> listForOwners(@Param("owners") java.util.List<Long> owners);

    @Insert("""
        INSERT INTO nail_consumer_identity (id, identity_type, app_id, external_hash, external_cipher)
        VALUES (#{id}, #{identityType}, #{appId}, #{externalHash}, #{externalCipher})
        ON DUPLICATE KEY UPDATE id = id
        """)
    int reserve(ConsumerIdentity identity);

    @Select("""
        SELECT id, consumer_id, identity_type, app_id, external_hash, external_cipher
        FROM nail_consumer_identity WHERE external_hash = #{hash} FOR UPDATE
        """)
    ConsumerIdentity lockIdentity(@Param("hash") String hash);

    @Update("UPDATE nail_consumer_identity SET consumer_id = #{consumerId} WHERE id = #{id} AND consumer_id IS NULL")
    int bind(@Param("id") Long id, @Param("consumerId") Long consumerId);

    @Insert("INSERT INTO nail_consumer (id, display_name, status) VALUES (#{id}, #{displayName}, #{status})")
    int insertConsumer(ConsumerAccount account);

    @Select("SELECT id, display_name, status, version, session_epoch FROM nail_consumer WHERE id = #{id}")
    ConsumerAccount findConsumer(@Param("id") Long id);

    @Select("SELECT id, display_name, status, version, session_epoch FROM nail_consumer WHERE id = #{id} FOR UPDATE")
    ConsumerAccount lockConsumer(@Param("id") Long id);

    /** Call only while holding the account row lock in the same transaction as the mutation. */
    @Update("UPDATE nail_consumer SET version = version + 1, update_time = UTC_TIMESTAMP(3) WHERE id = #{id} AND status = 'ACTIVE'")
    int recordActivity(@Param("id") Long id);

    @Insert("""
        INSERT INTO nail_consumer_tenant (consumer_id, tenant_id) VALUES (#{consumerId}, #{tenantId})
        ON DUPLICATE KEY UPDATE consumer_id = consumer_id
        """)
    int joinTenant(@Param("consumerId") Long consumerId, @Param("tenantId") String tenantId);

    @Select("SELECT COUNT(*) FROM nail_consumer_tenant WHERE consumer_id = #{consumerId} AND tenant_id = #{tenantId}")
    int hasMembership(@Param("consumerId") Long consumerId, @Param("tenantId") String tenantId);

    @Select("SELECT COUNT(*) FROM sys_tenant WHERE tenant_id = #{tenantId} AND status = '0' AND del_flag = '0' AND (expire_time IS NULL OR expire_time > CURRENT_TIMESTAMP)")
    int activeTenant(@Param("tenantId") String tenantId);

    @Insert("""
        INSERT INTO nail_consumer_login_log
        (id, consumer_id, tenant_id, action, identity_type, request_id, network_hash)
        VALUES (#{id}, #{consumerId}, #{tenantId}, #{action}, #{identityType}, #{requestId}, #{networkHash})
        """)
    int audit(@Param("id") Long id, @Param("consumerId") Long consumerId, @Param("tenantId") String tenantId,
              @Param("action") String action, @Param("identityType") String identityType,
              @Param("requestId") String requestId, @Param("networkHash") String networkHash);
}
