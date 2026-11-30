package org.ruoyi.nail.aftersale.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.ruoyi.nail.aftersale.domain.NailAfterSaleAction;
import org.ruoyi.nail.aftersale.domain.NailResponsibilityDecision;

/** After-sale action audit and responsibility decision SQL; both idempotent per (tenant, case, request_id). */
@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailAfterSaleActionMapper {

    @Insert("""
        INSERT INTO nail_after_sale_action (id, tenant_id, after_sale_id, request_id, operation, from_status, to_status,
        note, operator_type, operator_id)
        VALUES (#{a.id}, #{a.tenantId}, #{a.afterSaleId}, #{a.requestId}, #{a.operation}, #{a.fromStatus}, #{a.toStatus},
        #{a.note}, #{a.operatorType}, #{a.operatorId})
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int insert(@Param("a") NailAfterSaleAction action);

    @Select("""
        SELECT * FROM nail_after_sale_action
        WHERE tenant_id = #{tenantId} AND after_sale_id = #{afterSaleId} AND request_id = #{requestId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailAfterSaleAction find(@Param("tenantId") String tenantId, @Param("afterSaleId") Long afterSaleId,
        @Param("requestId") String requestId);

    /** Locking current read used after a duplicate-key race to surface the winning action row. */
    @Select("""
        SELECT * FROM nail_after_sale_action
        WHERE tenant_id = #{tenantId} AND after_sale_id = #{afterSaleId} AND request_id = #{requestId} FOR UPDATE
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailAfterSaleAction findForUpdate(@Param("tenantId") String tenantId, @Param("afterSaleId") Long afterSaleId,
        @Param("requestId") String requestId);

    @Insert("""
        INSERT INTO nail_responsibility_decision (id, tenant_id, after_sale_id, responsibility, decision, refund_amount,
        note, decided_by, request_id)
        VALUES (#{d.id}, #{d.tenantId}, #{d.afterSaleId}, #{d.responsibility}, #{d.decision}, #{d.refundAmount},
        #{d.note}, #{d.decidedBy}, #{d.requestId})
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int insertDecision(@Param("d") NailResponsibilityDecision decision);

    @Select("""
        SELECT * FROM nail_responsibility_decision
        WHERE tenant_id = #{tenantId} AND after_sale_id = #{afterSaleId} AND request_id = #{requestId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailResponsibilityDecision findDecision(@Param("tenantId") String tenantId, @Param("afterSaleId") Long afterSaleId,
        @Param("requestId") String requestId);

    @Select("""
        SELECT * FROM nail_responsibility_decision
        WHERE tenant_id = #{tenantId} AND after_sale_id = #{afterSaleId} AND request_id = #{requestId} FOR UPDATE
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailResponsibilityDecision findDecisionForUpdate(@Param("tenantId") String tenantId,
        @Param("afterSaleId") Long afterSaleId, @Param("requestId") String requestId);
}
