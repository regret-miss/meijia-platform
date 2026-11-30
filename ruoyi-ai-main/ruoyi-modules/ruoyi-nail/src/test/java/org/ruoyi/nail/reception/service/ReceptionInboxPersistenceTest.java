package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.reception.channel.ChannelMessage;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;

import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ReceptionInboxPersistenceTest {
    @Mock private NailChannelMessageMapper messageMapper;

    @BeforeAll
    static void metadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "inboxTest");
        assistant.setCurrentNamespace("inboxTest");
        TableInfoHelper.initTableInfo(assistant, NailChannelMessage.class);
    }

    @Test
    void tenRepeatedDeliveriesInsertOnlyOneInboundMessage() {
        AtomicReference<NailChannelMessage> stored = new AtomicReference<>();
        when(messageMapper.selectOne(any(), eq(false))).thenAnswer(ignored -> stored.get());
        when(messageMapper.insert(any(NailChannelMessage.class))).thenAnswer(invocation -> {
            NailChannelMessage message = invocation.getArgument(0);
            message.setId(100L);
            stored.set(message);
            return 1;
        });
        ReceptionInboxPersistence persistence = new ReceptionInboxPersistence(messageMapper,
            new ReceptionProperties());
        ChannelMessage message = new ChannelMessage("external-1", "user-1", "王女士", "TEXT",
            "光疗甲多少钱", "{}", new Date());

        int inserted = 0;
        for (int index = 0; index < 10; index++) {
            if (persistence.persistInbound("tenant-a", "MOCK", message).inserted()) {
                inserted++;
            }
        }

        assertEquals(1, inserted);
        verify(messageMapper, times(1)).insert(any(NailChannelMessage.class));
    }
}
