package org.ruoyi.nail.fulfillment.sla;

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
 * 履约承诺配置 SQL（V065）。生效时间与启用状态都用数据库时钟比较，
 * 避免服务端与数据库时区不一致时承诺在错误的时刻切换。
 */
@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailFulfillmentSlaMapper {

    /** 当前生效承诺：启用且已到生效时间中最新的一行；null 表示该租户暂无承诺。 */
    @Select("""
        SELECT * FROM nail_fulfillment_sla
        WHERE tenant_id = #{tenantId} AND enabled = 1 AND effective_from <= NOW(3)
        ORDER BY effective_from DESC, id DESC LIMIT 1
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailFulfillmentSla findEffective(@Param("tenantId") String tenantId);

    /** 配置页：分页列出全部承诺行（含未生效/已停用）；计数与 LIMIT 由分页插件处理。 */
    @Select("""
        SELECT * FROM nail_fulfillment_sla WHERE tenant_id = #{tenantId}
        ORDER BY effective_from DESC, id DESC
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Page<NailFulfillmentSla> selectPage(Page<NailFulfillmentSla> page, @Param("tenantId") String tenantId);

    @Select("""
        SELECT * FROM nail_fulfillment_sla WHERE tenant_id = #{tenantId} AND id = #{id}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailFulfillmentSla find(@Param("tenantId") String tenantId, @Param("id") Long id);

    @Insert("""
        INSERT INTO nail_fulfillment_sla (id, tenant_id, promise_days, enabled, effective_from, remark,
        create_by, update_by)
        VALUES (#{s.id}, #{s.tenantId}, #{s.promiseDays}, #{s.enabled}, COALESCE(#{s.effectiveFrom}, NOW(3)),
        #{s.remark}, #{s.createBy}, #{s.updateBy})
        """)
    int insert(@Param("s") NailFulfillmentSla sla);

    @Update("""
        UPDATE nail_fulfillment_sla SET promise_days = #{s.promiseDays}, enabled = #{s.enabled},
        effective_from = #{s.effectiveFrom}, remark = #{s.remark}, update_by = #{s.updateBy}
        WHERE tenant_id = #{tenantId} AND id = #{s.id}
        """)
    int updateContent(@Param("tenantId") String tenantId, @Param("s") NailFulfillmentSla sla);

    @Delete("""
        DELETE FROM nail_fulfillment_sla WHERE tenant_id = #{tenantId} AND id = #{id}
        """)
    int delete(@Param("tenantId") String tenantId, @Param("id") Long id);
}