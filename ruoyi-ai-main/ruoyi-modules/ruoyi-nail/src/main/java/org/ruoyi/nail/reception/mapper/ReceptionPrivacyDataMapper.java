package org.ruoyi.nail.reception.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

public interface ReceptionPrivacyDataMapper {

    @Select("""
        SELECT id, channel_code, external_user_id, union_id, nickname, avatar_url, phone_masked, status,
               create_time, update_time
        FROM nail_channel_user
        WHERE tenant_id = #{tenantId} AND id = #{channelUserId}
        LIMIT 1
        """)
    Map<String, Object> selectChannelUser(@Param("tenantId") String tenantId,
                                          @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT id, name, phone_masked, tags_json, preference_json, visit_count, consume_total_cent,
               last_visit_time, next_refill_date, dormant_flag, status, create_time, update_time
        FROM nail_customer_profile
        WHERE tenant_id = #{tenantId} AND channel_user_id = #{channelUserId}
        """)
    List<Map<String, Object>> selectCustomers(@Param("tenantId") String tenantId,
                                              @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT id, channel_code, status, last_message_time, last_response_time, unresolved_count,
               handoff_task_id, create_time, update_time
        FROM nail_conversation
        WHERE tenant_id = #{tenantId} AND channel_user_id = #{channelUserId}
        ORDER BY create_time
        """)
    List<Map<String, Object>> selectConversations(@Param("tenantId") String tenantId,
                                                  @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT m.id, m.channel_code, m.external_message_id, m.direction, m.message_type, m.content,
               m.raw_payload, m.received_time, m.processed_status, m.sent_time, m.create_time
        FROM nail_channel_message m
        JOIN nail_channel_user u ON u.tenant_id = m.tenant_id AND u.id = #{channelUserId}
        WHERE m.tenant_id = #{tenantId}
          AND (m.channel_user_id = u.id
               OR (m.channel_code = u.channel_code AND m.external_user_id = u.external_user_id))
        ORDER BY m.received_time, m.id
        """)
    List<Map<String, Object>> selectMessages(@Param("tenantId") String tenantId,
                                             @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT h.id, h.trigger_type, h.reason, h.summary_json, h.recent_messages_json, h.tools_json,
               h.status, h.assignee_id, h.first_response_deadline, h.assigned_time, h.escalation_level,
               h.resolved_by, h.resolved_time, h.resolution_note, h.close_reason, h.create_time
        FROM nail_handoff_task h
        JOIN nail_conversation c ON c.tenant_id = h.tenant_id AND c.id = h.conversation_id
        WHERE h.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        ORDER BY h.create_time
        """)
    List<Map<String, Object>> selectHandoffs(@Param("tenantId") String tenantId,
                                             @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT r.id, r.status, r.route, r.model_code, r.prompt_version, r.started_time, r.finished_time,
               r.latency_ms, r.input_token, r.output_token, r.estimated_cost_cent, r.failure_code,
               r.failure_reason, r.trace_id, r.create_time
        FROM nail_reception_run r
        JOIN nail_conversation c ON c.tenant_id = r.tenant_id AND c.id = r.conversation_id
        WHERE r.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        ORDER BY r.create_time
        """)
    List<Map<String, Object>> selectRuns(@Param("tenantId") String tenantId,
                                         @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT s.id, s.run_id, s.step_no, s.step_type, s.capability, s.tool_name, s.input_summary,
               s.output_summary, s.evidence_json, s.status, s.latency_ms, s.failure_code, s.create_time
        FROM nail_reception_run_step s
        JOIN nail_reception_run r ON r.tenant_id = s.tenant_id AND r.id = s.run_id
        JOIN nail_conversation c ON c.tenant_id = r.tenant_id AND c.id = r.conversation_id
        WHERE s.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        ORDER BY s.run_id, s.step_no
        """)
    List<Map<String, Object>> selectRunSteps(@Param("tenantId") String tenantId,
                                             @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT f.id, f.run_id, f.inbound_message_id, f.outbound_message_id, f.question_masked,
               f.original_reply_masked, f.corrected_reply_masked, f.reason_category, f.root_cause,
               f.resolution_action, f.route, f.policy_result, f.knowledge_evidence_json, f.status,
               f.resolution_note, f.regression_case_id, f.reviewed_time, f.expires_time, f.create_time
        FROM nail_reception_feedback f
        JOIN nail_reception_run r ON r.tenant_id = f.tenant_id AND r.id = f.run_id
        JOIN nail_conversation c ON c.tenant_id = r.tenant_id AND c.id = r.conversation_id
        WHERE f.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        ORDER BY f.create_time, f.id
        """)
    List<Map<String, Object>> selectFeedback(@Param("tenantId") String tenantId,
                                             @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT t.id, t.feedback_id, t.action, t.from_status, t.to_status, t.reason, t.create_time
        FROM nail_reception_feedback_transition t
        JOIN nail_reception_feedback f ON f.tenant_id = t.tenant_id AND f.id = t.feedback_id
        JOIN nail_reception_run r ON r.tenant_id = f.tenant_id AND r.id = f.run_id
        JOIN nail_conversation c ON c.tenant_id = r.tenant_id AND c.id = r.conversation_id
        WHERE t.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        ORDER BY t.create_time, t.id
        """)
    List<Map<String, Object>> selectFeedbackTransitions(@Param("tenantId") String tenantId,
                                                        @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT g.id, g.source_feedback_id, g.case_key, g.question_masked, g.expected_reply_masked,
               g.expected_route, g.knowledge_evidence_json, g.root_cause, g.status,
               g.approved_time, g.create_time
        FROM nail_reception_regression_case g
        JOIN nail_reception_feedback f ON f.tenant_id = g.tenant_id AND f.id = g.source_feedback_id
        JOIN nail_reception_run r ON r.tenant_id = f.tenant_id AND r.id = f.run_id
        JOIN nail_conversation c ON c.tenant_id = r.tenant_id AND c.id = r.conversation_id
        WHERE g.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        ORDER BY g.create_time, g.id
        """)
    List<Map<String, Object>> selectRegressionCases(@Param("tenantId") String tenantId,
                                                    @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT d.id, d.customer_id, d.service_variant_id, d.technician_id, d.slot_id, d.remark,
               d.status, d.expires_time, d.appointment_id, d.abandon_reason, d.create_time, d.update_time
        FROM nail_appointment_draft d
        JOIN nail_conversation c ON c.tenant_id = d.tenant_id AND c.id = d.conversation_id
        WHERE d.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        ORDER BY d.create_time
        """)
    List<Map<String, Object>> selectDrafts(@Param("tenantId") String tenantId,
                                           @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT a.id, a.technician_id, a.slot_id, a.service_variant_id, a.status, a.appointment_time,
               a.remark, a.cancel_reason, a.create_time, a.update_time
        FROM nail_appointment a
        JOIN nail_customer_profile p ON p.tenant_id = a.tenant_id AND p.id = a.customer_id
        WHERE a.tenant_id = #{tenantId} AND p.channel_user_id = #{channelUserId}
        ORDER BY a.appointment_time
        """)
    List<Map<String, Object>> selectAppointments(@Param("tenantId") String tenantId,
                                                 @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT w.id, w.service_variant_id, w.preferred_start_time, w.preferred_end_time, w.status,
               w.notified_time, w.expire_time, w.create_time, w.update_time
        FROM nail_waitlist w
        JOIN nail_customer_profile p ON p.tenant_id = w.tenant_id AND p.id = w.customer_id
        WHERE w.tenant_id = #{tenantId} AND p.channel_user_id = #{channelUserId}
        ORDER BY w.create_time
        """)
    List<Map<String, Object>> selectWaitlists(@Param("tenantId") String tenantId,
                                              @Param("channelUserId") Long channelUserId);

    @Select("""
        SELECT t.id, t.channel_code, t.task_type, t.scheduled_time, t.status, t.delivered_time,
               t.failure_reason, t.payload_json, t.cancel_reason, t.create_time, t.update_time
        FROM nail_touch_task t
        JOIN nail_customer_profile p ON p.tenant_id = t.tenant_id AND p.id = t.customer_id
        WHERE t.tenant_id = #{tenantId} AND p.channel_user_id = #{channelUserId}
        ORDER BY t.create_time
        """)
    List<Map<String, Object>> selectTouchTasks(@Param("tenantId") String tenantId,
                                               @Param("channelUserId") Long channelUserId);

    @Delete("""
        DELETE g FROM nail_reception_regression_case g
        JOIN nail_reception_feedback f ON f.tenant_id = g.tenant_id AND f.id = g.source_feedback_id
        JOIN nail_reception_run r ON r.tenant_id = f.tenant_id AND r.id = f.run_id
        JOIN nail_conversation c ON c.tenant_id = r.tenant_id AND c.id = r.conversation_id
        WHERE g.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        """)
    int deleteRegressionCases(@Param("tenantId") String tenantId,
                              @Param("channelUserId") Long channelUserId);

    @Delete("""
        DELETE t FROM nail_reception_feedback_transition t
        JOIN nail_reception_feedback f ON f.tenant_id = t.tenant_id AND f.id = t.feedback_id
        JOIN nail_reception_run r ON r.tenant_id = f.tenant_id AND r.id = f.run_id
        JOIN nail_conversation c ON c.tenant_id = r.tenant_id AND c.id = r.conversation_id
        WHERE t.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        """)
    int deleteFeedbackTransitions(@Param("tenantId") String tenantId,
                                  @Param("channelUserId") Long channelUserId);

    @Delete("""
        DELETE f FROM nail_reception_feedback f
        JOIN nail_reception_run r ON r.tenant_id = f.tenant_id AND r.id = f.run_id
        JOIN nail_conversation c ON c.tenant_id = r.tenant_id AND c.id = r.conversation_id
        WHERE f.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        """)
    int deleteFeedback(@Param("tenantId") String tenantId,
                       @Param("channelUserId") Long channelUserId);

    @Delete("""
        DELETE s FROM nail_reception_run_step s
        JOIN nail_reception_run r ON r.tenant_id = s.tenant_id AND r.id = s.run_id
        JOIN nail_conversation c ON c.tenant_id = r.tenant_id AND c.id = r.conversation_id
        WHERE s.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        """)
    int deleteRunSteps(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);

    @Delete("""
        DELETE r FROM nail_reception_run r
        JOIN nail_conversation c ON c.tenant_id = r.tenant_id AND c.id = r.conversation_id
        WHERE r.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        """)
    int deleteRuns(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);

    @Delete("""
        DELETE t FROM nail_conversation_transition t
        JOIN nail_conversation c ON c.tenant_id = t.tenant_id AND c.id = t.conversation_id
        WHERE t.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        """)
    int deleteConversationTransitions(@Param("tenantId") String tenantId,
                                      @Param("channelUserId") Long channelUserId);

    @Delete("""
        DELETE t FROM nail_appointment_draft_transition t
        JOIN nail_appointment_draft d ON d.tenant_id = t.tenant_id AND d.id = t.draft_id
        JOIN nail_conversation c ON c.tenant_id = d.tenant_id AND c.id = d.conversation_id
        WHERE t.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        """)
    int deleteDraftTransitions(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);

    @Delete("""
        DELETE d FROM nail_appointment_draft d
        JOIN nail_conversation c ON c.tenant_id = d.tenant_id AND c.id = d.conversation_id
        WHERE d.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        """)
    int deleteDrafts(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);

    @Delete("""
        DELETE h FROM nail_handoff_task h
        JOIN nail_conversation c ON c.tenant_id = h.tenant_id AND c.id = h.conversation_id
        WHERE h.tenant_id = #{tenantId} AND c.channel_user_id = #{channelUserId}
        """)
    int deleteHandoffs(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);

    @Delete("""
        DELETE m FROM nail_channel_message m
        JOIN nail_channel_user u ON u.tenant_id = m.tenant_id AND u.id = #{channelUserId}
        WHERE m.tenant_id = #{tenantId}
          AND (m.channel_user_id = u.id
               OR (m.channel_code = u.channel_code AND m.external_user_id = u.external_user_id))
        """)
    int deleteMessages(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);

    @Delete("""
        DELETE FROM nail_conversation
        WHERE tenant_id = #{tenantId} AND channel_user_id = #{channelUserId}
        """)
    int deleteConversations(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);

    @Update("""
        UPDATE nail_appointment a
        JOIN nail_customer_profile p ON p.tenant_id = a.tenant_id AND p.id = a.customer_id
        SET a.remark = '', a.cancel_reason = '', a.update_time = NOW()
        WHERE a.tenant_id = #{tenantId} AND p.channel_user_id = #{channelUserId}
        """)
    int scrubAppointments(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);

    @Update("""
        UPDATE nail_appointment_transition t
        JOIN nail_appointment a ON a.tenant_id = t.tenant_id AND a.id = t.appointment_id
        JOIN nail_customer_profile p ON p.tenant_id = a.tenant_id AND p.id = a.customer_id
        SET t.reason = 'DATA_SUBJECT_REDACTED'
        WHERE t.tenant_id = #{tenantId} AND p.channel_user_id = #{channelUserId}
        """)
    int scrubAppointmentTransitions(@Param("tenantId") String tenantId,
                                    @Param("channelUserId") Long channelUserId);

    @Update("""
        UPDATE nail_checkin c
        JOIN nail_customer_profile p ON p.tenant_id = c.tenant_id AND p.id = c.customer_id
        SET c.remark = ''
        WHERE c.tenant_id = #{tenantId} AND p.channel_user_id = #{channelUserId}
        """)
    int scrubCheckins(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);

    @Update("""
        UPDATE nail_touch_task t
        JOIN nail_customer_profile p ON p.tenant_id = t.tenant_id AND p.id = t.customer_id
        SET t.status = CASE WHEN t.status IN ('PENDING','PROCESSING','FAILED') THEN 'CANCELLED' ELSE t.status END,
            t.payload_json = NULL, t.failure_reason = '', t.cancel_reason = 'DATA_SUBJECT_ERASURE',
            t.next_attempt_time = NULL, t.update_time = NOW()
        WHERE t.tenant_id = #{tenantId} AND p.channel_user_id = #{channelUserId}
        """)
    int scrubTouchTasks(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);

    @Update("""
        UPDATE nail_waitlist w
        JOIN nail_customer_profile p ON p.tenant_id = w.tenant_id AND p.id = w.customer_id
        SET w.status = 'CANCELLED', w.del_flag = '1', w.update_time = NOW()
        WHERE w.tenant_id = #{tenantId} AND p.channel_user_id = #{channelUserId}
        """)
    int cancelWaitlists(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);

    @Update("""
        UPDATE nail_customer_profile
        SET name = '[DELETED]', phone_masked = '', tags_json = JSON_ARRAY(), preference_json = JSON_OBJECT(),
            last_visit_time = NULL, next_refill_date = NULL, dormant_flag = 0, status = 'DELETED',
            del_flag = '1', update_time = NOW()
        WHERE tenant_id = #{tenantId} AND channel_user_id = #{channelUserId}
        """)
    int anonymizeCustomers(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);

    @Update("""
        UPDATE nail_channel_user
        SET external_user_id = CONCAT('deleted:', LEFT(#{subjectHash}, 32)), union_id = '', nickname = '',
            avatar_url = '', phone_masked = '', status = 'BLOCKED', del_flag = '1', update_time = NOW()
        WHERE tenant_id = #{tenantId} AND id = #{channelUserId}
        """)
    int anonymizeChannelUser(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId,
                             @Param("subjectHash") String subjectHash);

    @Update("""
        UPDATE nail_data_subject_request
        SET result_json = NULL, status = CASE WHEN request_type = 'EXPORT' THEN 'EXPIRED' ELSE status END,
            update_time = NOW()
        WHERE tenant_id = #{tenantId} AND channel_user_id = #{channelUserId} AND result_json IS NOT NULL
        """)
    int clearPriorExports(@Param("tenantId") String tenantId, @Param("channelUserId") Long channelUserId);
}
