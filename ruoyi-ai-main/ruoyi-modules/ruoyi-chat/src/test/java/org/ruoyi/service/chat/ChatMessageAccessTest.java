package org.ruoyi.service.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.common.chat.domain.bo.chat.ChatMessageBo;
import org.ruoyi.common.chat.domain.vo.chat.ChatMessageVo;
import org.ruoyi.common.chat.entity.chat.ChatMessage;
import org.ruoyi.common.satoken.utils.LoginHelper;
import org.ruoyi.mapper.chat.ChatMessageMapper;
import org.ruoyi.service.chat.impl.ChatMessageServiceImpl;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@Tag("dev")
class ChatMessageAccessTest {
    private final ChatMessageMapper mapper = mock(ChatMessageMapper.class);
    private final ChatSessionOwnershipGuard guard = mock(ChatSessionOwnershipGuard.class);
    private final ChatMessageServiceImpl service = new ChatMessageServiceImpl(mapper, guard);

    @Test
    void foreignMessageCannotBeReadEditedOrDeleted() {
        when(mapper.selectVoById(42L)).thenReturn(message(42L, 2L, 12L));
        try (var login = mockStatic(LoginHelper.class)) {
            login.when(LoginHelper::getUserId).thenReturn(1L);
            ChatMessageBo edit = new ChatMessageBo();
            edit.setId(42L);
            edit.setUserId(1L);

            assertThrows(IllegalArgumentException.class, () -> service.queryById(42L));
            assertThrows(IllegalArgumentException.class, () -> service.updateByBo(edit));
            assertThrows(IllegalArgumentException.class,
                () -> service.deleteWithValidByIds(List.of(42L), false));

            verify(mapper, times(3)).selectVoById(42L);
            verifyNoMoreInteractions(mapper);
        }
    }

    @Test
    void insertingIntoForeignSessionFailsBeforePersistence() {
        doThrow(new IllegalArgumentException("unavailable")).when(guard).requireOwned(1L, 12L);
        try (var login = mockStatic(LoginHelper.class)) {
            login.when(LoginHelper::getUserId).thenReturn(1L);
            ChatMessageBo create = new ChatMessageBo();
            create.setSessionId(12L);
            create.setUserId(2L);

            assertThrows(IllegalArgumentException.class, () -> service.insertByBo(create));

            assertEquals(1L, create.getUserId());
            verifyNoInteractions(mapper);
        }
    }

    @Test
    void exportAlwaysUsesAuthenticatedOwner() {
        when(mapper.selectVoList(any())).thenReturn(List.of());
        try (var login = mockStatic(LoginHelper.class)) {
            login.when(LoginHelper::getUserId).thenReturn(1L);
            ChatMessageBo query = new ChatMessageBo();
            query.setUserId(2L);

            service.queryList(query);

            assertEquals(1L, query.getUserId());
        }
    }

    @Test
    void editingMessageCannotMoveItIntoAnotherSession() {
        when(mapper.selectVoById(41L)).thenReturn(message(41L, 1L, 11L));
        try (var login = mockStatic(LoginHelper.class)) {
            login.when(LoginHelper::getUserId).thenReturn(1L);
            ChatMessageBo edit = new ChatMessageBo();
            edit.setId(41L);
            edit.setSessionId(12L);

            assertThrows(IllegalArgumentException.class, () -> service.updateByBo(edit));

            verify(mapper).selectVoById(41L);
            verifyNoMoreInteractions(mapper);
        }
    }

    @Test
    void asyncSaveUsesExplicitOwnerWithoutRequestLogin() {
        when(mapper.insert(any(ChatMessage.class))).thenReturn(1);
        try (var login = mockStatic(LoginHelper.class)) {
            service.saveChatMessage(1L, 11L, "reply", "assistant", "model");

            verify(guard).requireOwned(1L, 11L);
            verify(mapper).insert(argThat((ChatMessage row) -> row.getUserId().equals(1L)
                && row.getSessionId().equals(11L)
                && row.getContent().equals("reply")
                && row.getRole().equals("assistant")
                && row.getModelName().equals("model")));
            login.verifyNoInteractions();
        }
    }

    private static ChatMessageVo message(Long id, Long userId, Long sessionId) {
        ChatMessageVo message = new ChatMessageVo();
        message.setId(id);
        message.setUserId(userId);
        message.setSessionId(sessionId);
        return message;
    }
}
