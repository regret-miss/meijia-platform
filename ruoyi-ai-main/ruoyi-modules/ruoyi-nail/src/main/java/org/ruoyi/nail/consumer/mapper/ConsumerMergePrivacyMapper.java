package org.ruoyi.nail.consumer.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import java.util.List;

/** Ownership lineage is derived only from committed executions, never from submitted proofs or pending requests. */
@InterceptorIgnore(tenantLine = "true")
public interface ConsumerMergePrivacyMapper {
    record Edge(Long requestId, Long targetConsumerId, Long sourceConsumerId) { }

    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
        WITH RECURSIVE owned(id) AS (
            SELECT #{owner}
            UNION ALL
            SELECT e.source_consumer_id FROM nail_consumer_merge_execution e JOIN owned p ON e.target_consumer_id=p.id
            WHERE e.status='APPLIED'
        )
        SELECT e.request_id,e.target_consumer_id,e.source_consumer_id FROM nail_consumer_merge_execution e
        JOIN owned p ON e.target_consumer_id=p.id WHERE e.status='APPLIED' ORDER BY e.request_id
        """)
    List<Edge> lineage(@Param("owner") Long owner);

    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
        SELECT COUNT(*) FROM nail_consumer_merge_execution e
        JOIN nail_consumer_merge_request r ON r.id=e.request_id AND r.status='EXECUTED'
            AND r.target_consumer_id=e.target_consumer_id AND r.source_consumer_id=e.source_consumer_id
        JOIN nail_consumer_merge_address_batch a ON a.request_id=e.request_id AND a.status='APPLIED'
            AND a.target_consumer_id=e.target_consumer_id AND a.source_consumer_id=e.source_consumer_id
        JOIN nail_consumer_merge_identity_batch i ON i.request_id=e.request_id AND i.status='APPLIED'
            AND i.target_consumer_id=e.target_consumer_id AND i.source_consumer_id=e.source_consumer_id
        WHERE e.request_id=#{id} AND e.status='APPLIED'
        """)
    int completeExecution(@Param("id") Long id);

    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
        SELECT request_id FROM (
            SELECT request_id FROM nail_consumer_merge_address_batch WHERE status='APPLIED'
                AND (target_consumer_id=#{owner} OR source_consumer_id=#{owner})
            UNION
            SELECT request_id FROM nail_consumer_merge_identity_batch WHERE status='APPLIED'
                AND (target_consumer_id=#{owner} OR source_consumer_id=#{owner})
        ) batches ORDER BY request_id
        """)
    List<Long> appliedBatches(@Param("owner") Long owner);

    @Update("UPDATE nail_consumer_merge_execution SET status='ERASED' WHERE request_id=#{id} AND status='APPLIED'")
    int closeExecution(@Param("id") Long id);
    @Update("UPDATE nail_consumer_merge_address_batch SET status='ERASED' WHERE request_id=#{id} AND status='APPLIED'")
    int closeAddresses(@Param("id") Long id);
    @Update("UPDATE nail_consumer_merge_identity_batch SET status='ERASED' WHERE request_id=#{id} AND status='APPLIED'")
    int closeIdentities(@Param("id") Long id);
}
