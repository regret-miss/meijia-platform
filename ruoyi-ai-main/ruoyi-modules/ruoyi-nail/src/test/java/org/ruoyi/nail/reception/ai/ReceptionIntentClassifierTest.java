package org.ruoyi.nail.reception.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.common.chat.domain.vo.chat.ChatModelVo;
import org.ruoyi.common.chat.service.chat.IChatModelService;
import org.ruoyi.factory.ChatServiceFactory;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.service.ReceptionTenantModeService;

import java.time.Duration;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@Tag("dev")
class ReceptionIntentClassifierTest {
    private final ReceptionProperties properties = new ReceptionProperties();
    private final IChatModelService models = mock(IChatModelService.class);
    private final ChatServiceFactory factory = mock(ChatServiceFactory.class);
    private final ReceptionTenantModeService modes = mock(ReceptionTenantModeService.class);
    private final ReceptionMetrics metrics = mock(ReceptionMetrics.class);
    private final ReceptionModelGuard guard = mock(ReceptionModelGuard.class);
    private ReceptionIntentClassifier classifier;

    @BeforeEach
    void setUp() {
        properties.setIntentModelEnabled(true);
        properties.setRulesOnly(false);
        properties.setModelName("classifier-model");
        classifier = new ReceptionIntentClassifier(properties, models, factory, modes,
            new ObjectMapper(), metrics, guard);
    }

    @Test
    void globalModelSwitchDisablesClassifierEvenWhenIntentSwitchIsOn() {
        properties.setModelEnabled(false);

        assertNull(classifier.classify("tenant-a", "你好"));

        verifyNoInteractions(models, factory, guard);
    }

    @Test
    void classificationUsesConfiguredDeadlineAndSharedGuard() {
        properties.setModelEnabled(true);
        properties.setIntentModelTimeoutMs(750);
        when(models.selectModelByName("classifier-model")).thenReturn(new ChatModelVo());
        when(guard.execute(eq("tenant-a"), eq("classifier-model"), eq(Duration.ofMillis(750)),
            org.mockito.ArgumentMatchers.<Supplier<String>>any()))
            .thenReturn("{\"category\":\"SENSITIVE\",\"confidence\":0.95}");

        ReceptionIntentResult result = classifier.classify("tenant-a", "做完指甲现在又红又肿");

        assertEquals(ReceptionIntentCategory.SENSITIVE, result.category());
        verify(guard).execute(eq("tenant-a"), eq("classifier-model"), eq(Duration.ofMillis(750)), any());
        verifyNoInteractions(factory);
    }

    @Test
    void guardFailureFallsBackInsteadOfEscapingReceptionWorker() {
        properties.setModelEnabled(true);
        when(models.selectModelByName("classifier-model")).thenReturn(new ChatModelVo());
        when(guard.execute(any(), any(), any(Duration.class), org.mockito.ArgumentMatchers.<Supplier<String>>any()))
            .thenThrow(new ReceptionModelUnavailableException("timeout"));

        assertNull(classifier.classify("tenant-a", "你好"));

        verify(metrics).recordClassifierOutcome("tenant-a", "exception");
    }
}
