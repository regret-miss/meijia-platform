package org.ruoyi.nail.reception.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.reception.domain.NailKnowledgeDocument;

import java.util.Date;
import java.util.List;

public interface NailKnowledgeDocumentMapper
    extends BaseMapperPlus<NailKnowledgeDocument, NailKnowledgeDocument> {
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
        SELECT id, tenant_id, status, version, expires_time
        FROM nail_knowledge_document
        WHERE del_flag = '0' AND status = 'ACTIVE'
          AND expires_time IS NOT NULL AND expires_time <= #{now}
        ORDER BY expires_time ASC
        LIMIT #{limit}
        """)
    List<NailKnowledgeDocument> selectExpired(@Param("now") Date now, @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_knowledge_document
        SET status = 'EXPIRED', revoke_reason = '知识有效期已结束',
            version = version + 1, update_time = #{now}
        WHERE tenant_id = #{tenantId} AND id = #{documentId} AND version = #{version}
          AND del_flag = '0' AND status = 'ACTIVE'
          AND expires_time IS NOT NULL AND expires_time <= #{now}
        """)
    int expireDocument(@Param("tenantId") String tenantId, @Param("documentId") Long documentId,
                       @Param("version") Integer version, @Param("now") Date now);
}
