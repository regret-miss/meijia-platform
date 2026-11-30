package org.ruoyi.nail.reception.ai;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 会话上下文加载器（阶段 B）。
 *
 * <p>负责把一个会话最近 N 轮消息加载出来，并按时间正序返回。
 * N 由 {@code ReceptionProperties.contextMaxTurns} 控制（默认 30）。</p>
 */
@Component
@RequiredArgsConstructor
public class ConversationContextLoader {

    private final NailChannelMessageMapper messageMapper;
    private final ReceptionProperties properties;

    /**
     * 加载最近 N 轮消息，按时间正序（最早在前）。返回的列表已脱敏。
     *
     * @param tenantId        租户
     * @param conversationId  会话 ID（可能为 null，例如新会话）
     * @return 消息列表（已过滤空内容、已按时间正序），若 conversationId 为空返回空列表
     */
    public List<ConversationTurn> loadRecentTurns(String tenantId, Long conversationId) {
        return loadRecentTurns(tenantId, conversationId, null);
    }

    /**
     * 加载最近 N 轮消息，按时间正序（最早在前），并显式排除当前正在处理的入站消息 ID，
     * 避免当前问题既出现在历史上下文又出现在最新客户消息中，同时保证重复兜圈检测正常工作。
     */
    public List<ConversationTurn> loadRecentTurns(String tenantId, Long conversationId, Long excludeMessageId) {
        if (conversationId == null) {
            return Collections.emptyList();
        }
        // One exchange contains a customer message and an assistant reply.
        int limit = clamp(properties.getContextMaxTurns(), 10, 100) * 2 + (excludeMessageId == null ? 0 : 1);
        // 注意：mapper 查询是倒序的（最新在前），这里反转成正序
        List<NailChannelMessage> desc = messageMapper.selectRecentByConversation(tenantId, conversationId, limit);
        if (desc == null || desc.isEmpty()) {
            return Collections.emptyList();
        }
        List<ConversationTurn> ordered = new ArrayList<>(desc.size());
        for (int i = desc.size() - 1; i >= 0; i--) {
            NailChannelMessage m = desc.get(i);
            if (excludeMessageId != null && excludeMessageId.equals(m.getId())) {
                continue;
            }
            String content = m.getContent();
            if (content == null || content.isBlank()) {
                continue;
            }
            // 二次脱敏（即使 ContextAssembler 也会脱，这里多一道防线）
            content = ReceptionContextAssembler.mask(content);
            String role = "INBOUND".equalsIgnoreCase(m.getDirection()) ? "user" : "assistant";
            ordered.add(new ConversationTurn(role, content, m.getCreateTime()));
        }
        return limitHistory(ordered, clamp(properties.getContextMaxTokens(), 500, 32000));
    }

    /** Conservative UTF-8 byte budget; independent of the configured provider's tokenizer. */
    static List<ConversationTurn> limitHistory(List<ConversationTurn> turns, int budget) {
        List<ConversationTurn> kept = new ArrayList<>();
        int remaining = budget;
        for (int i = turns.size() - 1; i >= 0; i--) {
            ConversationTurn turn = turns.get(i);
            int size = utf8Size(turn.content()) + 40; // reserve role/XML framing
            if (size > remaining) {
                if (kept.isEmpty() && remaining > 60) {
                    String clipped = clipUtf8(turn.content(), remaining - 60) + "[内容已截断]";
                    kept.add(new ConversationTurn(turn.role(), clipped, turn.timestamp()));
                }
                break;
            }
            kept.add(turn);
            remaining -= size;
        }
        Collections.reverse(kept);
        return List.copyOf(kept);
    }

    private static int utf8Size(String content) {
        return content.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    }

    private static String clipUtf8(String content, int bytes) {
        int end = 0;
        while (end < content.length()) {
            int cp = content.codePointAt(end);
            int size = cp <= 0x7f ? 1 : cp <= 0x7ff ? 2 : cp <= 0xffff ? 3 : 4;
            if (size > bytes) break;
            bytes -= size;
            end += Character.charCount(cp);
        }
        return content.substring(0, end);
    }

    private static int clamp(int value, int min, int max) {
        if (value < min) return min;
        if (value > max) return max;
        return value;
    }

    public record ConversationTurn(String role, String content, java.util.Date timestamp) {}
}
