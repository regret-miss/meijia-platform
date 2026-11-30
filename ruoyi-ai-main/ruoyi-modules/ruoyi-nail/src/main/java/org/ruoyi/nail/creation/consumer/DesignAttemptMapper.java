package org.ruoyi.nail.creation.consumer;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
@InterceptorIgnore(tenantLine="true")
public interface DesignAttemptMapper {
    @Insert("""
        INSERT INTO nail_design_attempt(task_id,tenant_id,session_id,attempt_number,site_key,
          hand_profile_version_id,culture_element_version_id,input_snapshot,input_hash,reason)
        VALUES(#{taskId},#{tenantId},#{sessionId},#{attemptNumber},#{siteKey},#{handProfileVersionId},
          #{cultureElementVersionId},#{inputSnapshot},#{inputHash},#{reason})
        """)
    int insert(DesignRows.Attempt row);

    String SELECT_ATTEMPT = """
        SELECT a.*,t.status task_status,t.prompt_raw,h.state handoff_state,h.reason handoff_reason,
          (SELECT COUNT(*) FROM nail_design_ai_call c WHERE c.tenant_id=a.tenant_id AND c.task_id=a.task_id) invocation_count,
          t.estimated_cost_cent
        FROM nail_design_attempt a
        JOIN nail_creation_task t ON t.tenant_id=a.tenant_id AND t.id=a.task_id AND t.del_flag='0'
        LEFT JOIN nail_design_handoff h ON h.tenant_id=a.tenant_id AND h.task_id=a.task_id
        """;

    @Select(SELECT_ATTEMPT + " WHERE a.tenant_id=#{tenant} AND a.task_id=#{task} FOR UPDATE")
    DesignRows.Attempt lock(@Param("tenant") String tenant, @Param("task") Long task);

    @Select(SELECT_ATTEMPT + " WHERE a.tenant_id=#{tenant} AND a.session_id=#{session} ORDER BY a.attempt_number FOR UPDATE")
    List<DesignRows.Attempt> history(@Param("tenant") String tenant, @Param("session") Long session);

    @Select("""
        SELECT s.id FROM nail_design_attempt a JOIN nail_consumer_design_session s
          ON s.tenant_id=a.tenant_id AND s.id=a.session_id
        WHERE a.tenant_id=#{tenant} AND a.task_id=#{task} AND s.consumer_id=#{consumer}
        """)
    Long ownerSession(@Param("tenant") String tenant, @Param("consumer") Long consumer, @Param("task") Long task);
}
