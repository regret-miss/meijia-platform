package org.ruoyi.nail.customer.mapper;

import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

public interface NailChannelUserMapper extends BaseMapperPlus<NailChannelUser, NailChannelUser> {

    @Select("""
        SELECT * FROM nail_channel_user
        WHERE tenant_id = #{tenantId} AND id = #{contactId} AND del_flag = '0'
        LIMIT 1 FOR UPDATE
        """)
    NailChannelUser selectForUpdate(@Param("tenantId") String tenantId,
                                    @Param("contactId") Long contactId);

    @Update("""
        UPDATE nail_channel_user
        SET status = #{toStatus}, update_by = #{operatorId}, update_time = #{now}
        WHERE tenant_id = #{tenantId} AND id = #{contactId} AND del_flag = '0'
          AND status = #{fromStatus}
        """)
    int updateStatus(@Param("tenantId") String tenantId,
                     @Param("contactId") Long contactId,
                     @Param("fromStatus") String fromStatus,
                     @Param("toStatus") String toStatus,
                     @Param("operatorId") Long operatorId,
                     @Param("now") Date now);
}
