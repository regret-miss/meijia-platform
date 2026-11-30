package org.ruoyi.nail.reception.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.reception.domain.NailKnowledgeEntry;

import java.util.Date;
import java.util.List;

public interface NailKnowledgeEntryMapper extends BaseMapperPlus<NailKnowledgeEntry, NailKnowledgeEntry> {

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_knowledge_entry
        SET vector_status = 'INDEXING', update_time = #{now}
        WHERE id = #{entryId} AND tenant_id = #{tenantId} AND del_flag = '0'
          AND status = 'ACTIVE' AND effective_time <= #{now}
          AND (expires_time IS NULL OR expires_time > #{now})
          AND vector_status IN ('PENDING','FAILED')
        """)
    int claimForIndexing(@Param("tenantId") String tenantId, @Param("entryId") Long entryId,
                         @Param("now") Date now);

    @Update("""
        UPDATE nail_knowledge_entry
        SET vector_status = 'INDEXED', embedding_model = #{model}, embedding_dimension = #{dimension},
            indexed_version = version, indexed_time = #{now}, update_time = #{now}
        WHERE id = #{entryId} AND tenant_id = #{tenantId} AND del_flag = '0'
          AND status = 'ACTIVE' AND vector_status = 'INDEXING'
        """)
    int markIndexed(@Param("tenantId") String tenantId, @Param("entryId") Long entryId,
                    @Param("model") String model, @Param("dimension") int dimension,
                    @Param("now") Date now);

    @Update("""
        UPDATE nail_knowledge_entry
        SET vector_status = 'FAILED', update_time = #{now}
        WHERE id = #{entryId} AND tenant_id = #{tenantId} AND del_flag = '0'
          AND vector_status = 'INDEXING'
        """)
    int markIndexFailed(@Param("tenantId") String tenantId, @Param("entryId") Long entryId,
                        @Param("now") Date now);

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_knowledge_entry
        SET vector_status = 'PENDING', embedding_model = '', embedding_dimension = NULL,
            indexed_version = NULL, indexed_time = NULL, update_time = #{now}
        WHERE del_flag = '0' AND status = 'ACTIVE' AND effective_time <= #{now}
          AND (expires_time IS NULL OR expires_time > #{now})
        """)
    int resetAllForReindex(@Param("now") Date now);

    @InterceptorIgnore(tenantLine = "true")
    @Select("""
        SELECT id, tenant_id, vector_status, update_time
        FROM nail_knowledge_entry
        WHERE del_flag = '0' AND status = 'ACTIVE' AND effective_time <= CURRENT_TIMESTAMP
          AND (expires_time IS NULL OR expires_time > CURRENT_TIMESTAMP)
          AND (vector_status IN ('PENDING','FAILED')
               OR (vector_status = 'INDEXING' AND update_time < #{staleBefore}))
        ORDER BY update_time ASC, id ASC
        LIMIT #{limit}
        """)
    List<NailKnowledgeEntry> selectIndexCandidates(@Param("staleBefore") Date staleBefore,
                                                    @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    @Select("""
        SELECT id, tenant_id, document_id, status, version, indexed_version, expires_time
        FROM nail_knowledge_entry
        WHERE del_flag = '0' AND document_id IS NULL AND status = 'ACTIVE'
          AND expires_time IS NOT NULL AND expires_time <= #{now}
        ORDER BY expires_time ASC
        LIMIT #{limit}
        """)
    List<NailKnowledgeEntry> selectExpiredManualEntries(@Param("now") Date now, @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_knowledge_entry
        SET status = 'EXPIRED', vector_status = 'NOT_INDEXED', revoke_reason = '知识有效期已结束',
            version = version + 1, update_time = #{now}
        WHERE tenant_id = #{tenantId} AND id = #{entryId} AND version = #{version}
          AND del_flag = '0' AND status = 'ACTIVE'
          AND expires_time IS NOT NULL AND expires_time <= #{now}
        """)
    int expireEntry(@Param("tenantId") String tenantId, @Param("entryId") Long entryId,
                    @Param("version") Integer version, @Param("now") Date now);
}
