package org.ruoyi.nail.customer.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.customer.domain.NailCustomerChannelBinding;

public interface NailCustomerChannelBindingMapper
    extends BaseMapperPlus<NailCustomerChannelBinding, NailCustomerChannelBinding> {

    @Select("""
        SELECT * FROM nail_customer_channel_binding
        WHERE tenant_id = #{tenantId} AND channel_user_id = #{channelUserId} AND del_flag = '0'
        LIMIT 1 FOR UPDATE
        """)
    NailCustomerChannelBinding selectForUpdate(@Param("tenantId") String tenantId,
                                                @Param("channelUserId") Long channelUserId);
}
