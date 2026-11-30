package org.ruoyi.nail.booking.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.booking.domain.NailScheduleSlot;

import java.util.Date;
import java.util.List;

public interface NailScheduleSlotMapper extends BaseMapperPlus<NailScheduleSlot, NailScheduleSlot> {

    @Update("""
        UPDATE nail_schedule_slot
        SET booked_count = booked_count + 1, update_time = #{now}
        WHERE id = #{slotId} AND tenant_id = #{tenantId} AND del_flag = '0'
          AND status = 'OPEN' AND start_time > #{now} AND booked_count < capacity
        """)
    int incrementBookedCountIfAvailable(@Param("tenantId") String tenantId,
                                        @Param("slotId") Long slotId,
                                        @Param("now") Date now);

    @Update("""
        UPDATE nail_schedule_slot
        SET booked_count = booked_count - 1, update_time = #{now}
        WHERE id = #{slotId} AND tenant_id = #{tenantId} AND del_flag = '0' AND booked_count > 0
        """)
    int decrementBookedCountIfPositive(@Param("tenantId") String tenantId,
                                       @Param("slotId") Long slotId,
                                       @Param("now") Date now);

    /**
     * 查时间窗内可用（未满）的时段，按开始时间正序。
     * 供槽位文本（如"明天下午"）映射到具体时段用。
     */
    @Select("""
        SELECT id, tenant_id, request_id, request_hash, technician_id, start_time, end_time,
               capacity, booked_count, status, del_flag
        FROM nail_schedule_slot
        WHERE tenant_id = #{tenantId} AND status = 'OPEN' AND del_flag = '0'
          AND start_time >= #{from} AND start_time < #{to}
          AND booked_count < capacity
        ORDER BY start_time ASC, technician_id ASC
        LIMIT #{limit}
        """)
    List<NailScheduleSlot> selectAvailableBetween(@Param("tenantId") String tenantId,
                                                  @Param("from") Date from,
                                                  @Param("to") Date to,
                                                  @Param("limit") int limit);
}
