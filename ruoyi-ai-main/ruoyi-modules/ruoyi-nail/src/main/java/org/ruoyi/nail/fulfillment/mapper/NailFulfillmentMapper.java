package org.ruoyi.nail.fulfillment.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.fulfillment.domain.NailProductionProgress;
import org.ruoyi.nail.fulfillment.domain.NailProductionTask;
import org.ruoyi.nail.fulfillment.domain.NailQualityInspection;
import org.ruoyi.nail.fulfillment.domain.NailQualityItem;

import java.util.List;

@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailFulfillmentMapper {

    @Select("""
        SELECT * FROM nail_production_task WHERE tenant_id = #{tenantId} AND id = #{taskId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailProductionTask findTask(@Param("tenantId") String tenantId, @Param("taskId") Long taskId);

    @Select("""
        SELECT * FROM nail_production_task WHERE tenant_id = #{tenantId} AND order_id = #{orderId}
        ORDER BY round DESC LIMIT 1
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailProductionTask latestTaskForOrder(@Param("tenantId") String tenantId, @Param("orderId") Long orderId);

    @Select("""
        SELECT * FROM nail_production_task WHERE tenant_id = #{tenantId} AND order_id = #{orderId} AND round = #{round}
        """)
    NailProductionTask findTaskByRound(@Param("tenantId") String tenantId, @Param("orderId") Long orderId,
        @Param("round") int round);

    /** 履约工作台生产队列：按状态筛选分页，新任务在前；计数与 LIMIT 由分页插件处理。 */
    @Select("""
        <script>
        SELECT * FROM nail_production_task WHERE tenant_id = #{tenantId}
        <if test="status != null and status != ''"> AND status = #{status}</if>
        ORDER BY id DESC
        </script>
        """)
    Page<NailProductionTask> selectPageTasks(Page<NailProductionTask> page, @Param("tenantId") String tenantId,
        @Param("status") String status);

    @Insert("""
        INSERT INTO nail_production_task (id, tenant_id, order_id, assignment_id, artisan_id, round, status)
        VALUES (#{t.id}, #{t.tenantId}, #{t.orderId}, #{t.assignmentId}, #{t.artisanId}, #{t.round}, #{t.status})
        """)
    int insertTask(@Param("t") NailProductionTask task);

    /** CAS on the production lifecycle; READY_TO_SHIP also stamps ready_time. */
    @Update("""
        <script>
        UPDATE nail_production_task SET status = #{toStatus}
        <if test="stampReady">, ready_time = NOW(3)</if>
        WHERE tenant_id = #{tenantId} AND id = #{taskId} AND status = #{fromStatus}
        </script>
        """)
    int casTaskStatus(@Param("tenantId") String tenantId, @Param("taskId") Long taskId,
        @Param("fromStatus") String fromStatus, @Param("toStatus") String toStatus,
        @Param("stampReady") boolean stampReady);

    @Insert("""
        INSERT INTO nail_production_progress (id, tenant_id, task_id, node, images, note, operator_id)
        VALUES (#{p.id}, #{p.tenantId}, #{p.taskId}, #{p.node}, #{p.images}, #{p.note}, #{p.operatorId})
        """)
    int insertProgress(@Param("p") NailProductionProgress progress);

    @Select("""
        SELECT * FROM nail_production_progress WHERE tenant_id = #{tenantId} AND task_id = #{taskId} ORDER BY id
        """)
    List<NailProductionProgress> listProgress(@Param("tenantId") String tenantId, @Param("taskId") Long taskId);

    @Insert("""
        INSERT INTO nail_quality_inspection (id, tenant_id, order_id, task_id, round, template_version, result,
        inspector_id, request_id, fail_reasons)
        VALUES (#{i.id}, #{i.tenantId}, #{i.orderId}, #{i.taskId}, #{i.round}, #{i.templateVersion}, #{i.result},
        #{i.inspectorId}, #{i.requestId}, #{i.failReasons})
        """)
    int insertInspection(@Param("i") NailQualityInspection inspection);

    @Select("""
        SELECT * FROM nail_quality_inspection WHERE tenant_id = #{tenantId} AND task_id = #{taskId} AND round = #{round}
        """)
    NailQualityInspection findInspection(@Param("tenantId") String tenantId, @Param("taskId") Long taskId,
        @Param("round") int round);

    @Select("""
        SELECT * FROM nail_quality_inspection WHERE tenant_id = #{tenantId} AND task_id = #{taskId}
        AND round = #{round} AND request_id = #{requestId}
        """)
    NailQualityInspection findInspectionByRequest(@Param("tenantId") String tenantId, @Param("taskId") Long taskId,
        @Param("round") int round, @Param("requestId") String requestId);

    @Select("""
        SELECT * FROM nail_quality_inspection WHERE tenant_id = #{tenantId} AND task_id = #{taskId} ORDER BY round, id
        """)
    List<NailQualityInspection> listInspections(@Param("tenantId") String tenantId, @Param("taskId") Long taskId);

    @Insert("""
        INSERT INTO nail_quality_item (id, tenant_id, inspection_id, item_code, result, note)
        VALUES (#{q.id}, #{q.tenantId}, #{q.inspectionId}, #{q.itemCode}, #{q.result}, #{q.note})
        """)
    int insertItem(@Param("q") NailQualityItem item);

    @Select("""
        SELECT * FROM nail_quality_item WHERE tenant_id = #{tenantId} AND inspection_id = #{inspectionId} ORDER BY id
        """)
    List<NailQualityItem> listItems(@Param("tenantId") String tenantId, @Param("inspectionId") Long inspectionId);
}
