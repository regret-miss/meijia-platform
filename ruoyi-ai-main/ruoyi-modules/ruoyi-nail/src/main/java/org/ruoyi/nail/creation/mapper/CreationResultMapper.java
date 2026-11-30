package org.ruoyi.nail.creation.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.creation.domain.CreationResult;

import java.util.Date;

public interface CreationResultMapper extends BaseMapperPlus<CreationResult, CreationResult> {

    @Update("""
        UPDATE nail_creation_result
        SET review_status = 'REJECTED', review_note = #{note}, reviewer_id = #{reviewerId},
            review_time = #{now}, review_request_id = #{requestId}, review_request_hash = #{requestHash},
            update_time = #{now}
        WHERE id = #{resultId} AND tenant_id = #{tenantId} AND review_status = 'PENDING' AND del_flag = '0'
        """)
    int rejectPending(@Param("tenantId") String tenantId, @Param("resultId") Long resultId,
                      @Param("note") String note, @Param("reviewerId") Long reviewerId,
                      @Param("requestId") String requestId, @Param("requestHash") String requestHash,
                      @Param("now") Date now);

    @Update("""
        UPDATE nail_creation_result
        SET review_status = 'ADOPTED', review_note = #{note}, reviewer_id = #{reviewerId},
            review_time = #{now}, review_request_id = #{requestId}, review_request_hash = #{requestHash},
            adopted_style_asset_id = #{assetId}, update_time = #{now}
        WHERE id = #{resultId} AND tenant_id = #{tenantId} AND review_status = 'PENDING' AND del_flag = '0'
        """)
    int adoptPending(@Param("tenantId") String tenantId, @Param("resultId") Long resultId,
                     @Param("assetId") Long assetId, @Param("note") String note,
                     @Param("reviewerId") Long reviewerId, @Param("requestId") String requestId,
                     @Param("requestHash") String requestHash, @Param("now") Date now);
}
