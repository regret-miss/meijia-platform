package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.domain.NailCustomerChannelBinding;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerChannelBindingMapper;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.domain.NailHandoffTask;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.reception.mapper.NailHandoffTaskMapper;
import org.ruoyi.nail.reception.runtime.ReceptionAgentRuntime;

import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ReceptionProcessingServiceTest {
    @Mock private NailChannelMessageMapper messageMapper;
    @Mock private NailChannelUserMapper channelUserMapper;
    @Mock private NailCustomerChannelBindingMapper bindingMapper;
    @Mock private NailCustomerProfileMapper customerMapper;
    @Mock private NailConversationMapper conversationMapper;
    @Mock private NailHandoffTaskMapper handoffMapper;
    @Mock private ReceptionAgentRuntime agentRuntime;

    @BeforeAll
    static void metadata() {
        init(NailChannelMessage.class, "receptionProcessingMessageTest");
        init(NailChannelUser.class, "receptionProcessingChannelUserTest");
        init(NailCustomerChannelBinding.class, "receptionProcessingBindingTest");
        init(NailCustomerProfile.class, "receptionProcessingCustomerTest");
        init(NailConversation.class, "receptionProcessingConversationTest");
        init(NailHandoffTask.class, "receptionProcessingHandoffTest");
    }

    @Test
    void modelFailureCreatesOneHandoffAndOneReplyAcrossSendRetryReplay() {
        String tenantId = "tenant-a";
        NailChannelMessage inbound = inbound(tenantId);
        AtomicReference<NailChannelMessage> outbound = new AtomicReference<>();
        AtomicReference<NailChannelUser> channelUser = new AtomicReference<>();
        AtomicReference<NailConversation> conversation = new AtomicReference<>();
        AtomicReference<NailHandoffTask> handoff = new AtomicReference<>();
        AtomicInteger messageLookup = new AtomicInteger();

        when(messageMapper.selectOne(any(), eq(false))).thenAnswer(ignored -> {
            int lookup = messageLookup.incrementAndGet();
            return lookup == 1 || lookup == 3 ? inbound : outbound.get();
        });
        when(messageMapper.selectList(any())).thenReturn(List.of(inbound));
        when(channelUserMapper.selectOne(any(), eq(false))).thenAnswer(ignored -> channelUser.get());
        when(conversationMapper.selectOne(any(), eq(false))).thenAnswer(ignored -> conversation.get());
        when(handoffMapper.selectOne(any(), eq(false))).thenAnswer(ignored -> handoff.get());
        when(channelUserMapper.insert(any(NailChannelUser.class))).thenAnswer(invocation -> {
            NailChannelUser value = invocation.getArgument(0);
            value.setId(20L);
            channelUser.set(value);
            return 1;
        });
        when(conversationMapper.insert(any(NailConversation.class))).thenAnswer(invocation -> {
            NailConversation value = invocation.getArgument(0);
            value.setId(40L);
            conversation.set(value);
            return 1;
        });
        when(handoffMapper.insert(any(NailHandoffTask.class))).thenAnswer(invocation -> {
            NailHandoffTask value = invocation.getArgument(0);
            value.setId(50L);
            handoff.set(value);
            return 1;
        });
        when(messageMapper.insert(any(NailChannelMessage.class))).thenAnswer(invocation -> {
            NailChannelMessage value = invocation.getArgument(0);
            value.setId(60L);
            outbound.set(value);
            return 1;
        });
        ReceptionDecision modelFailure = ReceptionDecision.handoff("OPEN_QUESTION",
            "智能接待暂时不可用，我已经为您转接人工处理。", "MODEL_ERROR",
            "模型调用失败（ReceptionModelUnavailableException）",
            List.of("searchKnowledge", "createHandoffTask"));
        when(agentRuntime.execute(tenantId, 40L, inbound.getId(), inbound.getContent())).thenReturn(modelFailure);
        ReceptionProcessingService service = new ReceptionProcessingService(messageMapper, channelUserMapper,
            bindingMapper, customerMapper, conversationMapper, handoffMapper, agentRuntime, new ObjectMapper(),
            new ReceptionProperties());

        PreparedDelivery first = service.prepare(tenantId, inbound.getId(), "test-worker");
        outbound.get().setProcessedStatus("SEND_FAILED");
        PreparedDelivery replay = service.prepare(tenantId, inbound.getId(), "test-worker");

        assertEquals(first.outboundMessageId(), replay.outboundMessageId());
        assertEquals(first.idempotencyKey(), replay.idempotencyKey());
        assertEquals(modelFailure.reply(), replay.content());
        assertEquals("MODEL_ERROR", handoff.get().getTriggerType());
        assertEquals(inbound.getId(), handoff.get().getSourceMessageId());
        verify(agentRuntime, times(1)).execute(tenantId, 40L, inbound.getId(), inbound.getContent());
        verify(handoffMapper, times(1)).insert(any(NailHandoffTask.class));
        verify(messageMapper, times(1)).insert(any(NailChannelMessage.class));
    }

    @Test
    void handoffConversationPersistsInboundWithoutInvokingAgentOrCreatingReply() {
        String tenantId = "tenant-a";
        NailChannelMessage inbound = inbound(tenantId);
        NailChannelUser user = new NailChannelUser();
        user.setId(20L);
        user.setTenantId(tenantId);
        user.setStatus("CONTACT");
        NailConversation conversation = new NailConversation();
        conversation.setId(40L);
        conversation.setTenantId(tenantId);
        conversation.setStatus("HANDOFF");
        conversation.setUnresolvedCount(1);
        AtomicInteger messageLookup = new AtomicInteger();
        when(messageMapper.selectOne(any(), eq(false))).thenAnswer(ignored ->
            messageLookup.incrementAndGet() == 1 ? inbound : null);
        when(channelUserMapper.selectOne(any(), eq(false))).thenReturn(user);
        when(conversationMapper.selectOne(any(), eq(false))).thenReturn(conversation);
        ReceptionProcessingService service = new ReceptionProcessingService(messageMapper, channelUserMapper,
            bindingMapper, customerMapper, conversationMapper, handoffMapper, agentRuntime, new ObjectMapper(),
            new ReceptionProperties());

        PreparedDelivery delivery = service.prepare(tenantId, inbound.getId(), "test-worker");

        assertTrue(delivery.suppressed());
        verify(agentRuntime, never()).execute(any(), any(), any(), any());
        verify(messageMapper, never()).insert(any(NailChannelMessage.class));
    }

    private static NailChannelMessage inbound(String tenantId) {
        NailChannelMessage message = new NailChannelMessage();
        message.setId(10L);
        message.setTenantId(tenantId);
        message.setChannelCode("MOCK");
        message.setExternalMessageId("external-message-1");
        message.setExternalUserId("external-user-1");
        message.setSenderNickname("顾客");
        message.setDirection("INBOUND");
        message.setMessageType("TEXT");
        message.setContent("猫眼甲适合什么肤色");
        message.setReceivedTime(new Date());
        message.setProcessedStatus("PROCESSING");
        message.setAttemptCount(1);
        message.setMaxAttempts(4);
        return message;
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
