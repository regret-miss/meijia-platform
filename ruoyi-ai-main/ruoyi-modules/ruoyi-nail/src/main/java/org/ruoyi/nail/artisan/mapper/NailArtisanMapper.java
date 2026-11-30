package org.ruoyi.nail.artisan.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.artisan.domain.NailArtisan;
import org.ruoyi.nail.artisan.domain.NailArtisanCapacity;
import org.ruoyi.nail.artisan.domain.NailArtisanSkill;

import java.util.List;

@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailArtisanMapper {

    @Select("""
        SELECT * FROM nail_artisan WHERE tenant_id = #{tenantId} AND id = #{artisanId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailArtisan find(@Param("tenantId") String tenantId, @Param("artisanId") Long artisanId);

    @Select("""
        SELECT * FROM nail_artisan WHERE tenant_id = #{tenantId} AND user_id = #{userId}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailArtisan findByUser(@Param("tenantId") String tenantId, @Param("userId") Long userId);

    @Select("""
        SELECT * FROM nail_artisan WHERE tenant_id = #{tenantId} AND create_request_id = #{requestId}
        """)
    NailArtisan findByRequest(@Param("tenantId") String tenantId, @Param("requestId") String requestId);

    @Select("""
        <script>
        SELECT * FROM nail_artisan WHERE tenant_id = #{tenantId}
        <if test="status != null"> AND status = #{status}</if>
        ORDER BY id DESC LIMIT #{limit}
        </script>
        """)
    List<NailArtisan> list(@Param("tenantId") String tenantId, @Param("status") String status, @Param("limit") int limit);

    @Insert("""
        INSERT INTO nail_artisan (id, tenant_id, user_id, display_name, phone_cipher, status, create_request_id)
        VALUES (#{a.id}, #{a.tenantId}, #{a.userId}, #{a.displayName}, #{a.phoneCipher}, #{a.status}, #{a.createRequestId})
        """)
    int insert(@Param("a") NailArtisan artisan);

    @Update("""
        UPDATE nail_artisan SET status = #{toStatus}
        WHERE tenant_id = #{tenantId} AND id = #{artisanId} AND status = #{fromStatus}
        """)
    int casStatus(@Param("tenantId") String tenantId, @Param("artisanId") Long artisanId,
        @Param("fromStatus") String fromStatus, @Param("toStatus") String toStatus);

    @Insert("""
        INSERT INTO nail_artisan_skill (id, tenant_id, artisan_id, craft_code, level)
        VALUES (#{s.id}, #{s.tenantId}, #{s.artisanId}, #{s.craftCode}, #{s.level})
        """)
    int insertSkill(@Param("s") NailArtisanSkill skill);

    @Select("""
        SELECT * FROM nail_artisan_skill WHERE tenant_id = #{tenantId} AND artisan_id = #{artisanId} AND craft_code = #{craftCode}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailArtisanSkill findSkill(@Param("tenantId") String tenantId, @Param("artisanId") Long artisanId,
        @Param("craftCode") String craftCode);

    @Select("""
        SELECT * FROM nail_artisan_skill WHERE tenant_id = #{tenantId} AND artisan_id = #{artisanId} ORDER BY id
        """)
    List<NailArtisanSkill> listSkills(@Param("tenantId") String tenantId, @Param("artisanId") Long artisanId);

    /** Insert-or-update of the daily slot budget; the unique key (tenant, artisan, work_date) drives the upsert. */
    @Insert("""
        INSERT INTO nail_artisan_capacity (id, tenant_id, artisan_id, work_date, capacity, used, version)
        VALUES (#{c.id}, #{c.tenantId}, #{c.artisanId}, #{c.workDate}, #{c.capacity}, 0, 0)
        ON DUPLICATE KEY UPDATE capacity = VALUES(capacity)
        """)
    int upsertCapacity(@Param("c") NailArtisanCapacity capacity);

    @Select("""
        SELECT * FROM nail_artisan_capacity WHERE tenant_id = #{tenantId} AND artisan_id = #{artisanId} AND work_date = #{workDate}
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    NailArtisanCapacity findCapacity(@Param("tenantId") String tenantId, @Param("artisanId") Long artisanId,
        @Param("workDate") java.util.Date workDate);

    /** Conditional slot consumption; rows==0 means the daily budget is exhausted. */
    @Update("""
        UPDATE nail_artisan_capacity SET used = used + 1, version = version + 1
        WHERE tenant_id = #{tenantId} AND artisan_id = #{artisanId} AND work_date = #{workDate} AND used < capacity
        """)
    int consumeCapacity(@Param("tenantId") String tenantId, @Param("artisanId") Long artisanId,
        @Param("workDate") java.util.Date workDate);

    /** Symmetric decrement for cancel/expire paths that must give a consumed slot back. */
    @Update("""
        UPDATE nail_artisan_capacity SET used = GREATEST(used - 1, 0), version = version + 1
        WHERE tenant_id = #{tenantId} AND artisan_id = #{artisanId} AND work_date = #{workDate} AND used > 0
        """)
    int releaseCapacity(@Param("tenantId") String tenantId, @Param("artisanId") Long artisanId,
        @Param("workDate") java.util.Date workDate);
}
