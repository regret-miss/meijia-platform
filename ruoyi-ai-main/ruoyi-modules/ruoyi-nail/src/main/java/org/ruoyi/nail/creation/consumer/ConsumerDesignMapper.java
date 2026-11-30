package org.ruoyi.nail.creation.consumer;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
@InterceptorIgnore(tenantLine = "true")
public interface ConsumerDesignMapper {
    @Insert("""
        INSERT INTO nail_consumer_design_session
          (id,tenant_id,consumer_id,site_key,hand_profile_version_id,culture_element_version_id,prompt_text,input_snapshot,input_hash)
        VALUES (#{id},#{tenantId},#{consumerId},#{siteKey},#{handProfileVersionId},#{cultureElementVersionId},#{promptText},#{inputSnapshot},#{inputHash})
        """)
    int insert(DesignRows.Session row);

    @Select("""
        SELECT s.*,t.status task_status,t.error_code FROM nail_consumer_design_session s
        LEFT JOIN nail_creation_task t ON t.tenant_id=s.tenant_id AND t.id=s.task_id AND t.del_flag='0'
        WHERE s.tenant_id=#{tenant} AND s.consumer_id=#{consumer} AND s.id=#{id} FOR UPDATE
        """)
    DesignRows.Session get(@Param("tenant") String tenant, @Param("consumer") Long consumer, @Param("id") Long id);

    @Select("""
        SELECT s.*,t.status task_status,t.error_code FROM nail_consumer_design_session s
        LEFT JOIN nail_creation_task t ON t.tenant_id=s.tenant_id AND t.id=s.task_id AND t.del_flag='0'
        WHERE s.tenant_id=#{tenant} AND s.consumer_id=#{consumer}
        ORDER BY s.id DESC LIMIT #{limit}
        """)
    List<DesignRows.Session> listByConsumer(@Param("tenant") String tenant, @Param("consumer") Long consumer,
        @Param("limit") int limit);

    @Select("SELECT * FROM nail_consumer_design_session WHERE tenant_id=#{tenant} AND id=#{id} FOR UPDATE")
    DesignRows.Session lock(@Param("tenant") String tenant, @Param("id") Long id);

    @Update("""
        UPDATE nail_consumer_design_session SET status='QUEUED',version=version+1,task_id=#{task},attempt_number=attempt_number+1
        WHERE tenant_id=#{tenant} AND id=#{id} AND version=#{version} AND confirmed_version_id IS NULL
          AND status NOT IN ('CONFIRMED','CANCELLED')
        """)
    int attachTask(@Param("tenant") String tenant, @Param("id") Long id, @Param("task") Long task, @Param("version") int version);

    String RESULT_SELECT = """
        SELECT r.id,r.task_id,r.object_key,r.sha256,r.mime_type,r.file_size,r.width,r.height,
               v.culture_review,v.craft_review,v.lock_version,v.confirmed_time,
               t.provider_code,t.model_code,t.prompt_compiled,t.prompt_template_version,t.aspect_ratio,t.resolution
        FROM nail_consumer_design_session s
        JOIN nail_design_attempt a ON a.tenant_id=s.tenant_id AND a.session_id=s.id
        JOIN nail_creation_task t ON t.tenant_id=a.tenant_id AND t.id=a.task_id AND t.del_flag='0'
        JOIN nail_creation_result r ON r.tenant_id=t.tenant_id AND r.task_id=t.id AND r.del_flag='0'
        LEFT JOIN nail_design_version v ON v.tenant_id=r.tenant_id AND v.id=r.id
        WHERE s.tenant_id=#{tenant} AND s.id=#{session} AND t.status IN ('SUCCEEDED','PARTIAL_SUCCEEDED')
        ORDER BY a.attempt_number,r.sort,r.id
        """;
    @Select(RESULT_SELECT)
    List<DesignRows.Result> results(@Param("tenant") String tenant, @Param("session") Long session);

    @Select(RESULT_SELECT + " FOR UPDATE")
    List<DesignRows.Result> lockResults(@Param("tenant") String tenant, @Param("session") Long session);

    @Select("""
        SELECT s.id FROM nail_consumer_design_session s
        JOIN nail_design_attempt a ON a.tenant_id=s.tenant_id AND a.session_id=s.id
        JOIN nail_creation_result r ON r.tenant_id=a.tenant_id AND r.task_id=a.task_id AND r.del_flag='0'
        WHERE s.tenant_id=#{tenant} AND r.id=#{result}
        """)
    Long sessionForResult(@Param("tenant") String tenant, @Param("result") Long result);

    @Select("""
        SELECT s.id FROM nail_consumer_design_session s
        JOIN nail_creation_task t ON t.tenant_id=s.tenant_id AND t.id=s.task_id AND t.del_flag='0'
        WHERE s.tenant_id=#{tenant} AND s.id>#{after} AND s.status!='CONFIRMED'
          AND t.status IN ('SUCCEEDED','PARTIAL_SUCCEEDED')
          AND EXISTS (SELECT 1 FROM nail_creation_result r LEFT JOIN nail_design_version v
            ON v.tenant_id=r.tenant_id AND v.id=r.id WHERE r.tenant_id=s.tenant_id AND r.task_id=t.id
            AND r.del_flag='0' AND (v.id IS NULL OR v.culture_review='PENDING' OR v.craft_review='PENDING'))
        ORDER BY s.id LIMIT 50
        """)
    List<Long> reviewQueue(@Param("tenant") String tenant, @Param("after") Long after);

    @Select("SELECT * FROM nail_design_version WHERE tenant_id=#{tenant} AND id=#{id} FOR UPDATE")
    DesignRows.Version version(@Param("tenant") String tenant, @Param("id") Long id);

    @Insert("""
        INSERT INTO nail_design_version(id,tenant_id,session_id,task_id,result_snapshot,snapshot_hash)
        VALUES(#{id},#{tenant},#{session},#{task},#{snapshot},#{hash})
        """)
    int insertVersion(@Param("tenant") String tenant, @Param("id") Long id, @Param("session") Long session,
                      @Param("task") Long task, @Param("snapshot") String snapshot, @Param("hash") String hash);

    @Update("""
        UPDATE nail_design_version SET
          culture_review=CASE WHEN #{kind}='CULTURE' THEN #{decision} ELSE culture_review END,
          craft_review=CASE WHEN #{kind}='CRAFT' THEN #{decision} ELSE craft_review END,
          lock_version=lock_version+1
        WHERE tenant_id=#{tenant} AND id=#{id} AND lock_version=#{version} AND confirmed_time IS NULL
          AND ((#{kind}='CULTURE' AND culture_review='PENDING') OR (#{kind}='CRAFT' AND craft_review='PENDING'))
        """)
    int review(@Param("tenant") String tenant, @Param("id") Long id, @Param("version") int version,
               @Param("kind") String kind, @Param("decision") String decision);

    @Select("SELECT * FROM nail_design_review WHERE tenant_id=#{tenant} AND actor_id=#{actor} AND request_id=#{request} FOR UPDATE")
    DesignRows.ReviewReceipt receipt(@Param("tenant") String tenant, @Param("actor") Long actor, @Param("request") String request);

    @Insert("""
        INSERT INTO nail_design_review(id,tenant_id,version_id,actor_id,request_id,request_hash,review_kind,decision,reason)
        VALUES(#{id},#{tenant},#{version},#{actor},#{request},#{hash},#{kind},#{decision},#{reason})
        """)
    int recordReview(@Param("id") Long id, @Param("tenant") String tenant, @Param("version") Long version,
                     @Param("actor") Long actor, @Param("request") String request, @Param("hash") String hash,
                     @Param("kind") String kind, @Param("decision") String decision, @Param("reason") String reason);

    @Update("""
        UPDATE nail_design_version SET confirmed_time=CURRENT_TIMESTAMP(3),lock_version=lock_version+1
        WHERE tenant_id=#{tenant} AND id=#{id} AND lock_version=#{version} AND confirmed_time IS NULL
          AND culture_review='APPROVE' AND craft_review='APPROVE'
        """)
    int confirmVersion(@Param("tenant") String tenant, @Param("id") Long id, @Param("version") int version);

    @Update("""
        UPDATE nail_consumer_design_session SET status='CONFIRMED',confirmed_version_id=#{result},version=version+1
        WHERE tenant_id=#{tenant} AND id=#{id} AND confirmed_version_id IS NULL AND status NOT IN ('CANCELLED','CONFIRMED')
        """)
    int confirmSession(@Param("tenant") String tenant, @Param("id") Long id, @Param("result") Long result);
}
