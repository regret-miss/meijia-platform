package org.ruoyi.nail.booking.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.booking.domain.NailAppointment;

import java.util.Collection;
import java.util.Date;

public interface NailAppointmentMapper extends BaseMapperPlus<NailAppointment, NailAppointment> {

    @Update("""
        <script>
        UPDATE nail_appointment
        SET status = #{toStatus}, update_time = #{now}
        WHERE id = #{appointmentId} AND tenant_id = #{tenantId} AND del_flag = '0'
          AND status IN
          <foreach collection="fromStatuses" item="status" open="(" separator="," close=")">
            #{status}
          </foreach>
        </script>
        """)
    int transitionStatus(@Param("tenantId") String tenantId,
                         @Param("appointmentId") Long appointmentId,
                         @Param("fromStatuses") Collection<String> fromStatuses,
                         @Param("toStatus") String toStatus,
                         @Param("now") Date now);

    @Update("""
        UPDATE nail_appointment
        SET status = 'CANCELLED', cancel_reason = #{reason}, update_time = #{now}
        WHERE id = #{appointmentId} AND tenant_id = #{tenantId} AND del_flag = '0'
          AND status IN ('PENDING_CONFIRM', 'BOOKED')
        """)
    int cancelIfActive(@Param("tenantId") String tenantId,
                       @Param("appointmentId") Long appointmentId,
                       @Param("reason") String reason,
                       @Param("now") Date now);
}
