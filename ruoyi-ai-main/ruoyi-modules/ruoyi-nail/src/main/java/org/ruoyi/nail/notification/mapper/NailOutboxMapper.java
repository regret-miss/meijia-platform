package org.ruoyi.nail.notification.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.notification.domain.NailOutboxEvent;
import org.ruoyi.nail.notification.domain.NailOutboxStatusCount;

import java.util.Date;
import java.util.List;

@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailOutboxMapper {

    @Insert("""
        INSERT INTO nail_outbox_event (id, tenant_id, event_type, biz_key, payload)
        VALUES (#{id}, #{tenantId}, #{eventType}, #{bizKey}, #{payload})
        """)
    @Options(useGeneratedKeys = false)
    int insert(NailOutboxEvent event);

    @Select("""
        SELECT id, tenant_id, event_type, biz_key, payload, status, attempt_count, max_attempts, next_attempt_time
        FROM nail_outbox_event
        WHERE status = 'PENDING' AND next_attempt_time <= #{now}
        ORDER BY id LIMIT #{limit}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailOutboxEvent> claimDue(@Param("now") Date now, @Param("limit") int limit);

    @Update("""
        UPDATE nail_outbox_event SET status = 'DISPATCHED', dispatched_time = COALESCE(dispatched_time, NOW(3)),
        attempt_count = attempt_count + 1, last_error = NULL
        WHERE id = #{id} AND status = 'PENDING'
        """)
    int markDispatched(@Param("id") Long id);

    @Update("""
        UPDATE nail_outbox_event SET attempt_count = attempt_count + 1,
        next_attempt_time = DATE_ADD(NOW(3), INTERVAL #{backoffSeconds} SECOND), last_error = #{error},
        status = IF(attempt_count + 1 >= max_attempts, 'DEAD', 'PENDING')
        WHERE id = #{id} AND status = 'PENDING'
        """)
    int markFailed(@Param("id") Long id, @Param("backoffSeconds") int backoffSeconds, @Param("error") String error);

    /** Admin view with explicit tenant filter; status null = all rows, newest first. 计数与 LIMIT 由分页插件处理。 */
    @Select("""
        <script>
        SELECT id, tenant_id, event_type, biz_key, payload, status, attempt_count, max_attempts,
        next_attempt_time, dispatched_time, last_error, create_time, update_time
        FROM nail_outbox_event
        WHERE tenant_id = #{tenantId}
        <if test="status != null and status != ''"> AND status = #{status}</if>
        ORDER BY id DESC
        </script>
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Page<NailOutboxEvent> selectPageRecent(Page<NailOutboxEvent> page, @Param("tenantId") String tenantId,
        @Param("status") String status);

    @Select("""
        SELECT id, tenant_id, event_type, biz_key, payload, status, attempt_count, max_attempts,
        next_attempt_time, dispatched_time, last_error, create_time, update_time
        FROM nail_outbox_event WHERE tenant_id = #{tenantId} AND id = #{id}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailOutboxEvent findById(@Param("tenantId") String tenantId, @Param("id") Long id);

    @Select("""
        SELECT status, COUNT(*) AS event_count FROM nail_outbox_event
        WHERE tenant_id = #{tenantId} GROUP BY status
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<NailOutboxStatusCount> statusCounts(@Param("tenantId") String tenantId);

    /** Admin repair: hand a dead event back to the dispatcher after the root cause was fixed. */
    @Update("""
        UPDATE nail_outbox_event SET status = 'PENDING', attempt_count = 0, next_attempt_time = NOW(3),
        last_error = NULL
        WHERE tenant_id = #{tenantId} AND id = #{id} AND status = 'DEAD'
        """)
    int resetToPending(@Param("tenantId") String tenantId, @Param("id") Long id);
}
