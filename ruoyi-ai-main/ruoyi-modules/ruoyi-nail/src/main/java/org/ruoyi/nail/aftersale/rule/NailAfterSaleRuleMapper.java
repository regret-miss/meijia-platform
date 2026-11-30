package org.ruoyi.nail.aftersale.rule;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 售后规则配置 SQL（V065）。生效时间与启用状态都用数据库时钟比较，
 * 避免服务端与数据库时区不一致时规则在错误的时刻切换。
 */
@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailAfterSaleRuleMapper {

    /** 当前生效规则：启用且已到生效时间中最新的一行；null 表示回退硬编码 V1 行为。 */
    @Select("""
        SELECT * FROM nail_after_sale_rule
        WHERE tenant_id = #{tenantId} AND enabled = 1 AND effective_from <= NOW(3)
        ORDER BY effective_from DESC, id DESC LIMIT 1
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailAfterSaleRule findEffective(@Param("tenantId") String tenantId);

    @Select("""
        SELECT COUNT(*) FROM nail_after_sale_rule
        WHERE tenant_id = #{tenantId} AND enabled = 1 AND effective_from <= NOW(3)
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int countEffective(@Param("tenantId") String tenantId);

    /** 配置页用：分页列出全部行（含未生效/已停用），便于运营看到版本演进；计数与 LIMIT 由分页插件处理。 */
    @Select("""
        SELECT * FROM nail_after_sale_rule WHERE tenant_id = #{tenantId}
        ORDER BY effective_from DESC, id DESC
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Page<NailAfterSaleRule> selectPage(Page<NailAfterSaleRule> page, @Param("tenantId") String tenantId);

    @Select("""
        SELECT * FROM nail_after_sale_rule WHERE tenant_id = #{tenantId} AND id = #{id}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailAfterSaleRule find(@Param("tenantId") String tenantId, @Param("id") Long id);

    @Insert("""
        INSERT INTO nail_after_sale_rule (id, tenant_id, rules_version, apply_window_days, evidence_required,
        max_refund_ratio_bp, auto_approve_amount_cent, enabled, effective_from, remark, create_by, update_by)
        VALUES (#{r.id}, #{r.tenantId}, #{r.rulesVersion}, #{r.applyWindowDays}, #{r.evidenceRequired},
        #{r.maxRefundRatioBp}, #{r.autoApproveAmountCent}, #{r.enabled}, COALESCE(#{r.effectiveFrom}, NOW(3)),
        #{r.remark}, #{r.createBy}, #{r.updateBy})
        """)
    int insert(@Param("r") NailAfterSaleRule rule);

    /** 版本号不可改（历史售后单已冻结该字符串），其余字段可调。 */
    @Update("""
        UPDATE nail_after_sale_rule SET apply_window_days = #{r.applyWindowDays},
        evidence_required = #{r.evidenceRequired}, max_refund_ratio_bp = #{r.maxRefundRatioBp},
        auto_approve_amount_cent = #{r.autoApproveAmountCent}, enabled = #{r.enabled},
        effective_from = #{r.effectiveFrom}, remark = #{r.remark}, update_by = #{r.updateBy}
        WHERE tenant_id = #{tenantId} AND id = #{r.id}
        """)
    int updateContent(@Param("tenantId") String tenantId, @Param("r") NailAfterSaleRule rule);

    @Delete("""
        DELETE FROM nail_after_sale_rule WHERE tenant_id = #{tenantId} AND id = #{id}
        """)
    int delete(@Param("tenantId") String tenantId, @Param("id") Long id);
}