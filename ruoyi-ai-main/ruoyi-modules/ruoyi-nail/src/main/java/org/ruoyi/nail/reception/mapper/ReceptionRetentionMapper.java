package org.ruoyi.nail.reception.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

public interface ReceptionRetentionMapper {
    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_channel_message
        SET raw_payload = NULL, update_time = #{now}
        WHERE raw_payload IS NOT NULL AND create_time < #{cutoff}
        ORDER BY create_time LIMIT #{limit}
        """)
    int redactRawPayloads(@Param("cutoff") Date cutoff, @Param("now") Date now, @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_channel_message
        SET content = '[REDACTED_BY_RETENTION_POLICY]', raw_payload = NULL, sender_nickname = '',
            external_user_id = CONCAT('retained:', LEFT(SHA2(CONCAT(tenant_id, ':', id), 256), 32)),
            failure_reason = '', request_hash = '', update_time = #{now}
        WHERE content <> '[REDACTED_BY_RETENTION_POLICY]' AND create_time < #{cutoff}
        ORDER BY create_time LIMIT #{limit}
        """)
    int redactMessageContent(@Param("cutoff") Date cutoff, @Param("now") Date now, @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_handoff_task
        SET summary_json = JSON_OBJECT(), recent_messages_json = JSON_ARRAY(), tools_json = JSON_ARRAY(),
            reason = 'REDACTED_BY_RETENTION_POLICY', resolution_note = '', close_reason = '', update_time = #{now}
        WHERE create_time < #{cutoff}
          AND (summary_json <> JSON_OBJECT() OR recent_messages_json <> JSON_ARRAY())
        ORDER BY create_time LIMIT #{limit}
        """)
    int redactHandoffContent(@Param("cutoff") Date cutoff, @Param("now") Date now, @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    @Delete("""
        DELETE FROM nail_reception_run_step
        WHERE id IN (SELECT id FROM (
          SELECT id FROM nail_reception_run_step WHERE create_time < #{cutoff}
          ORDER BY create_time LIMIT #{limit}
        ) expired_steps)
        """)
    int deleteRunSteps(@Param("cutoff") Date cutoff, @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    @Delete("""
        DELETE FROM nail_reception_run
        WHERE id IN (SELECT id FROM (
          SELECT r.id FROM nail_reception_run r
          LEFT JOIN nail_reception_run_step s ON s.tenant_id = r.tenant_id AND s.run_id = r.id
          WHERE r.create_time < #{cutoff} AND s.id IS NULL
          ORDER BY r.create_time LIMIT #{limit}
        ) expired_runs)
        """)
    int deleteRuns(@Param("cutoff") Date cutoff, @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_reception_feedback
        SET question_masked = '[REDACTED_BY_RETENTION_POLICY]',
            original_reply_masked = '[REDACTED_BY_RETENTION_POLICY]',
            corrected_reply_masked = '[REDACTED_BY_RETENTION_POLICY]',
            resolution_note = '', knowledge_evidence_json = JSON_ARRAY(), update_time = #{now}
        WHERE expires_time IS NOT NULL AND expires_time <= #{now}
          AND question_masked <> '[REDACTED_BY_RETENTION_POLICY]'
        ORDER BY expires_time LIMIT #{limit}
        """)
    int redactFeedbackContent(@Param("now") Date now, @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "true")
    @Update("""
        UPDATE nail_data_subject_request
        SET result_json = NULL, status = 'EXPIRED', update_time = #{now}
        WHERE request_type = 'EXPORT' AND status = 'COMPLETED' AND expires_time <= #{now}
          AND result_json IS NOT NULL
        ORDER BY expires_time LIMIT #{limit}
        """)
    int expireExportSnapshots(@Param("now") Date now, @Param("limit") int limit);
}
