package org.ruoyi.nail.touch.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.touch.domain.NailTouchTask;

import java.util.Date;
import java.util.List;

public interface NailTouchTaskMapper extends BaseMapperPlus<NailTouchTask, NailTouchTask> {

    @Insert("""
        INSERT IGNORE INTO nail_touch_task
          (id, tenant_id, idempotency_key, customer_id, channel_code, task_type, scheduled_time,
           status, attempt_count, max_attempts, next_attempt_time, delivered_time, failure_reason,
           payload_json, cancel_reason, create_time, update_time)
        VALUES
          (#{task.id}, #{task.tenantId}, #{task.idempotencyKey}, #{task.customerId}, #{task.channelCode},
           #{task.taskType}, #{task.scheduledTime}, #{task.status}, #{task.attemptCount}, #{task.maxAttempts},
           #{task.nextAttemptTime}, #{task.deliveredTime}, #{task.failureReason}, #{task.payloadJson},
           #{task.cancelReason}, #{now}, #{now})
        """)
    int insertIgnoreTask(@Param("task") NailTouchTask task, @Param("now") Date now);

    @Update("""
        UPDATE nail_touch_task
        SET status = 'SENDING', attempt_count = attempt_count + 1, failure_reason = '', update_time = #{now}
        WHERE id = #{taskId} AND tenant_id = #{tenantId}
          AND status IN ('PENDING', 'FAILED')
          AND scheduled_time <= #{now} AND attempt_count < max_attempts
          AND (next_attempt_time IS NULL OR next_attempt_time <= #{now})
        """)
    int claimForSending(@Param("tenantId") String tenantId, @Param("taskId") Long taskId,
                        @Param("now") Date now);

    @Update("""
        UPDATE nail_touch_task
        SET status = 'DELIVERED', delivered_time = #{now}, next_attempt_time = NULL,
            failure_reason = '', update_time = #{now}
        WHERE id = #{taskId} AND tenant_id = #{tenantId} AND status = 'SENDING'
        """)
    int markDelivered(@Param("tenantId") String tenantId, @Param("taskId") Long taskId,
                      @Param("now") Date now);

    @Update("""
        UPDATE nail_touch_task
        SET status = 'FAILED', failure_reason = #{reason}, next_attempt_time = #{nextAttemptTime},
            update_time = #{now}
        WHERE id = #{taskId} AND tenant_id = #{tenantId} AND status = 'SENDING'
        """)
    int markFailed(@Param("tenantId") String tenantId, @Param("taskId") Long taskId,
                   @Param("reason") String reason, @Param("nextAttemptTime") Date nextAttemptTime,
                   @Param("now") Date now);

    @Update("""
        UPDATE nail_touch_task
        SET status = 'FAILED', failure_reason = '发送进程中断，任务已恢复等待重试',
            next_attempt_time = #{now}, update_time = #{now}
        WHERE id = #{taskId} AND tenant_id = #{tenantId} AND status = 'SENDING'
          AND update_time < #{staleBefore} AND attempt_count < max_attempts
        """)
    int recoverStaleSending(@Param("tenantId") String tenantId, @Param("taskId") Long taskId,
                            @Param("staleBefore") Date staleBefore, @Param("now") Date now);

    @Update("""
        <script>
        UPDATE nail_touch_task
        SET status = 'CANCELLED', cancel_reason = #{reason}, next_attempt_time = NULL, update_time = #{now}
        WHERE tenant_id = #{tenantId} AND idempotency_key IN
        <foreach collection="keys" item="key" open="(" separator="," close=")">#{key}</foreach>
          AND status IN ('PENDING', 'FAILED', 'SENDING')
        </script>
        """)
    int cancelByIdempotencyKeys(@Param("tenantId") String tenantId, @Param("keys") List<String> keys,
                                @Param("reason") String reason, @Param("now") Date now);

    @Update("""
        UPDATE nail_touch_task
        SET status = 'CANCELLED', cancel_reason = #{reason}, next_attempt_time = NULL, update_time = #{now}
        WHERE id = #{taskId} AND tenant_id = #{tenantId} AND status IN ('PENDING', 'FAILED', 'SENDING')
        """)
    int cancelOpenTask(@Param("tenantId") String tenantId, @Param("taskId") Long taskId,
                       @Param("reason") String reason, @Param("now") Date now);

    @Update("""
        UPDATE nail_touch_task
        SET status = 'PENDING', attempt_count = 0, next_attempt_time = #{now},
            failure_reason = '', cancel_reason = '', update_time = #{now}
        WHERE id = #{taskId} AND tenant_id = #{tenantId} AND status = 'FAILED'
        """)
    int retryFailedTask(@Param("tenantId") String tenantId, @Param("taskId") Long taskId,
                        @Param("now") Date now);

    @InterceptorIgnore(tenantLine = "true")
    @Select("""
        SELECT id, tenant_id, status, attempt_count, max_attempts, update_time
        FROM nail_touch_task
        WHERE (status IN ('PENDING', 'FAILED') AND scheduled_time <= #{now}
               AND attempt_count < max_attempts
               AND (next_attempt_time IS NULL OR next_attempt_time <= #{now}))
           OR (status = 'SENDING' AND update_time < #{staleBefore})
        ORDER BY scheduled_time ASC, id ASC
        LIMIT #{limit}
        """)
    List<NailTouchTask> selectDispatchCandidates(@Param("now") Date now,
                                                  @Param("staleBefore") Date staleBefore,
                                                  @Param("limit") int limit);
}

