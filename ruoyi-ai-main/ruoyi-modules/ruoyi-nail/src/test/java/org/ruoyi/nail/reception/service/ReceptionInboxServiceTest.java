package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.domain.NailHandoffTask;
import org.ruoyi.nail.reception.dto.ConversationQuery;
import org.ruoyi.nail.reception.dto.HandoffTaskQuery;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.reception.mapper.NailHandoffTaskMapper;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("dev")
class ReceptionInboxServiceTest {

    /** 缺省 pageSize 时回落 20 条，避免 PageQuery 默认的"查全部"；显式 pageSize 原样透传。 */
    @Test
    void conversationAndHandoffListsFallBackToDefaultPageSizeWhenOmittedAndKeepExplicitSize() {
        NailConversationMapper conversationMapper = mock(NailConversationMapper.class);
        NailHandoffTaskMapper handoffMapper = mock(NailHandoffTaskMapper.class);
        TenantFeatureGuard featureGuard = mock(TenantFeatureGuard.class);
        when(featureGuard.requireFeature("nail.reception")).thenReturn("tenant-a");
        AtomicReference<Page<NailConversation>> conversations = new AtomicReference<>();
        AtomicReference<Page<NailHandoffTask>> handoffs = new AtomicReference<>();
        when(conversationMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<NailConversation> page = invocation.getArgument(0);
            conversations.set(page);
            return page;
        });
        when(handoffMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<NailHandoffTask> page = invocation.getArgument(0);
            handoffs.set(page);
            return page;
        });
        ReceptionInboxService service = new ReceptionInboxService(conversationMapper, null, null, handoffMapper,
            null, null, null, featureGuard, null, null, null);

        service.listConversations(new ConversationQuery(), new PageQuery(null, 1));
        service.listHandoffs(new HandoffTaskQuery(), new PageQuery(null, 1));
        assertEquals(20, conversations.get().getSize());
        assertEquals(20, handoffs.get().getSize());

        service.listConversations(new ConversationQuery(), new PageQuery(100, 1));
        service.listHandoffs(new HandoffTaskQuery(), new PageQuery(100, 1));
        assertEquals(100, conversations.get().getSize());
        assertEquals(100, handoffs.get().getSize());
    }
}