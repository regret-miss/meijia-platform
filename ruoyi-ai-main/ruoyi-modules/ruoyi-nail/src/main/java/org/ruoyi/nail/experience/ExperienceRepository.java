package org.ruoyi.nail.experience;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;
import java.util.*;
import static org.ruoyi.nail.experience.ExperienceTypes.*;

/** All business reads carry an explicit tenant predicate, including worker completion. */
@Repository @RequiredArgsConstructor
public class ExperienceRepository {
    private final JdbcTemplate jdbc;
    public void lockConsumer(Owner owner) {
        if(owner.consumerId()==null)return;
        var rows=jdbc.queryForList("SELECT status,session_epoch FROM nail_consumer WHERE id=? FOR UPDATE",owner.consumerId());
        if(rows.size()!=1||!"ACTIVE".equals(rows.get(0).get("status"))
            ||((Number)rows.get(0).get("session_epoch")).longValue()!=owner.sessionEpoch())
            throw new org.ruoyi.nail.shared.exception.NailBusinessException(org.ruoyi.nail.shared.exception.NailErrorCode.CONSUMER_VERIFICATION_FAILED);
    }
    public void lockGrantOwner(Long consumer) {
        var rows=jdbc.queryForList("SELECT status FROM nail_consumer WHERE id=? FOR UPDATE",consumer);
        if(rows.size()!=1||!"ACTIVE".equals(rows.get(0).get("status")))throw new org.ruoyi.common.core.exception.ServiceException("顾客账号不可用");
    }
    public void recordConsumerActivity(Long consumer) {
        if(consumer!=null&&jdbc.update("UPDATE nail_consumer SET version=version+1 WHERE id=? AND status='ACTIVE'",consumer)!=1)
            throw new IllegalStateException("Experience lost consumer lock");
    }
    private static final RowMapper<Task> TASK=(r,n)->{
        Task t=new Task(); t.setId(r.getString("id")); t.setTenantId(r.getString("tenant_id"));
        t.setConsumerId(r.getObject("consumer_id",Long.class));t.setDesignId(r.getLong("design_id"));
        t.setRequestId(r.getString("request_id"));t.setRequestHash(r.getString("request_hash"));
        t.setConfigJson(r.getString("config_json"));t.setSourceKey(r.getString("source_key"));t.setSourceSha256(r.getString("source_sha256"));
        t.setStatus(Status.valueOf(r.getString("status")));t.setVersion(r.getInt("version"));t.setProgress(r.getInt("progress"));
        t.setRetryCount(r.getInt("retry_count"));t.setQuickAssetId(r.getString("quick_asset_id"));t.setEnhancedAssetId(r.getString("enhanced_asset_id"));
        t.setProviderTaskId(r.getString("provider_task_id"));t.setErrorCode(r.getString("error_code"));
        t.setStartedAt(r.getTimestamp("started_at").toLocalDateTime());t.setUpdatedAt(r.getTimestamp("updated_at").toLocalDateTime());return t;
    };
    private static final RowMapper<Asset> ASSET=(r,n)->new Asset(r.getString("id"),r.getString("tenant_id"),r.getString("task_id"),r.getString("asset_type"),r.getString("review_status"),r.getString("manifest_json"));
    public Task get(String tenant,String id) {return jdbc.query("SELECT * FROM nail_experience_3d_task WHERE tenant_id=? AND id=?",TASK,tenant,id).stream().findFirst().orElse(null);}
    public Task byRequest(String tenant,String key) {return jdbc.query("SELECT * FROM nail_experience_3d_task WHERE tenant_id=? AND request_id=?",TASK,tenant,key).stream().findFirst().orElse(null);}
    public List<Task> list(Owner o) {
        return o.consumerId()==null ? jdbc.query("SELECT * FROM nail_experience_3d_task WHERE tenant_id=? ORDER BY started_at DESC LIMIT 100",TASK,o.tenantId())
            : jdbc.query("SELECT * FROM nail_experience_3d_task WHERE tenant_id=? AND consumer_id=? ORDER BY started_at DESC LIMIT 100",TASK,o.tenantId(),o.consumerId());
    }
    public void lockTenant(String tenant) {jdbc.queryForObject("SELECT tenant_id FROM sys_tenant WHERE tenant_id=? FOR UPDATE",String.class,tenant);}
    public int active(String tenant) {return jdbc.queryForObject("SELECT COUNT(*) FROM nail_experience_3d_task WHERE tenant_id=? AND status NOT IN ('REVIEW_PENDING','PUBLISHED','FALLBACK_READY','FAILED_FINAL')",Integer.class,tenant);}
    public void insert(Task t) {
        jdbc.update("""
            INSERT INTO nail_experience_3d_task (id,tenant_id,consumer_id,design_id,request_id,request_hash,status,config_json,source_key,source_sha256,next_run_at,started_at,updated_at)
            VALUES (?,?,?,?,?,?,'QUICK_BUILDING',?,?,?,NOW(3),NOW(3),NOW(3))
            """,t.getId(),t.getTenantId(),t.getConsumerId(),t.getDesignId(),t.getRequestId(),t.getRequestHash(),t.getConfigJson(),t.getSourceKey(),t.getSourceSha256());
    }
    public List<Task> due() {return jdbc.query("""
        SELECT * FROM nail_experience_3d_task WHERE status NOT IN ('REVIEW_PENDING','PUBLISHED','FALLBACK_READY','FAILED_FINAL')
        AND next_run_at<=NOW(3) AND (lease_until IS NULL OR lease_until<NOW(3)) ORDER BY next_run_at LIMIT 8
        """,TASK);}
    public boolean claim(Task t) {
        int count=jdbc.update("UPDATE nail_experience_3d_task SET version=version+1,lease_until=DATE_ADD(NOW(3),INTERVAL 240 SECOND) WHERE tenant_id=? AND id=? AND version=? AND (lease_until IS NULL OR lease_until<NOW(3))",t.getTenantId(),t.getId(),t.getVersion());
        if(count==1)t.setVersion(t.getVersion()+1);return count==1;
    }
    public boolean save(Task t,int delay) {
        return jdbc.update("""
            UPDATE nail_experience_3d_task SET status=?,progress=?,quick_asset_id=?,enhanced_asset_id=?,provider_task_id=?,error_code=?,retry_count=?,
            version=version+1,lease_until=NULL,next_run_at=TIMESTAMPADD(SECOND,?,NOW(3)),updated_at=NOW(3)
            WHERE tenant_id=? AND id=? AND version=?
            """,t.getStatus().name(),t.getProgress(),t.getQuickAssetId(),t.getEnhancedAssetId(),t.getProviderTaskId(),t.getErrorCode(),t.getRetryCount(),delay,t.getTenantId(),t.getId(),t.getVersion())==1;
    }
    public boolean checkpointSubmit(Task t) {
        int count=jdbc.update("UPDATE nail_experience_3d_task SET status='ENHANCEMENT_SUBMITTING',version=version+1,updated_at=NOW(3) WHERE tenant_id=? AND id=? AND version=?",t.getTenantId(),t.getId(),t.getVersion());
        if(count==1){t.setVersion(t.getVersion()+1);t.setStatus(Status.ENHANCEMENT_SUBMITTING);}return count==1;
    }
    public Asset asset(String tenant,String id) {return jdbc.query("SELECT * FROM nail_experience_3d_asset WHERE tenant_id=? AND id=?",ASSET,tenant,id).stream().findFirst().orElse(null);}
    public List<Asset> assets(String tenant,String task) {return jdbc.query("SELECT * FROM nail_experience_3d_asset WHERE tenant_id=? AND task_id=? ORDER BY created_at",ASSET,tenant,task);}
    public void insertAsset(Asset a) {jdbc.update("INSERT INTO nail_experience_3d_asset (id,tenant_id,task_id,asset_type,review_status,manifest_json,created_at) VALUES (?,?,?,?,?,?,NOW(3))",a.id(),a.tenantId(),a.taskId(),a.assetType(),a.reviewStatus(),a.manifestJson());}
    public boolean review(String tenant,String id,Review review,Long operator) {return jdbc.update("UPDATE nail_experience_3d_asset SET review_status=?,review_note=?,reviewer_id=?,reviewed_at=NOW(3) WHERE tenant_id=? AND id=? AND review_status='PENDING'",review.approved()?"APPROVED":"REJECTED",review.note(),operator,tenant,id)==1;}
    public void audit(Task t,String action,String detail,Long operator,java.math.BigDecimal credits) {jdbc.update("INSERT INTO nail_experience_3d_audit (tenant_id,task_id,action,detail,operator_id,credits,created_at) VALUES (?,?,?,?,?,?,NOW(3))",t.getTenantId(),t.getId(),action,detail,operator,credits);}
    public boolean granted(Owner o,Long design) {return o.consumerId()==null || jdbc.queryForObject("SELECT COUNT(*) FROM nail_experience_3d_design_grant WHERE tenant_id=? AND design_id=? AND consumer_id=?",Integer.class,o.tenantId(),design,o.consumerId())>0;}
    public int grant(String tenant,Long design,Long consumer) {return jdbc.update("INSERT IGNORE INTO nail_experience_3d_design_grant VALUES (?,?,?,NOW(3))",tenant,design,consumer);}
    public void event(String tenant,String asset,Event event) {jdbc.update("INSERT INTO nail_experience_3d_event (tenant_id,asset_id,event_type,mode,quality_tier,duration_ms,created_at) VALUES (?,?,?,?,?,?,NOW(3))",tenant,asset,event.eventType().name(),event.mode().name(),event.qualityTier().name(),event.durationMs());}
    public List<Map<String,Object>> stats(String tenant,int days) {return jdbc.queryForList("""
        SELECT DATE(created_at) day, action, COUNT(*) count, SUM(credits) credits FROM nail_experience_3d_audit
        WHERE tenant_id=? AND created_at>=TIMESTAMPADD(DAY,?,NOW()) GROUP BY DATE(created_at),action ORDER BY day DESC
        """,tenant,-days);}
    public List<Map<String,Object>> audit(String tenant,String task) {return jdbc.queryForList("SELECT action,detail,credits,created_at FROM nail_experience_3d_audit WHERE tenant_id=? AND task_id=? ORDER BY id",tenant,task);}
    public void artifact(Task t,String role,String key,byte[] bytes) {jdbc.update("INSERT INTO nail_experience_3d_artifact VALUES (?,?,?,?,?,?,?,NOW(3))",UUID.randomUUID().toString(),t.getTenantId(),t.getId(),role,key,ExperienceService.digest(bytes),bytes.length);}
}
