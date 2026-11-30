package org.ruoyi.nail.creation.consumer;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import lombok.Data;
import org.apache.ibatis.annotations.*;
import java.time.LocalDate;
import java.util.List;

@Mapper
@InterceptorIgnore(tenantLine="true")
public interface DesignBudgetMapper {
    @Data class TaskState { private String status; private Integer retryCount; }
    @Data class BudgetRow { private Long estimatedCostCent; private Integer invocationCount; }
    @Data class Handoff {
        private Long taskId; private Long sessionId; private String reason; private String state;
        private Long operatorId; private Integer version; private String claimRequestId;
    }
    @Select("SELECT session_id FROM nail_design_attempt WHERE tenant_id=#{tenant} AND task_id=#{task}")
    Long session(@Param("tenant") String tenant,@Param("task") Long task);
    @Select("SELECT status,retry_count FROM nail_creation_task WHERE tenant_id=#{tenant} AND id=#{task} AND del_flag='0' FOR UPDATE")
    TaskState lockTask(@Param("tenant") String tenant,@Param("task") Long task);
    @Insert("INSERT INTO nail_design_ai_budget(tenant_id,budget_day) VALUES(#{tenant},#{day}) ON DUPLICATE KEY UPDATE tenant_id=tenant_id")
    int ensureBudget(@Param("tenant") String tenant,@Param("day") LocalDate day);
    @Select("SELECT * FROM nail_design_ai_budget WHERE tenant_id=#{tenant} AND budget_day=#{day} FOR UPDATE")
    BudgetRow lockBudget(@Param("tenant") String tenant,@Param("day") LocalDate day);
    @Update("""
        UPDATE nail_design_ai_budget SET estimated_cost_cent=estimated_cost_cent+#{cost},invocation_count=invocation_count+1
        WHERE tenant_id=#{tenant} AND budget_day=#{day}
        """)
    int spend(@Param("tenant") String tenant,@Param("day") LocalDate day,@Param("cost") int cost);
    @Select("""
        SELECT COUNT(*) FROM nail_design_ai_call WHERE tenant_id=#{tenant} AND task_id=#{task}
          AND output_index=#{output} AND (state IN ('IN_FLIGHT','SUCCEEDED')
            OR (recovery_number=#{recovery} AND provider_code=#{provider} AND model_code=#{model}))
        """)
    int uncertainOrDuplicate(@Param("tenant") String tenant,@Param("task") Long task,@Param("output") int output,
        @Param("recovery") int recovery,@Param("provider") String provider,@Param("model") String model);
    @Insert("""
        INSERT INTO nail_design_ai_call(id,tenant_id,session_id,task_id,output_index,recovery_number,provider_code,model_code,
          budget_day,estimated_cost_cent,daily_limit_cent)
        VALUES(#{id},#{tenant},#{session},#{task},#{output},#{recovery},#{provider},#{model},#{day},#{cost},#{limit})
        """)
    int recordCall(@Param("id") Long id,@Param("tenant") String tenant,@Param("session") Long session,@Param("task") Long task,
        @Param("output") int output,@Param("recovery") int recovery,@Param("provider") String provider,@Param("model") String model,
        @Param("day") LocalDate day,@Param("cost") int cost,@Param("limit") long limit);
    @Update("UPDATE nail_design_ai_call SET state=#{state},duration_ms=#{duration},finish_time=CURRENT_TIMESTAMP(3) WHERE id=#{id} AND state='IN_FLIGHT'")
    int finish(@Param("id") Long id,@Param("state") String state,@Param("duration") long duration);
    @Update("UPDATE nail_creation_task SET estimated_cost_cent=estimated_cost_cent+#{cost} WHERE tenant_id=#{tenant} AND id=#{task}")
    int addTaskCost(@Param("tenant") String tenant,@Param("task") Long task,@Param("cost") int cost);
    @Insert("""
        INSERT INTO nail_design_handoff(task_id,tenant_id,session_id,reason) VALUES(#{task},#{tenant},#{session},#{reason})
        ON DUPLICATE KEY UPDATE task_id=task_id
        """)
    int handoff(@Param("tenant") String tenant,@Param("session") Long session,@Param("task") Long task,@Param("reason") String reason);
    @Select("SELECT * FROM nail_design_handoff WHERE tenant_id=#{tenant} AND task_id=#{task} FOR UPDATE")
    Handoff lockHandoff(@Param("tenant") String tenant,@Param("task") Long task);
    @Select("""
        SELECT h.* FROM nail_design_handoff h JOIN nail_consumer_design_session s ON s.tenant_id=h.tenant_id AND s.id=h.session_id
        WHERE h.tenant_id=#{tenant} AND h.task_id>#{after} AND s.task_id=h.task_id AND s.confirmed_version_id IS NULL
        ORDER BY h.task_id LIMIT 50
        """)
    List<Handoff> queue(@Param("tenant") String tenant,@Param("after") Long after);
    @Update("""
        UPDATE nail_design_handoff SET state='CLAIMED',operator_id=#{actor},version=version+1,claimed_time=CURRENT_TIMESTAMP(3),claim_request_id=#{request}
        WHERE tenant_id=#{tenant} AND task_id=#{task} AND state='OPEN' AND version=#{version}
        """)
    int claim(@Param("tenant") String tenant,@Param("task") Long task,@Param("actor") Long actor,@Param("version") int version,@Param("request") String request);
}
