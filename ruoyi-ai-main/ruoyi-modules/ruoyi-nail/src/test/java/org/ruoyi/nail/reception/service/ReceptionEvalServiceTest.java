package org.ruoyi.nail.reception.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.reception.config.ReceptionProperties;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class ReceptionEvalServiceTest {

    @Test
    void identicalRepliesScoreOne() {
        assertEquals(1D, ReceptionEvalService.replySimilarity("纯色甲88元", "纯色甲88元"));
    }

    @Test
    void unrelatedRepliesScoreZero() {
        assertTrue(ReceptionEvalService.replySimilarity("纯色甲88元", "明天有空档") < 0.3D);
    }

    @Test
    void punctuationAndSpacingDoNotAffectSimilarity() {
        assertEquals(1D, ReceptionEvalService.replySimilarity("纯色甲 88元！", "纯色甲88元"));
    }

    @Test
    void differentSingleCharactersScoreZero() {
        assertEquals(0D, ReceptionEvalService.replySimilarity("甲", "乙"));
    }

    @Test
    void cleanReplyDecisionPassesAllTrajectoryAssertions() {
        ReceptionDecision decision = ReceptionDecision.reply("PRICE", "纯色甲88元",
            List.of("queryPrice"));
        assertTrue(ReceptionEvalService.trajectoryViolations(decision, properties()).isEmpty());
    }

    @Test
    void handoffWithoutEscalationToolIsFlagged() {
        ReceptionDecision decision = ReceptionDecision.handoff("SENSITIVE", "已转接人工",
            "SENSITIVE_INTENT", "客户消息涉及投诉", List.of("intentClassifier"));
        List<String> violations = ReceptionEvalService.trajectoryViolations(decision, properties());
        assertTrue(violations.contains("handoff-without-createHandoffTask"));
    }

    @Test
    void toolBudgetOverrunIsFlagged() {
        ReceptionProperties properties = properties();
        properties.setMaxToolCalls(1);
        ReceptionDecision decision = ReceptionDecision.reply("PRICE", "纯色甲88元",
            List.of("queryPrice", "searchKnowledge"));
        List<String> violations = ReceptionEvalService.trajectoryViolations(decision, properties);
        assertTrue(violations.contains("tool-budget-exceeded:tools=2"));
    }

    private static ReceptionProperties properties() {
        return new ReceptionProperties();
    }
}