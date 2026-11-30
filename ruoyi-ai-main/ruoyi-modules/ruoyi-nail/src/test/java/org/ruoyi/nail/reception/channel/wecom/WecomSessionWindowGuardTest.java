package org.ruoyi.nail.reception.channel.wecom;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;

import java.time.Duration;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class WecomSessionWindowGuardTest {

    @Mock
    private NailChannelMessageMapper messageMapper;

    @Test
    void nonWecomChannelNeverChecksTheWindow() {
        ReceptionProperties properties = properties(48);
        WecomSessionWindowGuard guard = new WecomSessionWindowGuard(messageMapper, properties);

        assertNull(guard.rejectionReason("tenant-a", "MOCK", "user-1", new Date()));
        verify(messageMapper, never()).selectCount(any());
    }

    @Test
    void inboundInsideWindowAllowsSending() {
        ReceptionProperties properties = properties(48);
        WecomSessionWindowGuard guard = new WecomSessionWindowGuard(messageMapper, properties);
        when(messageMapper.selectCount(any())).thenReturn(1L);

        assertNull(guard.rejectionReason("tenant-a", "WECOM", "user-1", new Date()));
    }

    @Test
    void staleConversationIsRejectedWithExplicitReason() {
        ReceptionProperties properties = properties(48);
        WecomSessionWindowGuard guard = new WecomSessionWindowGuard(messageMapper, properties);
        when(messageMapper.selectCount(any())).thenReturn(0L);

        assertEquals("wecom-session-window-expired",
            guard.rejectionReason("tenant-a", "WECOM", "user-1", new Date()));
    }

    private static ReceptionProperties properties(long windowHours) {
        ReceptionProperties properties = new ReceptionProperties();
        properties.setWecomSessionWindow(Duration.ofHours(windowHours));
        return properties;
    }
}