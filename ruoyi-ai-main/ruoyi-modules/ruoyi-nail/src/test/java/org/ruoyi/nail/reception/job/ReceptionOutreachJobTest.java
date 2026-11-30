package org.ruoyi.nail.reception.job;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.customer.domain.NailCustomerProfile;
import org.ruoyi.nail.customer.mapper.NailCustomerProfileMapper;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.touch.service.TouchTaskPlanner;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 沉睡唤醒外呼闭环：扫描候选后必须创建 DORMANT_WAKEUP 触达任务，
 * 并保证频率窗口幂等与单候选失败隔离。
 */
@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ReceptionOutreachJobTest {

    private static final String TENANT = "t1";
    private static final Long CONVERSATION_A = 5L;
    private static final Long CONVERSATION_B = 6L;
    private static final Long CUSTOMER_A = 55L;
    private static final Long CUSTOMER_B = 66L;

    @Mock private NailChannelMessageMapper messageMapper;
    @Mock private NailConversationMapper conversationMapper;
    @Mock private NailCustomerProfileMapper customerMapper;
    @Mock private TouchTaskPlanner planner;
    @Mock private ReceptionMetrics metrics;

    private ReceptionProperties properties;
    private ReceptionOutreachJob job;

    @BeforeEach
    void setUp() {
        properties = new ReceptionProperties();
        properties.setOutreachEnabled(true);
        job = new ReceptionOutreachJob(properties, messageMapper, conversationMapper,
            customerMapper, planner, metrics);
    }

    private NailChannelMessage candidate(Long conversationId) {
        NailChannelMessage message = new NailChannelMessage();
        message.setTenantId(TENANT);
        message.setConversationId(conversationId);
        message.setChannelCode("WECom");
        return message;
    }

    private void mockCustomer(Long channelUserId, Long customerId) {
        NailCustomerProfile profile = new NailCustomerProfile();
        profile.setId(customerId);
        lenient().when(customerMapper.selectByChannelUserId(TENANT, (long) channelUserId)).thenReturn(profile);
    }

    private void mockConversation(Long conversationId, Long channelUserId) {
        NailConversation conversation = new NailConversation();
        conversation.setChannelUserId(channelUserId);
        lenient().when(conversationMapper.selectOne(any(), anyBoolean())).thenReturn(conversation);
    }

    private void mockConversationsInOrder(Long firstChannelUserId, Long secondChannelUserId) {
        NailConversation first = new NailConversation();
        first.setChannelUserId(firstChannelUserId);
        NailConversation second = new NailConversation();
        second.setChannelUserId(secondChannelUserId);
        // 扫描按候选列表顺序逐个解析会话，stub 按调用顺序返回
        when(conversationMapper.selectOne(any(), anyBoolean())).thenReturn(first, second);
    }

    @Test
    void createsDormantWakeupTaskForEachCandidateWithinFrequencyWindow() {
        when(messageMapper.selectSilentCandidates(any(), anyString(), org.mockito.ArgumentMatchers.anyInt()))
            .thenReturn(List.of(candidate(CONVERSATION_A), candidate(CONVERSATION_B)));
        // scan 按候选顺序逐个解析会话→客户
        mockConversationsInOrder(100L, 106L);
        mockCustomer(100L, CUSTOMER_A);
        mockCustomer(106L, CUSTOMER_B);

        job.scanAndPush();

        verify(planner).scheduleDormantWakeup(eq(TENANT), eq(CUSTOMER_A), contains("dormant"), any());
        verify(planner).scheduleDormantWakeup(eq(TENANT), eq(CUSTOMER_B), contains("dormant"), any());
    }

    @Test
    void skipsCandidatesWithoutResolvableCustomer() {
        when(messageMapper.selectSilentCandidates(any(), anyString(), org.mockito.ArgumentMatchers.anyInt()))
            .thenReturn(List.of(candidate(CONVERSATION_A)));
        mockConversation(CONVERSATION_A, 999L);
        lenient().when(customerMapper.selectByChannelUserId(eq(TENANT), eq(999L))).thenReturn(null);

        job.scanAndPush();

        verify(planner, never()).scheduleDormantWakeup(any(), any(), anyString(), any());
    }

    @Test
    void singleCandidateFailureDoesNotBlockOthers() {
        when(messageMapper.selectSilentCandidates(any(), anyString(), org.mockito.ArgumentMatchers.anyInt()))
            .thenReturn(List.of(candidate(CONVERSATION_A), candidate(CONVERSATION_B)));
        mockConversationsInOrder(100L, 106L);
        mockCustomer(100L, CUSTOMER_A);
        mockCustomer(106L, CUSTOMER_B);
        doThrow(new IllegalStateException("no active channel")).when(planner)
            .scheduleDormantWakeup(eq(TENANT), eq(CUSTOMER_A), anyString(), any());

        job.scanAndPush();

        verify(planner).scheduleDormantWakeup(eq(TENANT), eq(CUSTOMER_B), contains("dormant"), any());
    }

    @Test
    void disabledOutreachNeverPlansTasks() {
        properties.setOutreachEnabled(false);
        lenient().when(messageMapper.selectSilentCandidates(any(), anyString(), org.mockito.ArgumentMatchers.anyInt()))
            .thenReturn(List.of(candidate(CONVERSATION_A)));

        job.scanAndPush();

        verify(planner, never()).scheduleDormantWakeup(any(), any(), anyString(), any());
    }
}
