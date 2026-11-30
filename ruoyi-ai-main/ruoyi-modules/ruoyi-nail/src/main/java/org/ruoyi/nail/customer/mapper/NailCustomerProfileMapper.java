package org.ruoyi.nail.customer.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;

import java.util.Date;

public interface NailCustomerProfileMapper extends BaseMapperPlus<NailCustomerProfile, NailCustomerProfile> {

    /**
     * 按渠道用户 ID 查客户档案（预约流程编排用：conversation.channelUserId → customerId）。
     */
    @Select("""
        SELECT id, tenant_id, channel_user_id, name, phone_masked, tags_json, preference_json,
               visit_count, consume_total_cent, last_visit_time, next_refill_date, dormant_flag, status
        FROM nail_customer_profile
        WHERE tenant_id = #{tenantId} AND channel_user_id = #{channelUserId}
          AND del_flag = '0' AND status = 'ACTIVE'
        LIMIT 1
        """)
    NailCustomerProfile selectByChannelUserId(@Param("tenantId") String tenantId,
                                              @Param("channelUserId") Long channelUserId);

    @Update("""
        UPDATE nail_customer_profile
        SET visit_count = visit_count + 1,
            consume_total_cent = consume_total_cent + #{amountCent},
            last_visit_time = #{visitTime}, next_refill_date = #{nextRefillDate},
            dormant_flag = 0, update_time = #{visitTime}
        WHERE id = #{customerId} AND tenant_id = #{tenantId} AND del_flag = '0' AND status = 'ACTIVE'
        """)
    int recordVisit(@Param("tenantId") String tenantId,
                    @Param("customerId") Long customerId,
                    @Param("amountCent") Integer amountCent,
                    @Param("visitTime") Date visitTime,
                    @Param("nextRefillDate") Date nextRefillDate);
}
