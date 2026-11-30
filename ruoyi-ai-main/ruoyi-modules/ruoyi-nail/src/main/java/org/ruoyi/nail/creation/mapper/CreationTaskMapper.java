package org.ruoyi.nail.creation.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.common.mybatis.core.mapper.BaseMapperPlus;
import org.ruoyi.nail.creation.domain.CreationTask;

import java.util.Date;
import java.util.List;

public interface CreationTaskMapper extends BaseMapperPlus<CreationTask, CreationTask> {

    @Update("""
        UPDATE nail_creation_task
        SET status = 'RUNNING', started_time = #{now}, update_time = #{now}, error_code = '', error_message = ''
        WHERE id = #{taskId} AND tenant_id = #{tenantId} AND status = 'QUEUED' AND del_flag = '0'
        """)
    int claimQueuedTask(@Param("tenantId") String tenantId, @Param("taskId") Long taskId,
                        @Param("now") Date now);

    @Update("""
        UPDATE nail_creation_task
        SET status = 'QUEUED', started_time = NULL, retry_count = retry_count + 1,
            error_code = 'NAIL_CREATION_STALE_REQUEUED', error_message = '任务超时，已自动重新排队',
            update_time = #{now}
        WHERE id = #{taskId} AND tenant_id = #{tenantId} AND status = 'RUNNING'
          AND update_time < #{staleBefore} AND retry_count < #{retryMax} AND del_flag = '0'
        """)
    int requeueStaleTask(@Param("tenantId") String tenantId, @Param("taskId") Long taskId,
                         @Param("staleBefore") Date staleBefore, @Param("retryMax") int retryMax,
                         @Param("now") Date now);

    @Update("""
        UPDATE nail_creation_task
        SET status = 'FAILED', finished_time = #{now},
            error_code = 'NAIL_CREATION_TASK_TIMEOUT', error_message = '任务执行超时且已达到最大恢复次数',
            update_time = #{now}
        WHERE id = #{taskId} AND tenant_id = #{tenantId} AND status = 'RUNNING'
          AND update_time < #{staleBefore} AND retry_count >= #{retryMax} AND del_flag = '0'
        """)
    int failExhaustedStaleTask(@Param("tenantId") String tenantId, @Param("taskId") Long taskId,
                               @Param("staleBefore") Date staleBefore, @Param("retryMax") int retryMax,
                               @Param("now") Date now);

    @InterceptorIgnore(tenantLine = "true")
    @Select("""
        SELECT id, tenant_id, status, retry_count, update_time
        FROM nail_creation_task
        WHERE del_flag = '0' AND (status = 'QUEUED' OR (status = 'RUNNING' AND update_time < #{staleBefore}))
        ORDER BY create_time ASC
        LIMIT #{limit}
        """)
    List<CreationTask> selectRecoverableTasks(@Param("staleBefore") Date staleBefore, @Param("limit") int limit);
}
