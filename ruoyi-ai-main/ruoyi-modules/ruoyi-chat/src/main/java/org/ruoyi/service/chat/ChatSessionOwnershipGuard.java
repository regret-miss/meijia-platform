package org.ruoyi.service.chat;

import lombok.RequiredArgsConstructor;
import org.ruoyi.domain.vo.chat.ChatSessionVo;
import org.ruoyi.mapper.chat.ChatSessionMapper;
import org.springframework.stereotype.Component;

/** Fail-closed ownership check shared by HTTP and WebSocket chat entry points. */
@Component
@RequiredArgsConstructor
public class ChatSessionOwnershipGuard {

    private final ChatSessionMapper sessionMapper;

    public void requireOwned(Long userId, Long sessionId) {
        ownedSession(userId, sessionId);
    }

    public ChatSessionVo ownedSession(Long userId, Long sessionId) {
        if (userId == null || userId <= 0 || sessionId == null || sessionId <= 0) {
            throw new IllegalArgumentException("An authenticated chat session is required");
        }
        ChatSessionVo session = sessionMapper.selectVoById(sessionId);
        if (session == null || !userId.equals(session.getUserId())) {
            // Do not reveal whether a guessed identifier exists.
            throw new IllegalArgumentException("Chat session is unavailable");
        }
        return session;
    }
}
