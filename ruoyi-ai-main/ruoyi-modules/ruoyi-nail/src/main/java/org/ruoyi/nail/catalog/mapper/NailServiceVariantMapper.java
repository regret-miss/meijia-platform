package org.ruoyi.nail.catalog.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.catalog.domain.NailServiceVariant;

import java.util.List;

public interface NailServiceVariantMapper extends BaseMapperPlus<NailServiceVariant, NailServiceVariant> {

    /**
     * 按名称精确匹配启用的服务变体（供预约槽位解析用）。
     * 只查 status='0' 且未删除的变体，避免误匹配停用价目。
     */
    @Select("""
        SELECT id, tenant_id, service_id, name, price_cent, duration_minute, technician_ids_json, status, sort
        FROM nail_service_variant
        WHERE tenant_id = #{tenantId} AND name = #{name} AND status = '0' AND del_flag = '0'
        ORDER BY sort ASC, id ASC
        LIMIT 10
        """)
    List<NailServiceVariant> selectActiveByName(@Param("tenantId") String tenantId,
                                                @Param("name") String name);
}