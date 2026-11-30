package org.ruoyi.nail.reception.job;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.mapper.ReceptionRetentionMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Date;

@Component
@RequiredArgsConstructor
public class ReceptionRetentionJob {
    private final ReceptionRetentionMapper retentionMapper;
    private final ReceptionProperties properties;
    private final ReceptionMetrics metrics;

    @Scheduled(fixedDelayString = "${nail.reception.retention-scan-delay:PT1H}")
    @Transactional(rollbackFor = Exception.class)
    public void enforce() {
        Date now = new Date();
        int limit = properties.getRetentionBatchSize();
        event("raw_payload_redacted", retentionMapper.redactRawPayloads(
            cutoff(properties.getRawPayloadRetention()), now, limit));
        event("message_content_redacted", retentionMapper.redactMessageContent(
            cutoff(properties.getMessageContentRetention()), now, limit));
        event("handoff_content_redacted", retentionMapper.redactHandoffContent(
            cutoff(properties.getHandoffContentRetention()), now, limit));
        event("run_step_deleted", retentionMapper.deleteRunSteps(
            cutoff(properties.getRunAuditRetention()), limit));
        event("run_deleted", retentionMapper.deleteRuns(cutoff(properties.getRunAuditRetention()), limit));
        event("feedback_content_redacted", retentionMapper.redactFeedbackContent(now, limit));
        event("export_snapshot_expired", retentionMapper.expireExportSnapshots(now, limit));
    }

    private void event(String name, int count) {
        if (count > 0) {
            metrics.event("retention_" + name, "all", count);
        }
    }

    private static Date cutoff(java.time.Duration retention) {
        return Date.from(Instant.now().minus(retention));
    }
}
