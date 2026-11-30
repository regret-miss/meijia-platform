package org.ruoyi.nail.consumer.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** Minimal review facts. Personal address payloads and external identities never enter the review DTO. */
@InterceptorIgnore(tenantLine = "true")
public interface ConsumerMergeAssessmentMapper {
    record Counts(int identities, int addresses, int memberships) { }

    @Select("""
        SELECT
          (SELECT COUNT(*) FROM nail_consumer_identity WHERE consumer_id=#{owner}) AS identities,
          (SELECT COUNT(*) FROM nail_consumer_address WHERE consumer_id=#{owner} AND deleted=0) AS addresses,
          (SELECT COUNT(*) FROM nail_consumer_tenant WHERE consumer_id=#{owner}) AS memberships
        """)
    Counts counts(@Param("owner") Long owner);

    @Select("""
        SELECT id FROM nail_consumer_data_request WHERE consumer_id=#{owner}
        AND status IN ('APPLIED','QUEUED','BLOCKED','FAILED') ORDER BY id LIMIT 1
        """)
    Long unresolvedPrivacy(@Param("owner") Long owner);
}
