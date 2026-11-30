package org.ruoyi.nail.reception.ai;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ConversationContextLoaderTest {

    @Mock private NailChannelMessageMapper messageMapper;

    private ReceptionProperties properties;
    private ConversationContextLoader loader;

    @BeforeEach
    void setUp() {
        properties = new ReceptionProperties();
        properties.setContextMaxTurns(30);
        loader = new ConversationContextLoader(messageMapper, properties);
    }

    @Test
    void nullConversationReturnsEmpty() {
        assertTrue(loader.loadRecentTurns("t", null).isEmpty());
    }

    @Test
    void reversesDescendingToAscendingAndMasks() {
        // mapper 返回倒序（最新在前）：msg2(新) -> msg1(旧)
        NailChannelMessage msg2 = message("OUTBOUND", "好的，已记录", 2000L);
        NailChannelMessage msg1 = message("INBOUND", "我手机号 13800138000", 1000L);
        when(messageMapper.selectRecentByConversation(eq("t"), eq(1L), anyInt()))
            .thenReturn(List.of(msg2, msg1));

        List<ConversationContextLoader.ConversationTurn> turns = loader.loadRecentTurns("t", 1L);

        assertEquals(2, turns.size());
        // 反转后：旧的消息在前
        assertEquals("user", turns.get(0).role());
        assertEquals("assistant", turns.get(1).role());
        // 脱敏生效
        assertFalse(turns.get(0).content().contains("13800138000"));
        assertTrue(turns.get(0).content().contains("[PHONE_REDACTED]"));
    }

    @Test
    void filtersBlankContent() {
        NailChannelMessage blank = message("INBOUND", "   ", 1000L);
        NailChannelMessage ok = message("OUTBOUND", "可以约", 2000L);
        when(messageMapper.selectRecentByConversation(any(), any(), anyInt()))
            .thenReturn(List.of(ok, blank));

        List<ConversationContextLoader.ConversationTurn> turns = loader.loadRecentTurns("t", 1L);

        assertEquals(1, turns.size());
        assertEquals("可以约", turns.get(0).content());
    }

    @Test
    void thirtyExchangesLoadSixtyMessages() {
        when(messageMapper.selectRecentByConversation("t", 1L, 60)).thenReturn(List.of());
        loader.loadRecentTurns("t", 1L);
        verify(messageMapper).selectRecentByConversation("t", 1L, 60);
    }

    @Test
    void budgetDropsOldestMessagesAndRetainsRecentContextInOrder() {
        var turns = List.of(
            new ConversationContextLoader.ConversationTurn("user", "旧".repeat(200), new Date(1)),
            new ConversationContextLoader.ConversationTurn("assistant", "答复", new Date(2)),
            new ConversationContextLoader.ConversationTurn("user", "最新问题", new Date(3)));
        var result = ConversationContextLoader.limitHistory(turns, 500);
        assertEquals(List.of(turns.get(1), turns.get(2)), result);
    }

    @Test
    void oversizedChineseMessageIsBoundedWithoutBreakingSurrogatePairs() {
        var turns = List.of(new ConversationContextLoader.ConversationTurn(
            "user", "美甲💅".repeat(1000), new Date()));
        var result = ConversationContextLoader.limitHistory(turns, 500);
        assertEquals(1, result.size());
        assertTrue(result.get(0).content().endsWith("[内容已截断]"));
        assertTrue(result.get(0).content().getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 40 <= 500);
        assertFalse(result.get(0).content().contains("\uFFFD"));
    }

    private static NailChannelMessage message(String direction, String content, long time) {
        NailChannelMessage m = new NailChannelMessage();
        m.setDirection(direction);
        m.setContent(content);
        m.setCreateTime(new Date(time));
        return m;
    }
}
