package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.domain.NailReceptionFeedback;
import org.ruoyi.nail.reception.domain.NailReceptionFeedbackTransition;
import org.ruoyi.nail.reception.domain.NailReceptionRegressionCase;
import org.ruoyi.nail.reception.dto.CreateReceptionFeedbackRequest;
import org.ruoyi.nail.reception.dto.ReceptionFeedbackVo;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.mapper.NailReceptionFeedbackMapper;
import org.ruoyi.nail.reception.mapper.NailReceptionFeedbackTransitionMapper;
import org.ruoyi.nail.reception.mapper.NailReceptionRegressionCaseMapper;
import org.ruoyi.nail.reception.mapper.ReceptionRunMapper;
import org.ruoyi.nail.reception.mapper.ReceptionRunStepMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.runtime.ReceptionRun;
import org.ruoyi.nail.reception.runtime.ReceptionRunStep;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ReceptionFeedbackServiceTest {
    @Mock private NailReceptionFeedbackMapper feedbackMapper;
    @Mock private NailReceptionFeedbackTransitionMapper transitionMapper;
    @Mock private NailReceptionRegressionCaseMapper regressionMapper;
    @Mock private ReceptionRunMapper runMapper;
    @Mock private ReceptionRunStepMapper stepMapper;
    @Mock private NailChannelMessageMapper messageMapper;
    @Mock private TenantFeatureGuard featureGuard;
    @Mock private NailOperatorProvider operatorProvider;
    @Mock private ReceptionTenantModeService tenantModeService;

    @BeforeAll
    static void metadata() {
        init(NailReceptionFeedback.class, "feedbackTest");
        init(NailReceptionFeedbackTransition.class, "feedbackTransitionTest");
        init(NailReceptionRegressionCase.class, "regressionCaseTest");
        init(ReceptionRun.class, "feedbackRunTest");
        init(ReceptionRunStep.class, "feedbackStepTest");
        init(NailChannelMessage.class, "feedbackMessageTest");
    }

    @Test
    void recordBindsRunEvidenceMasksPiiAndCountsTowardTenantQualityDegrade() {
        when(featureGuard.requireFeature("nail.reception")).thenReturn("tenant-a");
        when(operatorProvider.currentUserId()).thenReturn(77L);
        when(feedbackMapper.selectOne(any(), eq(false))).thenReturn(null);
        ReceptionRun run = new ReceptionRun();
        run.setId(10L);
        run.setTenantId("tenant-a");
        run.setInboundMessageId(20L);
        run.setRoute("OPEN_QUESTION");
        run.setStatus("COMPLETED");
        run.setFailureCode("");
        when(runMapper.selectOne(any(), eq(false))).thenReturn(run);
        NailChannelMessage inbound = message(20L, "INBOUND", "联系我 13800138000");
        NailChannelMessage outbound = message(21L, "OUTBOUND", "原回复");
        AtomicInteger lookups = new AtomicInteger();
        when(messageMapper.selectOne(any(), eq(false))).thenAnswer(ignored ->
            lookups.incrementAndGet() == 1 ? inbound : outbound);
        ReceptionRunStep step = new ReceptionRunStep();
        step.setEvidenceJson("[{\"entryId\":1,\"version\":2}]");
        when(stepMapper.selectList(any())).thenReturn(List.of(step));
        when(feedbackMapper.insert(any(NailReceptionFeedback.class))).thenAnswer(invocation -> {
            NailReceptionFeedback feedback = invocation.getArgument(0);
            feedback.setId(30L);
            return 1;
        });
        ReceptionFeedbackService service = service();

        ReceptionFeedbackVo result = service.record(10L, "feedback-create-0001",
            new CreateReceptionFeedbackRequest("正确回复 13900139000", "事实错误", "KNOWLEDGE",
                "UPDATE_KNOWLEDGE", "已复核"));

        assertFalse(result.questionMasked().contains("13800138000"));
        assertFalse(result.correctedReplyMasked().contains("13900139000"));
        assertEquals("[{\"entryId\":1,\"version\":2}]", result.knowledgeEvidenceJson());
        verify(tenantModeService).recordQualityFailure("tenant-a", "HUMAN_CORRECTION");
    }

    private ReceptionFeedbackService service() {
        return new ReceptionFeedbackService(feedbackMapper, transitionMapper, regressionMapper, runMapper,
            stepMapper, messageMapper, featureGuard, operatorProvider, new ReceptionProperties(),
            new ReceptionMetrics(new SimpleMeterRegistry()), tenantModeService);
    }

    private static NailChannelMessage message(Long id, String direction, String content) {
        NailChannelMessage message = new NailChannelMessage();
        message.setId(id);
        message.setTenantId("tenant-a");
        message.setDirection(direction);
        message.setContent(content);
        return message;
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
