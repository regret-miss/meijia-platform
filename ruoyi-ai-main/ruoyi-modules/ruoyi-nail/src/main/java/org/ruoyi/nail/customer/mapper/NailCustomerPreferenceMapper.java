package org.ruoyi.nail.customer.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.customer.domain.NailCustomerPreference;

public interface NailCustomerPreferenceMapper
    extends BaseMapperPlus<NailCustomerPreference, NailCustomerPreference> {

    @Select("""
        SELECT * FROM nail_customer_preference
        WHERE tenant_id = #{tenantId} AND customer_id = #{customerId}
          AND id = #{preferenceId} AND del_flag = '0'
        LIMIT 1 FOR UPDATE
        """)
    NailCustomerPreference selectForUpdate(@Param("tenantId") String tenantId,
                                            @Param("customerId") Long customerId,
                                            @Param("preferenceId") Long preferenceId);
}
