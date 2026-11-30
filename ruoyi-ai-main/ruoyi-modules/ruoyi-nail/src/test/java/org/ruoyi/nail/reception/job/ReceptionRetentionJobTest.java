package org.ruoyi.nail.reception.job;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.mapper.ReceptionRetentionMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;

import java.util.Date;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ReceptionRetentionJobTest {
    @Mock
    private ReceptionRetentionMapper retentionMapper;

    @Test
    void enforcementRedactsExpiredFeedbackBeforeExpiringExportSnapshots() {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setRetentionBatchSize(25);
        ReceptionRetentionJob job = new ReceptionRetentionJob(retentionMapper, properties,
            new ReceptionMetrics(new SimpleMeterRegistry()));

        job.enforce();

        InOrder order = inOrder(retentionMapper);
        order.verify(retentionMapper).redactRawPayloads(any(Date.class), any(Date.class), eq(25));
        order.verify(retentionMapper).redactMessageContent(any(Date.class), any(Date.class), eq(25));
        order.verify(retentionMapper).redactHandoffContent(any(Date.class), any(Date.class), eq(25));
        order.verify(retentionMapper).deleteRunSteps(any(Date.class), eq(25));
        order.verify(retentionMapper).deleteRuns(any(Date.class), eq(25));
        order.verify(retentionMapper).redactFeedbackContent(any(Date.class), eq(25));
        order.verify(retentionMapper).expireExportSnapshots(any(Date.class), eq(25));
    }
}
