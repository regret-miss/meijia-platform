package org.ruoyi.nail.reception.ai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class ConversationSummarizerTest {

    private final ConversationSummarizer summarizer = new ConversationSummarizer();

    @Test
    void extractsServiceTimeAndPriceFromUserTurnsOnly() {
        List<ConversationContextLoader.ConversationTurn> turns = List.of(
            new ConversationContextLoader.ConversationTurn("user", "我想做个纯色的", null),
            new ConversationContextLoader.ConversationTurn("assistant", "好的，纯色有 298 和 398 两种", null),
            new ConversationContextLoader.ConversationTurn("user", "那周末有空吗，预算大概 300 左右", null)
        );

        String summary = summarizer.summarize(turns);

        assertTrue(summary.contains("纯色"), "应抽取服务类型");
        assertTrue(summary.contains("周末"), "应抽取时间偏好");
        assertFalse(summary.contains("好的，纯色有"), "不应把 assistant 的话当事实抽取");
    }

    @Test
    void emptyTurnsReturnEmptySummary() {
        assertTrue(summarizer.summarize(List.of()).isEmpty());
    }

    @Test
    void noRecognizableFactsReturnEmptySummary() {
        List<ConversationContextLoader.ConversationTurn> turns = List.of(
            new ConversationContextLoader.ConversationTurn("user", "你好", null)
        );
        assertTrue(summarizer.summarize(turns).isEmpty(), "无可抽取事实时应返回空串，不污染 prompt");
    }

    @Test
    void extractsTechnicianByName() {
        List<ConversationContextLoader.ConversationTurn> turns = List.of(
            new ConversationContextLoader.ConversationTurn("user", "我想找小丽老师做", null)
        );
        String summary = summarizer.summarize(turns);
        assertTrue(summary.contains("小丽"), "应抽取技师名");
    }
}