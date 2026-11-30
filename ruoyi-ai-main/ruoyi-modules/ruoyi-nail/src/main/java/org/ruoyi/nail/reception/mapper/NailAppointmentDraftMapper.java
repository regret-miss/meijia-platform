package org.ruoyi.nail.reception.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.reception.domain.NailAppointmentDraft;

import java.util.Date;
import java.util.List;

public interface NailAppointmentDraftMapper extends BaseMapperPlus<NailAppointmentDraft, NailAppointmentDraft> {
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
        SELECT id, tenant_id, conversation_id, customer_id, service_variant_id, technician_id, slot_id,
               remark, status, version, confirmation_hash, expires_time, appointment_id, abandon_reason,
               create_time, update_time
        FROM nail_appointment_draft
        WHERE status IN ('NEW','SERVICE_IDENTIFIED','SLOT_SELECTED','WAIT_CONFIRM')
          AND expires_time IS NOT NULL AND expires_time <= #{now}
        ORDER BY expires_time ASC
        LIMIT #{limit}
        """)
    List<NailAppointmentDraft> selectExpired(@Param("now") Date now, @Param("limit") int limit);

    @Update("""
        UPDATE nail_appointment_draft
        SET status = 'ABANDONED', version = version + 1, confirmation_hash = '',
            abandon_reason = #{reason}, update_time = #{now}
        WHERE tenant_id = #{tenantId} AND id = #{draftId} AND version = #{version}
          AND status IN ('NEW','SERVICE_IDENTIFIED','SLOT_SELECTED','WAIT_CONFIRM')
          AND expires_time IS NOT NULL AND expires_time <= #{now}
        """)
    int expire(@Param("tenantId") String tenantId, @Param("draftId") Long draftId,
               @Param("version") Integer version, @Param("reason") String reason,
               @Param("now") Date now);
}
