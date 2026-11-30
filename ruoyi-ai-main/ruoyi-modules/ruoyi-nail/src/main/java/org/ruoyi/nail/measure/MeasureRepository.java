package org.ruoyi.nail.measure;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.ruoyi.nail.measure.MeasureTypes.*;

/**
 * 测量任务的 JdbcTemplate 仓库（口径对齐 ExperienceRepository：业务读一律带租户谓词，
 * 写走乐观锁 version）。无 MyBatis 映射——任务链字段与 experience 同构，JdbcTemplate 足够。
 */
@Repository
@RequiredArgsConstructor
public class MeasureRepository {
    private final JdbcTemplate jdbc;

    private static final RowMapper<Task> TASK = (r, n) -> {
        Task t = new Task();
        t.setId(r.getString("id"));
        t.setTenantId(r.getString("tenant_id"));
        t.setConsumerId(r.getObject("consumer_id", Long.class));
        t.setPhotoId(r.getObject("photo_id", Long.class));
        t.setRequestId(r.getString("request_id"));
        t.setRequestHash(r.getString("request_hash"));
        t.setMode(Mode.valueOf(r.getString("mode")));
        t.setStatus(Status.valueOf(r.getString("status")));
        t.setVersion(r.getInt("version"));
        t.setProgress(r.getInt("progress"));
        t.setRetryCount(r.getInt("retry_count"));
        t.setConfigJson(r.getString("config_json"));
        t.setResultJson(r.getString("result_json"));
        t.setConfirmedJson(r.getString("confirmed_json"));
        t.setConfirmedAt(toLocal(r.getTimestamp("confirmed_at")));
        t.setErrorCode(r.getString("error_code"));
        t.setStartedAt(r.getTimestamp("started_at").toLocalDateTime());
        t.setUpdatedAt(r.getTimestamp("updated_at").toLocalDateTime());
        return t;
    };

    private static LocalDateTime toLocal(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toLocalDateTime();
    }

    /** 写路径一律先锁消费者行并核对会话纪元（与 ExperienceRepository.lockConsumer 同款）。 */
    public void lockConsumer(Owner owner) {
        if (owner.consumerId() == null) return;
        var rows = jdbc.queryForList("SELECT status,session_epoch FROM nail_consumer WHERE id=? FOR UPDATE", owner.consumerId());
        if (rows.size() != 1 || !"ACTIVE".equals(rows.get(0).get("status"))
                || ((Number) rows.get(0).get("session_epoch")).longValue() != owner.sessionEpoch())
            throw new org.ruoyi.nail.shared.exception.NailBusinessException(
                    org.ruoyi.nail.shared.exception.NailErrorCode.CONSUMER_VERIFICATION_FAILED);
    }

    public Task get(String tenant, String id) {
        return jdbc.query("SELECT * FROM nail_measure_task WHERE tenant_id=? AND id=?", TASK, tenant, id)
                .stream().findFirst().orElse(null);
    }

    public Task byRequest(String tenant, String key) {
        return jdbc.query("SELECT * FROM nail_measure_task WHERE tenant_id=? AND request_id=?", TASK, tenant, key)
                .stream().findFirst().orElse(null);
    }

    public void insert(Task t) {
        jdbc.update("""
            INSERT INTO nail_measure_task (id,tenant_id,consumer_id,photo_id,request_id,request_hash,mode,status,config_json,next_run_at,started_at,updated_at)
            VALUES (?,?,?,?,?,?,?,'QUEUED',?,NOW(3),NOW(3),NOW(3))
            """, t.getId(), t.getTenantId(), t.getConsumerId(), t.getPhotoId(),
                t.getRequestId(), t.getRequestHash(), t.getMode().name(), t.getConfigJson());
    }

    public List<Task> due() {
        return jdbc.query("""
            SELECT * FROM nail_measure_task WHERE status IN ('QUEUED','RUNNING')
            AND next_run_at<=NOW(3) AND (lease_until IS NULL OR lease_until<NOW(3)) ORDER BY next_run_at LIMIT 8
            """, TASK);
    }

    public boolean claim(Task t) {
        int count = jdbc.update("""
            UPDATE nail_measure_task SET status='RUNNING',version=version+1,lease_until=DATE_ADD(NOW(3),INTERVAL 120 SECOND)
            WHERE tenant_id=? AND id=? AND version=? AND (lease_until IS NULL OR lease_until<NOW(3))
            """, t.getTenantId(), t.getId(), t.getVersion());
        if (count == 1) {
            t.setVersion(t.getVersion() + 1);
            t.setStatus(Status.RUNNING);
        }
        return count == 1;
    }

    public boolean save(Task t, int delaySeconds) {
        return jdbc.update("""
            UPDATE nail_measure_task SET status=?,progress=?,result_json=?,error_code=?,retry_count=?,
            version=version+1,lease_until=NULL,next_run_at=TIMESTAMPADD(SECOND,?,NOW(3)),updated_at=NOW(3)
            WHERE tenant_id=? AND id=? AND version=?
            """, t.getStatus().name(), t.getProgress(), t.getResultJson(), t.getErrorCode(), t.getRetryCount(),
                delaySeconds, t.getTenantId(), t.getId(), t.getVersion()) == 1;
    }

    public boolean confirm(Task t, String confirmedJson) {
        return jdbc.update("""
            UPDATE nail_measure_task SET confirmed_json=?,confirmed_at=NOW(3),version=version+1,updated_at=NOW(3)
            WHERE tenant_id=? AND id=? AND version=? AND status='DONE' AND confirmed_json IS NULL
            """, confirmedJson, t.getTenantId(), t.getId(), t.getVersion()) == 1;
    }

    public void audit(Task t, String action, String detail) {
        jdbc.update("INSERT INTO nail_measure_audit (tenant_id,task_id,action,detail,created_at) VALUES (?,?,?,?,NOW(3))",
                t.getTenantId(), t.getId(), action, detail);
    }

    /**
     * 取照片的可读对象键：把「有效 / 未过期 / 归属正确」三个条件推进 SQL，调用方只判 null。
     * 刻意不在 Java 侧取 expires_at 再比较——JdbcTemplate 对 DATETIME(3) 返回 LocalDateTime
     * 而非 java.sql.Timestamp（同一列在不同驱动/框架下类型不一），类型转换正是线上事故的形状。
     */
    public String usablePhotoKey(String tenant, Long photoId, Long consumerId) {
        List<String> keys = jdbc.queryForList("""
            SELECT o.object_key FROM nail_hand_photo p JOIN nail_hand_object o ON o.id=p.id
            WHERE p.tenant_id=? AND p.id=? AND p.active=1 AND o.consumer_id=?
            AND o.status='ACTIVE' AND o.expires_at>NOW(3)
            """, String.class, tenant, photoId, consumerId);
        return keys.isEmpty() ? null : keys.get(0);
    }

    /** 照片归属校验（create 时快查）：nail_hand_photo → nail_hand_profile.consumer_id。 */
    public Long photoOwner(String tenant, Long photoId) {
        List<Long> owners = jdbc.queryForList("""
            SELECT pr.consumer_id FROM nail_hand_photo p
            JOIN nail_hand_profile pr ON pr.tenant_id=p.tenant_id AND pr.id=p.profile_id
            WHERE p.tenant_id=? AND p.id=? AND p.active=1
            """, Long.class, tenant, photoId);
        return owners.isEmpty() ? null : owners.get(0);
    }
}
