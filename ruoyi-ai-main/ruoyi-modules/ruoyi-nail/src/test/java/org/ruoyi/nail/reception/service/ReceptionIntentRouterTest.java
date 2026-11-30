package org.ruoyi.nail.reception.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.reception.ai.ReceptionAnswerGenerator;
import org.ruoyi.nail.reception.ai.ReceptionIntentClassifier;
import org.ruoyi.nail.reception.ai.ReceptionModelUnavailableException;
import org.ruoyi.nail.reception.ai.ReceptionOutputValidator;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.observability.ReceptionTraceRecorder;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.ruoyi.nail.reception.tool.ReceptionCapability;
import org.ruoyi.nail.reception.tool.ReceptionToolRegistry;
import org.ruoyi.nail.reception.tool.ReceptionToolResult;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ReceptionIntentRouterTest {
    @Mock private ReceptionToolRegistry toolRegistry;
    @Mock private ReceptionAnswerGenerator answerGenerator;
    @Mock private ReceptionOutputValidator outputValidator;
    @Mock private ReceptionIntentClassifier intentClassifier;
    @Mock private ReceptionMetrics metrics;
    @Mock private ReceptionAgentExecutor agentExecutor;
    @Mock private AppointmentFlowOrchestrator appointmentOrchestrator;
    @Mock private ReceptionTenantModeService tenantModeService;
    @Mock private ReceptionTraceRecorder traceRecorder;

    private ReceptionProperties properties;
    private ReceptionIntentRouter router;

    @BeforeEach
    void setUp() {
        properties = new ReceptionProperties();
        // 默认关闭所有模型增强路径，保证既有行为不变（关键词快速通道 + 兜底）
        router = new ReceptionIntentRouter(toolRegistry, answerGenerator, outputValidator,
            intentClassifier, metrics, agentExecutor, properties, appointmentOrchestrator, tenantModeService,
            traceRecorder);
        lenient().when(intentClassifier.classify(any(), any())).thenReturn(null);
    }

    @Test
    void priceAndScheduleQuestionsNeverInvokeRagOrModel() {
        when(toolRegistry.execute(eq(ReceptionCapability.QUERY_PRICE), any()))
            .thenReturn(new ReceptionToolResult("光疗甲基础款 298 元", List.of()));
        when(toolRegistry.execute(eq(ReceptionCapability.QUERY_SCHEDULE), any()))
            .thenReturn(new ReceptionToolResult("明天 10:00 可预约", List.of()));

        ReceptionDecision price = router.decide("tenant-a", "光疗甲多少钱");
        ReceptionDecision schedule = router.decide("tenant-a", "明天有空可以预约吗");

        assertEquals("PRICE", price.intent());
        assertEquals("SCHEDULE", schedule.intent());
        assertFalse(price.handoff());
        assertFalse(schedule.handoff());
        verifyNoInteractions(answerGenerator, outputValidator);
    }

    @Test
    void modelFailureProducesAuditableHandoffDecision() {
        when(toolRegistry.execute(eq(ReceptionCapability.QUERY_KNOWLEDGE), any()))
            .thenReturn(new ReceptionToolResult("", List.of(
                new KnowledgeEvidence(1L, 1, "猫眼甲", "适合冷白皮", "STYLE", 0.9))));
        when(answerGenerator.generate(any(), any(), any(), org.mockito.ArgumentMatchers.isNull()))
            .thenThrow(new ReceptionModelUnavailableException("token=secret"));

        ReceptionDecision decision = router.decide("tenant-a", "猫眼甲适合什么肤色");

        assertTrue(decision.handoff());
        assertEquals("PROVIDER_ERROR", decision.handoffTrigger());
        assertFalse(decision.handoffReason().contains("secret"));
    }

    @Test
    void sensitiveKeywordAlwaysHandsOffWithoutModelCall() {
        ReceptionDecision decision = router.decide("tenant-a", "我要投诉你们");

        assertTrue(decision.handoff());
        assertEquals("SENSITIVE_INTENT", decision.handoffTrigger());
        verifyNoInteractions(answerGenerator, intentClassifier, agentExecutor);
    }

    @Test
    void sensitiveClassifierResultHandsOffWithoutAnswerGeneration() {
        when(intentClassifier.classify("tenant-a", "做完指甲现在又红又肿"))
            .thenReturn(new org.ruoyi.nail.reception.ai.ReceptionIntentResult(
                org.ruoyi.nail.reception.ai.ReceptionIntentCategory.SENSITIVE, 0.95D,
                null, null, null, null, "客户存在健康风险"));

        ReceptionDecision decision = router.decide("tenant-a", "做完指甲现在又红又肿");

        assertTrue(decision.handoff());
        assertEquals("SENSITIVE_INTENT", decision.handoffTrigger());
        verifyNoInteractions(toolRegistry, answerGenerator, outputValidator, appointmentOrchestrator);
    }

    @Test
    void completedAppointmentDraftCreatesStaffHandoffInsteadOfClaimingItIsBooked() {
        var intent = new org.ruoyi.nail.reception.ai.ReceptionIntentResult(
            org.ruoyi.nail.reception.ai.ReceptionIntentCategory.APPOINTMENT_INTENT, 0.95D,
            "纯色", "明天下午", null, null, "想到店做美甲");
        when(intentClassifier.classify("tenant-a", "想做个纯色明天下午去"))
            .thenReturn(intent);
        var draft = org.mockito.Mockito.mock(org.ruoyi.nail.reception.dto.AppointmentDraftVo.class);
        var step = AppointmentFlowOrchestrator.StepResult.confirm(draft);
        when(appointmentOrchestrator.orchestrate("tenant-a", 42L, intent, null)).thenReturn(step);

        ReceptionDecision decision = router.decide("tenant-a", "想做个纯色明天下午去", 42L);

        assertTrue(decision.handoff());
        assertEquals("APPOINTMENT_NEEDS_STAFF_CONFIRMATION", decision.handoffTrigger());
        assertTrue(step.reply().contains("尚未锁定"));
        assertFalse(step.reply().contains("请回复"));
        verifyNoInteractions(answerGenerator, outputValidator, toolRegistry);
    }
}
