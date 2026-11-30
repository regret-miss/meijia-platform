package org.ruoyi.nail.culture.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import org.ruoyi.nail.culture.domain.*;
import java.time.LocalDateTime;
import java.util.List;

@InterceptorIgnore(tenantLine = "true")
public interface CultureContentMapper {
    @Insert("INSERT INTO nail_culture_element (id,tenant_id,ip_id,element_code) VALUES (#{id},#{tenantId},#{ipId},#{elementCode})")
    int insertElement(CultureElement row);

    @Select("SELECT * FROM nail_culture_element WHERE tenant_id=#{tenant} AND element_code=#{code}")
    CultureElement byCode(@Param("tenant") String tenant, @Param("code") String code);

    @Select("SELECT * FROM nail_culture_element WHERE tenant_id=#{tenant} AND id=#{id} FOR UPDATE")
    @Options(flushCache=Options.FlushCachePolicy.TRUE, useCache=false)
    CultureElement lockElement(@Param("tenant") String tenant, @Param("id") Long id);

    @Select("SELECT * FROM nail_culture_element WHERE tenant_id=#{tenant} AND id=#{id}")
    CultureElement element(@Param("tenant") String tenant, @Param("id") Long id);

    @Select("SELECT * FROM nail_culture_element WHERE tenant_id=#{tenant} AND ip_id=#{ip} AND id>#{after} ORDER BY id LIMIT 100")
    List<CultureElement> elements(@Param("tenant") String tenant, @Param("ip") Long ip, @Param("after") Long after);

    @Insert("""
        INSERT INTO nail_culture_asset(id,tenant_id,ip_id,asset_kind,original_key,derivative_key,content_sha256,byte_size,mime_type,uploaded_by)
        VALUES(#{id},#{tenantId},#{ipId},#{assetKind},#{originalKey},#{derivativeKey},#{contentSha256},#{byteSize},#{mimeType},#{uploadedBy})
        """)
    int insertAsset(CultureAsset row);

    @Select("SELECT * FROM nail_culture_asset WHERE tenant_id=#{tenant} AND id=#{id}")
    CultureAsset asset(@Param("tenant") String tenant, @Param("id") Long id);

    @Select("SELECT * FROM nail_culture_asset WHERE tenant_id=#{tenant} AND id=#{id} FOR UPDATE")
    @Options(flushCache=Options.FlushCachePolicy.TRUE, useCache=false)
    CultureAsset lockAsset(@Param("tenant") String tenant, @Param("id") Long id);

    @Select("SELECT * FROM nail_culture_asset WHERE tenant_id=#{tenant} AND ip_id=#{ip} AND id>#{after} ORDER BY id LIMIT 100")
    List<CultureAsset> assets(@Param("tenant") String tenant, @Param("ip") Long ip, @Param("after") Long after);

    @Update("UPDATE nail_culture_asset SET status=#{status},reviewed_by=#{actor},review_reason=#{reason} WHERE tenant_id=#{tenant} AND id=#{id} AND status='PENDING'")
    int reviewAsset(@Param("tenant") String tenant, @Param("id") Long id, @Param("status") String status,
                    @Param("actor") Long actor, @Param("reason") String reason);

    @Select("SELECT COALESCE(MAX(version_number),0)+1 FROM nail_culture_element_version WHERE tenant_id=#{tenant} AND element_id=#{id}")
    int nextVersion(@Param("tenant") String tenant, @Param("id") Long id);

    @Insert("""
        INSERT INTO nail_culture_element_version(id,tenant_id,element_id,version_number,name,description,craft_notes,
          license_id,asset_id,evidence_asset_id,region_code,channel_code,content_hash,created_by)
        VALUES(#{id},#{tenantId},#{elementId},#{versionNumber},#{name},#{description},#{craftNotes},
          #{licenseId},#{assetId},#{evidenceAssetId},#{regionCode},#{channelCode},#{contentHash},#{createdBy})
        """)
    int insertVersion(CultureElementVersion row);

    @Insert("INSERT INTO nail_story_card(id,tenant_id,title,body,source_reference,attribution) VALUES(#{id},#{tenantId},#{title},#{body},#{sourceReference},#{attribution})")
    int insertStory(CultureStoryCard row);

    @Select("SELECT * FROM nail_story_card WHERE tenant_id=#{tenant} AND id=#{id}")
    CultureStoryCard story(@Param("tenant") String tenant, @Param("id") Long id);

    @Select("SELECT * FROM nail_culture_element_version WHERE tenant_id=#{tenant} AND id=#{id}")
    CultureElementVersion version(@Param("tenant") String tenant, @Param("id") Long id);

    @Select("SELECT * FROM nail_culture_element_version WHERE tenant_id=#{tenant} AND id=#{id} FOR UPDATE")
    @Options(flushCache=Options.FlushCachePolicy.TRUE, useCache=false)
    CultureElementVersion lockVersion(@Param("tenant") String tenant, @Param("id") Long id);

    @Select("SELECT * FROM nail_culture_element_version WHERE tenant_id=#{tenant} AND element_id=#{id} AND version_number<#{before} ORDER BY version_number DESC LIMIT 100")
    List<CultureElementVersion> versions(@Param("tenant") String tenant, @Param("id") Long id, @Param("before") int before);

    @Update("""
        UPDATE nail_culture_element_version SET status=#{next},lock_version=lock_version+1,reviewed_by=#{actor},review_reason=#{reason},
          published_time=CASE WHEN #{next}='PUBLISHED' THEN #{now} ELSE published_time END
        WHERE tenant_id=#{tenant} AND id=#{id} AND lock_version=#{version} AND status=#{previous}
        """)
    int transition(@Param("tenant") String tenant, @Param("id") Long id, @Param("version") int version,
                   @Param("previous") String previous, @Param("next") String next, @Param("actor") Long actor,
                   @Param("reason") String reason, @Param("now") LocalDateTime now);

    @Update("""
        UPDATE nail_culture_element_version SET status='RETIRED',lock_version=lock_version+1,reviewed_by=#{actor},review_reason='SUPERSEDED'
        WHERE tenant_id=#{tenant} AND element_id=#{element} AND region_code=#{region} AND channel_code=#{channel} AND status='PUBLISHED'
        """)
    int retirePrevious(@Param("tenant") String tenant, @Param("element") Long element, @Param("region") String region,
                       @Param("channel") String channel, @Param("actor") Long actor);

    @Select("""
        SELECT v.* FROM nail_culture_element_version v
        JOIN nail_culture_license l ON l.tenant_id=v.tenant_id AND l.id=v.license_id
        WHERE v.tenant_id=#{tenant} AND v.id>#{after} AND v.status='PUBLISHED'
          AND v.region_code=#{region} AND v.channel_code=#{channel}
          AND l.status='ACTIVE' AND l.valid_from<=#{now} AND l.valid_until>#{now} AND l.allow_sale=1
        ORDER BY v.id LIMIT 100
        """)
    List<CultureElementVersion> catalog(@Param("tenant") String tenant, @Param("region") String region,
        @Param("channel") String channel, @Param("after") Long after, @Param("now") LocalDateTime now);
}
