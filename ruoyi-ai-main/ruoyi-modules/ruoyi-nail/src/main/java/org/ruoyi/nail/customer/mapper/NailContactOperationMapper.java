package org.ruoyi.nail.customer.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.customer.domain.NailContactOperation;

public interface NailContactOperationMapper extends BaseMapperPlus<NailContactOperation, NailContactOperation> {

    @Select("""
        SELECT * FROM nail_contact_operation
        WHERE tenant_id = #{tenantId} AND id = #{operationId}
        LIMIT 1 FOR UPDATE
        """)
    NailContactOperation selectForUpdate(@Param("tenantId") String tenantId,
                                         @Param("operationId") Long operationId);

    @Update("""
        UPDATE nail_contact_operation
        SET rolled_back_by_id = #{rollbackId}
        WHERE tenant_id = #{tenantId} AND id = #{operationId} AND rolled_back_by_id IS NULL
        """)
    int markRolledBack(@Param("tenantId") String tenantId,
                       @Param("operationId") Long operationId,
                       @Param("rollbackId") Long rollbackId);
}
