package org.ruoyi.nail.reception.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.reception.domain.NailReceptionTenantMode;

import java.util.Date;

public interface NailReceptionTenantModeMapper
    extends BaseMapperPlus<NailReceptionTenantMode, NailReceptionTenantMode> {

    @InterceptorIgnore(tenantLine = "true")
    @Select("""
        SELECT id, tenant_id, mode, reason, automatic, consecutive_model_failures,
               failure_window_start, consecutive_quality_failures, quality_window_start,
               escalation_assignee_id, triggered_time, recovered_time, version, create_time, update_time
        FROM nail_reception_tenant_mode
        WHERE tenant_id = #{tenantId}
        LIMIT 1
        """)
    NailReceptionTenantMode selectMode(@Param("tenantId") String tenantId);

    @InterceptorIgnore(tenantLine = "true")
    @Insert("""
        INSERT INTO nail_reception_tenant_mode
          (id, tenant_id, mode, reason, automatic, consecutive_model_failures,
           failure_window_start, version, create_time, update_time)
        VALUES
          (#{id}, #{tenantId}, 'NORMAL', '', 0, 1, #{now}, 1, #{now}, #{now})
        ON DUPLICATE KEY UPDATE
          consecutive_model_failures = CASE
            WHEN failure_window_start IS NULL OR failure_window_start < #{windowCutoff} THEN 1
            ELSE consecutive_model_failures + 1 END,
          failure_window_start = CASE
            WHEN failure_window_start IS NULL OR failure_window_start < #{windowCutoff} THEN #{now}
            ELSE failure_window_start END,
          version = version + 1,
          update_time = #{now}
        """)
    int recordModelFailure(@Param("id") Long id, @Param("tenantId") String tenantId,
                           @Param("windowCutoff") Date windowCutoff, @Param("now") Date now);

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_reception_tenant_mode
        SET mode = 'RULES_ONLY', reason = #{reason}, automatic = 1,
            triggered_time = #{now}, recovered_time = NULL, version = version + 1, update_time = #{now}
        WHERE tenant_id = #{tenantId} AND mode = 'NORMAL'
          AND consecutive_model_failures >= #{threshold}
        """)
    int activateAutomaticRulesOnly(@Param("tenantId") String tenantId, @Param("threshold") int threshold,
                                   @Param("reason") String reason, @Param("now") Date now);

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_reception_tenant_mode
        SET consecutive_model_failures = 0, failure_window_start = NULL, update_time = #{now}
        WHERE tenant_id = #{tenantId} AND mode = 'NORMAL' AND consecutive_model_failures <> 0
        """)
    int recordModelSuccess(@Param("tenantId") String tenantId, @Param("now") Date now);

    @InterceptorIgnore(tenantLine = "true")
    @Insert("""
        INSERT INTO nail_reception_tenant_mode
          (id, tenant_id, mode, reason, automatic, consecutive_model_failures, failure_window_start,
           consecutive_quality_failures, quality_window_start, version, create_time, update_time)
        VALUES
          (#{id}, #{tenantId}, 'NORMAL', '', 0, 0, NULL, 1, #{now}, 1, #{now}, #{now})
        ON DUPLICATE KEY UPDATE
          consecutive_quality_failures = CASE
            WHEN quality_window_start IS NULL OR quality_window_start < #{windowCutoff} THEN 1
            ELSE consecutive_quality_failures + 1 END,
          quality_window_start = CASE
            WHEN quality_window_start IS NULL OR quality_window_start < #{windowCutoff} THEN #{now}
            ELSE quality_window_start END,
          version = version + 1, update_time = #{now}
        """)
    int recordQualityFailure(@Param("id") Long id, @Param("tenantId") String tenantId,
                             @Param("windowCutoff") Date windowCutoff, @Param("now") Date now);

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_reception_tenant_mode
        SET mode = 'RULES_ONLY', reason = #{reason}, automatic = 1,
            triggered_time = #{now}, recovered_time = NULL, version = version + 1, update_time = #{now}
        WHERE tenant_id = #{tenantId} AND mode = 'NORMAL'
          AND consecutive_quality_failures >= #{threshold}
        """)
    int activateQualityRulesOnly(@Param("tenantId") String tenantId, @Param("threshold") int threshold,
                                 @Param("reason") String reason, @Param("now") Date now);

    @InterceptorIgnore(tenantLine = "true")
    @Insert("""
        INSERT INTO nail_reception_tenant_mode
          (id, tenant_id, mode, reason, automatic, consecutive_model_failures,
           failure_window_start, triggered_time, recovered_time, version, create_time, update_time)
        VALUES
          (#{id}, #{tenantId}, #{mode}, #{reason}, 0, 0, NULL,
           CASE WHEN #{mode} = 'RULES_ONLY' THEN #{now} ELSE NULL END,
           CASE WHEN #{mode} = 'NORMAL' THEN #{now} ELSE NULL END, 1, #{now}, #{now})
        ON DUPLICATE KEY UPDATE
          mode = #{mode}, reason = #{reason}, automatic = 0,
          consecutive_model_failures = 0, failure_window_start = NULL,
          consecutive_quality_failures = 0, quality_window_start = NULL,
          triggered_time = CASE WHEN #{mode} = 'RULES_ONLY' THEN #{now} ELSE triggered_time END,
          recovered_time = CASE WHEN #{mode} = 'NORMAL' THEN #{now} ELSE NULL END,
          version = version + 1, update_time = #{now}
        """)
    int setManualMode(@Param("id") Long id, @Param("tenantId") String tenantId,
                      @Param("mode") String mode, @Param("reason") String reason,
                      @Param("now") Date now);

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_reception_tenant_mode
        SET escalation_assignee_id = #{assigneeId}, update_time = #{now}
        WHERE tenant_id = #{tenantId}
        """)
    int updateEscalationAssignee(@Param("tenantId") String tenantId,
                                 @Param("assigneeId") Long assigneeId, @Param("now") Date now);
}
