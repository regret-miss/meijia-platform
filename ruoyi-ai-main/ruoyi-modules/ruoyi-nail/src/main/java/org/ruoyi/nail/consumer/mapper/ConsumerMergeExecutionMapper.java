package org.ruoyi.nail.consumer.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;

@InterceptorIgnore(tenantLine = "true")
public interface ConsumerMergeExecutionMapper {
    record Execution(Long requestId, Long targetConsumerId, Long sourceConsumerId, String status,
        int targetVersion, int sourceVersion, long targetEpoch, long sourceEpoch, String assessmentDigest) { }

    @Select("SELECT request_id,target_consumer_id,source_consumer_id,status,target_version,source_version,target_epoch,source_epoch,assessment_digest FROM nail_consumer_merge_execution WHERE request_id=#{id} FOR UPDATE")
    Execution lock(@Param("id") Long id);

    @Insert("""
        INSERT INTO nail_consumer_merge_execution
        (request_id,target_consumer_id,source_consumer_id,status,target_version,source_version,target_epoch,source_epoch,assessment_digest,create_time)
        VALUES (#{requestId},#{targetConsumerId},#{sourceConsumerId},'APPLIED',#{targetVersion},#{sourceVersion},#{targetEpoch},#{sourceEpoch},#{assessmentDigest},UTC_TIMESTAMP(3))
        """)
    int insert(Execution execution);

    @Update("""
        UPDATE nail_consumer SET status=#{next},version=version+1,session_epoch=session_epoch+1,update_time=UTC_TIMESTAMP(3)
        WHERE id=#{owner} AND status=#{previous} AND version=#{version} AND session_epoch=#{epoch}
        """)
    int changeAccount(@Param("owner") Long owner, @Param("previous") String previous, @Param("next") String next,
        @Param("version") int version, @Param("epoch") long epoch);

    @Update("""
        UPDATE nail_consumer_merge_request SET status=#{next},version=version+1,review_reason=#{reason},reviewed_by=#{actor},update_time=UTC_TIMESTAMP(3)
        WHERE id=#{id} AND status=#{previous} AND version=#{version}
        """)
    int changeRequest(@Param("id") Long id, @Param("previous") String previous, @Param("next") String next,
        @Param("version") int version, @Param("actor") Long actor, @Param("reason") String reason);

    @Update("UPDATE nail_consumer_merge_execution SET status='ROLLED_BACK',rollback_time=UTC_TIMESTAMP(3) WHERE request_id=#{id} AND status='APPLIED'")
    int finishRollback(@Param("id") Long id);

    @Select("""
        SELECT request_id FROM nail_consumer_merge_execution WHERE status='APPLIED'
        AND (target_consumer_id IN (#{target},#{source}) OR source_consumer_id IN (#{target},#{source})) LIMIT 1
        """)
    Long activeForPair(@Param("target") Long target, @Param("source") Long source);
}
