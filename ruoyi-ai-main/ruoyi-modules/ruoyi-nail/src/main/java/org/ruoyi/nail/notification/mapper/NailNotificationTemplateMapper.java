package org.ruoyi.nail.notification.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.notification.domain.NailNotificationTemplate;

/**
 * 通知模板配置 SQL（V065）；租户过滤始终显式书写。
 * 本包已被 {@code TradeConfiguration} 的 {@code @MapperScan} 覆盖（门控 nail.trade），
 * 因此模板能力不依赖 {@code nail.consumer}：消费者模块关闭时配置页仍可用。
 */
@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailNotificationTemplateMapper {

    /** 派发热路径：只取启用行；返回 null 表示回退代码常量。 */
    @Select("""
        SELECT * FROM nail_notification_template
        WHERE tenant_id = #{tenantId} AND template_code = #{templateCode} AND enabled = 1
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailNotificationTemplate findEnabled(@Param("tenantId") String tenantId,
        @Param("templateCode") String templateCode);

    @Select("""
        SELECT * FROM nail_notification_template WHERE tenant_id = #{tenantId} AND id = #{id}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailNotificationTemplate find(@Param("tenantId") String tenantId, @Param("id") Long id);

    /** 配置页：按事件类型（模糊）与启用状态筛选分页；计数与 LIMIT 由分页插件处理。 */
    @Select("""
        <script>
        SELECT * FROM nail_notification_template
        WHERE tenant_id = #{tenantId}
        <if test="templateCode != null and templateCode != ''"> AND template_code LIKE CONCAT('%', #{templateCode}, '%') </if>
        <if test="enabled != null"> AND enabled = #{enabled} </if>
        ORDER BY template_code, id
        </script>
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Page<NailNotificationTemplate> selectPage(Page<NailNotificationTemplate> page,
        @Param("tenantId") String tenantId, @Param("templateCode") String templateCode,
        @Param("enabled") Integer enabled);

    @Insert("""
        INSERT INTO nail_notification_template (id, tenant_id, template_code, biz_type, title, body, version,
        enabled, remark, create_by, update_by)
        VALUES (#{t.id}, #{t.tenantId}, #{t.templateCode}, #{t.bizType}, #{t.title}, #{t.body}, #{t.version},
        #{t.enabled}, #{t.remark}, #{t.createBy}, #{t.updateBy})
        """)
    int insert(@Param("t") NailNotificationTemplate template);

    /** 内容修订：每次修改把 version +1，运营据此确认线上文案版本。 */
    @Update("""
        UPDATE nail_notification_template SET biz_type = #{t.bizType}, title = #{t.title}, body = #{t.body},
        enabled = #{t.enabled}, remark = #{t.remark}, version = version + 1, update_by = #{t.updateBy}
        WHERE tenant_id = #{tenantId} AND id = #{t.id}
        """)
    int updateContent(@Param("tenantId") String tenantId, @Param("t") NailNotificationTemplate template);

    @Delete("""
        DELETE FROM nail_notification_template WHERE tenant_id = #{tenantId} AND id = #{id}
        """)
    int delete(@Param("tenantId") String tenantId, @Param("id") Long id);
}