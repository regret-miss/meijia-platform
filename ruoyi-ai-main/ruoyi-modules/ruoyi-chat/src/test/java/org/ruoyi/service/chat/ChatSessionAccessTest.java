package org.ruoyi.service.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.common.satoken.utils.LoginHelper;
import org.ruoyi.domain.bo.chat.ChatSessionBo;
import org.ruoyi.domain.vo.chat.ChatSessionVo;
import org.ruoyi.mapper.chat.ChatSessionMapper;
import org.ruoyi.service.chat.impl.ChatSessionServiceImpl;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("dev")
class ChatSessionAccessTest {
    private final ChatSessionMapper mapper = mock(ChatSessionMapper.class);
    private final ChatSessionOwnershipGuard guard = new ChatSessionOwnershipGuard(mapper);
    private final ChatSessionServiceImpl service = new ChatSessionServiceImpl(mapper, guard);

    @Test
    void detailAndEditRejectAnotherUsersSession() {
        ChatSessionVo alien = session(42L, 2L);
        when(mapper.selectVoById(42L)).thenReturn(alien);
        try (var login = mockStatic(LoginHelper.class)) {
            login.when(LoginHelper::getUserId).thenReturn(1L);
            ChatSessionBo edit = new ChatSessionBo();
            edit.setId(42L);
            edit.setUserId(1L);

            assertThrows(IllegalArgumentException.class, () -> service.queryById(42L));
            assertThrows(IllegalArgumentException.class, () -> service.updateByBo(edit));

            verify(mapper, times(2)).selectVoById(42L);
            verifyNoMoreInteractions(mapper);
        }
    }

    @Test
    void mixedOwnerBatchDeletesNothingEvenWhenOptionalValidationIsDisabled() {
        when(mapper.selectVoById(41L)).thenReturn(session(41L, 1L));
        when(mapper.selectVoById(42L)).thenReturn(session(42L, 2L));
        try (var login = mockStatic(LoginHelper.class)) {
            login.when(LoginHelper::getUserId).thenReturn(1L);

            assertThrows(IllegalArgumentException.class,
                () -> service.deleteWithValidByIds(List.of(41L, 42L), false));

            verify(mapper).selectVoById(41L);
            verify(mapper).selectVoById(42L);
            verifyNoMoreInteractions(mapper);
        }
    }

    @Test
    void exportQueryOverridesCallerSuppliedOwner() {
        ChatSessionBo query = new ChatSessionBo();
        query.setUserId(2L);
        when(mapper.selectVoList(any())).thenReturn(List.of());
        try (var login = mockStatic(LoginHelper.class)) {
            login.when(LoginHelper::getUserId).thenReturn(1L);

            service.queryList(query);

            assertEquals(1L, query.getUserId());
            verify(mapper).selectVoList(any());
        }
    }

    @Test
    void asyncChatGuardUsesExplicitOwnerWithoutRequestThreadLogin() {
        when(mapper.selectVoById(41L)).thenReturn(session(41L, 1L));

        assertDoesNotThrow(() -> guard.requireOwned(1L, 41L));
        assertThrows(IllegalArgumentException.class, () -> guard.requireOwned(2L, 41L));
    }

    private static ChatSessionVo session(Long id, Long userId) {
        ChatSessionVo session = new ChatSessionVo();
        session.setId(id);
        session.setUserId(userId);
        return session;
    }
}
