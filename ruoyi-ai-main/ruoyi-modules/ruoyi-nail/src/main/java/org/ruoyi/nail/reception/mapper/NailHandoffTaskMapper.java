package org.ruoyi.nail.reception.mapper;

import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.reception.domain.NailHandoffTask;
import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Date;
import java.util.List;

public interface NailHandoffTaskMapper extends BaseMapperPlus<NailHandoffTask, NailHandoffTask> {
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
        SELECT id, tenant_id, conversation_id, status, assignee_id, first_response_deadline,
               escalation_level
        FROM nail_handoff_task
        WHERE status IN ('OPEN','ASSIGNED') AND escalation_level = 0
          AND first_response_deadline IS NOT NULL AND first_response_deadline <= #{now}
        ORDER BY first_response_deadline ASC
        LIMIT #{limit}
        """)
    List<NailHandoffTask> selectSlaBreaches(@Param("now") Date now, @Param("limit") int limit);
}
