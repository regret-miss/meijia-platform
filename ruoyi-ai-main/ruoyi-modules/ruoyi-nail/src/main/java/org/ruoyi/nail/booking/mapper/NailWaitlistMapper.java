package org.ruoyi.nail.booking.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.booking.domain.NailWaitlist;

import java.util.Date;
import java.util.List;

public interface NailWaitlistMapper extends BaseMapperPlus<NailWaitlist, NailWaitlist> {

    /**
     * 查指定服务、指定时间窗内仍在等待（未通知）的候补，按登记时间正序。
     * 用于取消/爽约释放名额后，通知下一位候补。
     */
    @Select("""
        SELECT id, tenant_id, request_id, request_hash, customer_id, service_variant_id,
               preferred_start_time, preferred_end_time, status, notified_time, expire_time, create_time
        FROM nail_waitlist
        WHERE tenant_id = #{tenantId} AND status = 'WAITING' AND del_flag = '0'
          AND service_variant_id = #{serviceVariantId}
          AND preferred_start_time <= #{slotStartTime}
          AND expire_time >= #{now}
        ORDER BY create_time ASC, id ASC
        LIMIT #{limit}
        """)
    List<NailWaitlist> selectWaitingByService(@Param("tenantId") String tenantId,
                                              @Param("serviceVariantId") Long serviceVariantId,
                                              @Param("slotStartTime") Date slotStartTime,
                                              @Param("now") Date now,
                                              @Param("limit") int limit);

    /**
     * 把候补从 WAITING 标记为 NOTIFIED（原子操作，防止并发重复通知）。
     */
    @Update("""
        UPDATE nail_waitlist
        SET status = 'NOTIFIED', notified_time = #{now}, update_time = #{now}
        WHERE id = #{waitlistId} AND tenant_id = #{tenantId} AND status = 'WAITING'
        """)
    int markNotified(@Param("tenantId") String tenantId, @Param("waitlistId") Long waitlistId,
                     @Param("now") Date now);
}