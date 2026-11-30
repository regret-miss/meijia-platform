package org.ruoyi.nail.culture.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import org.ruoyi.nail.culture.domain.*;
import java.time.LocalDateTime;
import java.util.List;

/** Explicit tenant predicates also work for consumer callers that have no admin tenant context. */
@InterceptorIgnore(tenantLine = "true")
public interface CultureMapper {
    @Insert("""
        INSERT INTO nail_culture_action (id,tenant_id,request_id,operation,payload_hash,actor_id,reason_code)
        VALUES (#{id},#{tenant},#{request},#{operation},#{hash},#{actor},#{reason}) ON DUPLICATE KEY UPDATE id=id
        """)
    int reserve(@Param("id") Long id, @Param("tenant") String tenant, @Param("request") String request,
        @Param("operation") String operation, @Param("hash") String hash, @Param("actor") Long actor, @Param("reason") String reason);

    @Select("SELECT id,operation,payload_hash,resource_id FROM nail_culture_action WHERE tenant_id=#{tenant} AND request_id=#{request} FOR UPDATE")
    CultureAction lockAction(@Param("tenant") String tenant, @Param("request") String request);

    @Update("UPDATE nail_culture_action SET resource_id=#{resource} WHERE tenant_id=#{tenant} AND id=#{id} AND resource_id IS NULL")
    int finishAction(@Param("tenant") String tenant, @Param("id") Long id, @Param("resource") Long resource);

    @Insert("INSERT INTO nail_culture_ip (id,tenant_id,name,rights_holder,description) VALUES (#{id},#{tenantId},#{name},#{rightsHolder},#{description})")
    int insertIp(CultureIp ip);

    @Select("SELECT * FROM nail_culture_ip WHERE tenant_id=#{tenant} AND id=#{id} FOR UPDATE")
    CultureIp lockIp(@Param("tenant") String tenant, @Param("id") Long id);

    @Select("SELECT * FROM nail_culture_ip WHERE tenant_id=#{tenant} AND id>#{after} ORDER BY id LIMIT 100")
    List<CultureIp> ips(@Param("tenant") String tenant, @Param("after") Long after);

    @Select("SELECT COALESCE(MAX(version_number),0)+1 FROM nail_culture_license WHERE tenant_id=#{tenant} AND ip_id=#{ip}")
    int nextVersion(@Param("tenant") String tenant, @Param("ip") Long ip);

    @Insert("""
        INSERT INTO nail_culture_license (id,tenant_id,ip_id,version_number,contract_reference,evidence_sha256,
          valid_from,valid_until,allow_sale,allow_ai_adaptation,allow_training,allow_cross_border,
          attribution_rule,royalty_basis_points,terms_hash,registered_by)
        VALUES (#{id},#{tenantId},#{ipId},#{versionNumber},#{contractReference},#{evidenceSha256},
          #{validFrom},#{validUntil},#{allowSale},#{allowAiAdaptation},#{allowTraining},#{allowCrossBorder},
          #{attributionRule},#{royaltyBasisPoints},#{termsHash},#{registeredBy})
        """)
    int insertLicense(CultureLicense license);

    @Insert("INSERT INTO nail_culture_license_scope (tenant_id,license_id,scope_type,scope_value) VALUES (#{tenant},#{license},#{type},#{value})")
    int insertScope(@Param("tenant") String tenant, @Param("license") Long license, @Param("type") String type, @Param("value") String value);

    @Select("SELECT scope_value FROM nail_culture_license_scope WHERE tenant_id=#{tenant} AND license_id=#{license} AND scope_type=#{type} ORDER BY scope_value")
    List<String> scopes(@Param("tenant") String tenant, @Param("license") Long license, @Param("type") String type);

    @Select("SELECT * FROM nail_culture_license WHERE tenant_id=#{tenant} AND id=#{id}")
    CultureLicense license(@Param("tenant") String tenant, @Param("id") Long id);

    @Select("SELECT * FROM nail_culture_license WHERE tenant_id=#{tenant} AND id=#{id} FOR UPDATE")
    CultureLicense lockLicense(@Param("tenant") String tenant, @Param("id") Long id);

    @Select("SELECT * FROM nail_culture_license WHERE tenant_id=#{tenant} AND ip_id=#{ip} AND version_number<#{before} ORDER BY version_number DESC LIMIT 100")
    List<CultureLicense> licenses(@Param("tenant") String tenant, @Param("ip") Long ip, @Param("before") int before);

    @Select("SELECT * FROM nail_culture_license WHERE tenant_id=#{tenant} AND status='ACTIVE' AND valid_until>#{now} AND valid_until<=#{until} ORDER BY valid_until,id LIMIT 100")
    List<CultureLicense> expiring(@Param("tenant") String tenant, @Param("now") LocalDateTime now, @Param("until") LocalDateTime until);

    @Update("UPDATE nail_culture_license SET status='REVOKED',revoked_time=#{now} WHERE tenant_id=#{tenant} AND id=#{id} AND status='ACTIVE'")
    int revoke(@Param("tenant") String tenant, @Param("id") Long id, @Param("now") LocalDateTime now);

    @Select("SELECT * FROM nail_culture_usage_log WHERE tenant_id=#{tenant} AND license_id=#{license} AND subject_type=#{subject} AND subject_id=#{id} AND usage_purpose=#{purpose}")
    CultureUsage usage(@Param("tenant") String tenant, @Param("license") Long license, @Param("subject") String subject,
        @Param("id") Long id, @Param("purpose") String purpose);

    @Insert("""
        INSERT INTO nail_culture_usage_log (id,tenant_id,license_id,ip_id,subject_type,subject_id,usage_purpose,region_code,channel_code,terms_hash,used_at)
        VALUES (#{id},#{tenantId},#{licenseId},#{ipId},#{subjectType},#{subjectId},#{usagePurpose},#{regionCode},#{channelCode},#{termsHash},#{usedAt})
        """)
    int insertUsage(CultureUsage usage);

    @Select("SELECT * FROM nail_culture_usage_log WHERE tenant_id=#{tenant} AND subject_type=#{subject} AND subject_id=#{id} ORDER BY id")
    List<CultureUsage> usages(@Param("tenant") String tenant, @Param("subject") String subject, @Param("id") Long id);
}
