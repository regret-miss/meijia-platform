package org.ruoyi.nail.consumer.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import org.ruoyi.nail.consumer.domain.ConsumerAddress;
import java.util.List;

@InterceptorIgnore(tenantLine = "true")
public interface ConsumerMergeAddressMapper {
    record Batch(Long requestId, Long targetConsumerId, Long sourceConsumerId, String status, int movedCount) { }
    record Item(Long requestId, Long addressId, Long originalOwner, boolean originalDefault, int appliedVersion, String appliedHash) { }

    @Select("SELECT request_id,target_consumer_id,source_consumer_id,status,moved_count FROM nail_consumer_merge_address_batch WHERE request_id=#{id} FOR UPDATE")
    Batch lockBatch(@Param("id") Long id);

    @Insert("""
        INSERT INTO nail_consumer_merge_address_batch
        (request_id,target_consumer_id,source_consumer_id,status,moved_count,create_time)
        VALUES (#{requestId},#{targetConsumerId},#{sourceConsumerId},'APPLIED',#{movedCount},UTC_TIMESTAMP(3))
        """)
    int insertBatch(Batch batch);

    @Insert("""
        INSERT INTO nail_consumer_merge_address_item
        (request_id,address_id,original_owner,original_default,applied_version,applied_hash)
        VALUES (#{requestId},#{addressId},#{originalOwner},#{originalDefault},#{appliedVersion},#{appliedHash})
        """)
    int insertItem(Item item);

    @Select("SELECT request_id,address_id,original_owner,original_default,applied_version,applied_hash FROM nail_consumer_merge_address_item WHERE request_id=#{id} ORDER BY address_id FOR UPDATE")
    List<Item> items(@Param("id") Long id);

    @Select("""
        SELECT id,consumer_id,tenant_id,payload_cipher,is_default,version FROM nail_consumer_address
        WHERE consumer_id=#{owner} AND deleted=0 ORDER BY id LIMIT 21 FOR UPDATE
        """)
    List<ConsumerAddress> lockAddresses(@Param("owner") Long owner);

    @Update("""
        UPDATE nail_consumer_address SET consumer_id=#{nextOwner},payload_cipher=#{payload},is_default=#{isDefault},
        version=version+1,update_time=UTC_TIMESTAMP(3)
        WHERE id=#{id} AND consumer_id=#{owner} AND version=#{version} AND deleted=0
        """)
    int move(@Param("id") Long id, @Param("owner") Long owner, @Param("version") int version,
             @Param("nextOwner") Long nextOwner, @Param("payload") String payload, @Param("isDefault") boolean isDefault);

    @Update("UPDATE nail_consumer_merge_address_batch SET status='ROLLED_BACK',rollback_time=UTC_TIMESTAMP(3) WHERE request_id=#{id} AND status='APPLIED'")
    int finishRollback(@Param("id") Long id);

    @Select("""
        SELECT request_id FROM nail_consumer_merge_address_batch WHERE status='APPLIED'
        AND (target_consumer_id=#{owner} OR source_consumer_id=#{owner}) LIMIT 1 FOR UPDATE
        """)
    Long pendingForOwner(@Param("owner") Long owner);

    @Delete("""
        DELETE i FROM nail_consumer_merge_address_item i JOIN nail_consumer_merge_address_batch b ON b.request_id=i.request_id
        WHERE b.status IN ('ROLLED_BACK','ERASED') AND (b.target_consumer_id=#{owner} OR b.source_consumer_id=#{owner})
        """)
    int eraseClosedEvidence(@Param("owner") Long owner);
}
