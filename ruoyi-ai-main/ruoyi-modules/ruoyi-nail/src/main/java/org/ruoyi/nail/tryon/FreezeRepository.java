package org.ruoyi.nail.tryon;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import java.util.List;
import static org.ruoyi.nail.tryon.FreezeTypes.*;

@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(prefix="nail.tryon.freeze", name="enabled", havingValue="true")
public class FreezeRepository {
    private final JdbcTemplate jdbc;
    public void checkSchema(){jdbc.queryForObject("SELECT COUNT(*) FROM nail_tryon_freeze_task WHERE 1=0",Integer.class);jdbc.queryForObject("SELECT COUNT(*) FROM nail_tryon_freeze_quota WHERE 1=0",Integer.class);}
    private static final RowMapper<Task> ROW = (r,n) -> {
        Task t=new Task(); t.setId(r.getString("id")); t.setTenantId(r.getString("tenant_id"));
        t.setConsumerId(r.getLong("consumer_id")); t.setObjectId(r.getLong("object_id"));
        t.setAssetId(r.getString("asset_id")); t.setRequestId(r.getString("request_id"));
        t.setRequestHash(r.getString("request_hash")); t.setSourceSha256(r.getString("source_sha256"));
        t.setStoredSha256(r.getString("stored_sha256")); t.setImageWidth(r.getInt("image_width")); t.setImageHeight(r.getInt("image_height"));
        t.setStatus(Status.valueOf(r.getString("status"))); t.setVersion(r.getInt("version"));
        t.setProgress(r.getInt("progress")); t.setRetryCount(r.getInt("retry_count"));
        t.setResultJson(r.getString("result_json")); t.setErrorCode(r.getString("error_code"));
        t.setExpiresAt(r.getObject("expires_at",java.time.LocalDateTime.class)); return t;
    };
    public Task get(String tenant, Long owner, String id) {
        return jdbc.query("SELECT * FROM nail_tryon_freeze_task WHERE tenant_id=? AND consumer_id=? AND id=?", ROW,tenant,owner,id).stream().findFirst().orElse(null);
    }
    public Task byRequest(String tenant,Long owner,String key) {
        return jdbc.query("SELECT * FROM nail_tryon_freeze_task WHERE tenant_id=? AND consumer_id=? AND request_id=?",ROW,tenant,owner,key).stream().findFirst().orElse(null);
    }
    public int active(String tenant) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM nail_tryon_freeze_task WHERE tenant_id=? AND status IN ('QUEUED','RUNNING') AND expires_at>UTC_TIMESTAMP(3)",Integer.class,tenant);
    }
    /** 独立闸门行串行化同租户提交，避免不同账号同时通过count检查而突破上限。 */
    public void lockQuota(String tenant) {
        jdbc.update("INSERT IGNORE INTO nail_tryon_freeze_quota(tenant_id) VALUES (?)",tenant);
        jdbc.queryForList("SELECT tenant_id FROM nail_tryon_freeze_quota WHERE tenant_id=? FOR UPDATE",tenant);
    }
    public void insert(Task t) {
        jdbc.update("""
            INSERT INTO nail_tryon_freeze_task(id,tenant_id,consumer_id,object_id,asset_id,request_id,request_hash,
            source_sha256,stored_sha256,image_width,image_height,status,expires_at,next_run_at,created_at,updated_at)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,'QUEUED',?,UTC_TIMESTAMP(3),UTC_TIMESTAMP(3),UTC_TIMESTAMP(3))
            """,t.getId(),t.getTenantId(),t.getConsumerId(),t.getObjectId(),t.getAssetId(),t.getRequestId(),t.getRequestHash(),
                t.getSourceSha256(),t.getStoredSha256(),t.getImageWidth(),t.getImageHeight(),t.getExpiresAt());
    }
    public List<Task> due() {
        return jdbc.query("SELECT * FROM nail_tryon_freeze_task WHERE status IN ('QUEUED','RUNNING') AND expires_at>UTC_TIMESTAMP(3) AND next_run_at<=UTC_TIMESTAMP(3) AND (lease_until IS NULL OR lease_until<UTC_TIMESTAMP(3)) ORDER BY next_run_at LIMIT 8",ROW);
    }
    public boolean claim(Task t) {
        int changed=jdbc.update("UPDATE nail_tryon_freeze_task SET status='RUNNING',version=version+1,lease_until=DATE_ADD(UTC_TIMESTAMP(3),INTERVAL 120 SECOND) WHERE id=? AND tenant_id=? AND version=? AND status IN ('QUEUED','RUNNING') AND expires_at>UTC_TIMESTAMP(3) AND (lease_until IS NULL OR lease_until<UTC_TIMESTAMP(3))",t.getId(),t.getTenantId(),t.getVersion());
        if(changed==1){t.setStatus(Status.RUNNING);t.setVersion(t.getVersion()+1);}return changed==1;
    }
    public boolean save(Task t,int delay) {
        return jdbc.update("UPDATE nail_tryon_freeze_task SET status=?,progress=?,result_json=?,error_code=?,retry_count=?,version=version+1,lease_until=NULL,next_run_at=TIMESTAMPADD(SECOND,?,UTC_TIMESTAMP(3)),updated_at=UTC_TIMESTAMP(3) WHERE id=? AND tenant_id=? AND version=? AND status='RUNNING' AND expires_at>UTC_TIMESTAMP(3)",t.getStatus().name(),t.getProgress(),t.getResultJson(),t.getErrorCode(),t.getRetryCount(),delay,t.getId(),t.getTenantId(),t.getVersion())==1;
    }
    public String usableObject(Task t) {
        return jdbc.queryForList("SELECT o.object_key FROM nail_hand_object o JOIN nail_consumer c ON c.id=o.consumer_id WHERE o.id=? AND o.tenant_id=? AND o.consumer_id=? AND o.status='ACTIVE' AND o.expires_at>UTC_TIMESTAMP(3) AND c.status='ACTIVE'",String.class,t.getObjectId(),t.getTenantId(),t.getConsumerId()).stream().findFirst().orElse(null);
    }
    public void expire() {
        jdbc.update("UPDATE nail_tryon_freeze_task SET status='EXPIRED',result_json=NULL,version=version+1,lease_until=NULL WHERE expires_at<=UTC_TIMESTAMP(3) AND status<>'EXPIRED'");
    }
    public List<Task> owned(Long owner) { return jdbc.query("SELECT * FROM nail_tryon_freeze_task WHERE consumer_id=?",ROW,owner); }
    public void cancelOwner(Long owner) { jdbc.update("UPDATE nail_tryon_freeze_task SET status='EXPIRED',result_json=NULL,version=version+1,lease_until=NULL WHERE consumer_id=?",owner); }
    public int erase(Long owner) { return jdbc.update("DELETE FROM nail_tryon_freeze_task WHERE consumer_id=?",owner); }
}
