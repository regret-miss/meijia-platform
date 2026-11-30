package org.ruoyi.nail.experience;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.merge.ConsumerMergeGuard;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Map;
import org.ruoyi.nail.consumer.privacy.ConsumerDataContributor;

/** Existing design grants and experiences require explicit ownership review; never transfer them implicitly. */
@Component
@RequiredArgsConstructor
public class ExperienceMergeGuard implements ConsumerMergeGuard, ConsumerDataContributor {
    private final JdbcTemplate jdbc;
    @Override public String domain() { return "experience"; }
    @Override public List<String> blockers(Long target, Long source) {
        if (!hasSchema()) return List.of();
        int count = jdbc.queryForObject("""
            SELECT (SELECT COUNT(*) FROM nail_experience_3d_task WHERE consumer_id IN (?,?))
                + (SELECT COUNT(*) FROM nail_experience_3d_design_grant WHERE consumer_id IN (?,?))
            """, Integer.class, target, source, target, source);
        return count == 0 ? List.of() : List.of("EXPERIENCE_OWNERSHIP_REVIEW");
    }
    @Override public Object exportData(Long owner) {
        if (!hasSchema()) return Map.of("tasks",List.of(),"designGrants",List.of());
        return Map.of("tasks",jdbc.queryForList("SELECT id,tenant_id,design_id,status,started_at FROM nail_experience_3d_task WHERE consumer_id=? ORDER BY id",owner),
            "designGrants",jdbc.queryForList("SELECT tenant_id,design_id,created_at FROM nail_experience_3d_design_grant WHERE consumer_id=? ORDER BY tenant_id,design_id",owner));
    }
    @Override public List<String> deletionBlockers(Long owner) {
        if(!hasSchema())return List.of();
        // Generated private objects require the experience artifact lifecycle to finish before account erasure.
        return jdbc.queryForObject("SELECT COUNT(*) FROM nail_experience_3d_task WHERE consumer_id=?",Integer.class,owner)==0
            ?List.of():List.of("EXPERIENCE_ARTIFACT_ERASURE_REQUIRED");
    }
    @Override public Map<String,Integer> erase(Long owner) {
        if(!hasSchema())return Map.of("designGrants",0);
        if(!deletionBlockers(owner).isEmpty())throw new IllegalStateException("Experience artifacts still require erasure");
        return Map.of("designGrants",jdbc.update("DELETE FROM nail_experience_3d_design_grant WHERE consumer_id=?",owner));
    }
    private boolean hasSchema() {
        int tables = jdbc.queryForObject("""
            SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
            AND table_name IN ('nail_experience_3d_task','nail_experience_3d_design_grant')
            """, Integer.class);
        if (tables == 0) return false;
        if (tables != 2) throw new IllegalStateException("Incomplete experience schema");
        return true;
    }
}
