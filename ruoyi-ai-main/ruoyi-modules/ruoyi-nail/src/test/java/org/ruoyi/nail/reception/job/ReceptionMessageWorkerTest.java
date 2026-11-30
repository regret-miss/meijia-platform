package org.ruoyi.nail.reception.job;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.mockito.Captor;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.reception.channel.ChannelAdapter;
import org.ruoyi.nail.reception.channel.ChannelAdapterRouter;
import org.ruoyi.nail.reception.channel.ChannelOutboundMessage;
import org.ruoyi.nail.reception.channel.OutboundSendGuard;
import org.ruoyi.nail.reception.channel.SendResult;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.lock.ReceptionConversationLockExecutor;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.service.PreparedDelivery;
import org.ruoyi.nail.reception.service.ReceptionProcessingService;
import org.ruoyi.nail.reception.service.ReceptionTenantLimiter;

import java.util.Date;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@Tag("dev")
class ReceptionMessageWorkerTest {
    private static final String TENANT = "tenant-a";

    @Mock private NailChannelMessageMapper messageMapper;
    @Mock private ReceptionProcessingService processingService;
    @Mock private ChannelAdapterRouter adapterRouter;
    @Mock private ChannelAdapter channelAdapter;
    @Captor private ArgumentCaptor<String> reasonCaptor;
    @Captor private ArgumentCaptor<Date> nextAttemptCaptor;

    private SimpleMeterRegistry registry;
    private ReceptionMessageWorker worker;

    @BeforeAll
    static void metadata() {
        init(NailChannelMessage.class, "receptionWorkerMessageTest");
    }

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        ReceptionMetrics metrics = new ReceptionMetrics(registry);
        ReceptionProperties properties = new ReceptionProperties();
        worker = new ReceptionMessageWorker(messageMapper, processingService, adapterRouter, properties,
            directLockExecutor(), new ReceptionTenantLimiter(properties, metrics), metrics, Runnable::run,
            permissiveGuards());
    }

    @AfterEach
    void tearDown() {
        registry.clear();
    }

    @Test
    void earlierInboundDefersProcessingWithoutClaimingLease() {
        NailChannelMessage message = message();
        when(messageMapper.selectOne(any(), eq(false))).thenReturn(message);
        when(messageMapper.countEarlierUnprocessed(eq(TENANT), eq("MOCK"), eq("external-user-1"),
            any(Date.class), eq(10L))).thenReturn(1L);

        dispatchOrdered();

        verify(messageMapper, never()).claimForProcessing(any(), any(), any(), any(), any());
        verify(processingService, never()).prepare(any(), any(), any());
        assertEquals(1D, eventCount("out_of_order_deferred"));
    }

    @Test
    void lostClaimSkipsProcessingSoAnotherWorkerKeepsTheLease() {
        when(messageMapper.selectOne(any(), eq(false))).thenReturn(message());
        when(messageMapper.countEarlierUnprocessed(any(), any(), any(), any(Date.class), any())).thenReturn(0L);
        when(messageMapper.claimForProcessing(eq(TENANT), eq(10L), anyString(), any(Date.class),
            any(Date.class))).thenReturn(0);

        dispatchOrdered();

        verify(processingService, never()).prepare(any(), any(), any());
        assertEquals(1D, eventCount("claim_missed"));
    }

    @Test
    void successfulSendCompletesWithChannelExternalMessageId() {
        NailChannelMessage message = message();
        PreparedDelivery delivery = delivery(false);
        when(messageMapper.selectOne(any(), eq(false))).thenReturn(message);
        when(messageMapper.countEarlierUnprocessed(any(), any(), any(), any(Date.class), any())).thenReturn(0L);
        when(messageMapper.claimForProcessing(eq(TENANT), eq(10L), anyString(), any(Date.class),
            any(Date.class))).thenReturn(1);
        when(processingService.prepare(eq(TENANT), eq(10L), anyString())).thenReturn(delivery);
        when(adapterRouter.require("MOCK")).thenReturn(channelAdapter);
        when(channelAdapter.send(any(ChannelOutboundMessage.class))).thenReturn(SendResult.sent("channel-ext-1"));

        dispatchOrdered();

        verify(processingService).complete(eq(TENANT), eq(10L), anyString(), eq(delivery), eq("channel-ext-1"));
        verify(processingService, never()).fail(any(), any(), any(), any(), any());
        assertEquals(1D, eventCount("message_processed"));
    }

    @Test
    void suppressedDeliveryNeverReachesChannelDuringHandoff() {
        PreparedDelivery suppressed = PreparedDelivery.suppressed(TENANT, 40L);
        when(messageMapper.selectOne(any(), eq(false))).thenReturn(message());
        when(messageMapper.countEarlierUnprocessed(any(), any(), any(), any(Date.class), any())).thenReturn(0L);
        when(messageMapper.claimForProcessing(eq(TENANT), eq(10L), anyString(), any(Date.class),
            any(Date.class))).thenReturn(1);
        when(processingService.prepare(eq(TENANT), eq(10L), anyString())).thenReturn(suppressed);

        dispatchOrdered();

        verify(processingService).completeSuppressed(eq(TENANT), eq(10L), anyString());
        verify(adapterRouter, never()).require(any());
        assertEquals(1D, eventCount("manual_suppressed"));
    }

    @Test
    void sendFailureRedactsSecretsAndSchedulesRetryBeforeAttemptsExhausted() {
        when(messageMapper.selectOne(any(), eq(false))).thenReturn(message());
        when(messageMapper.countEarlierUnprocessed(any(), any(), any(), any(Date.class), any())).thenReturn(0L);
        when(messageMapper.claimForProcessing(eq(TENANT), eq(10L), anyString(), any(Date.class),
            any(Date.class))).thenReturn(1);
        when(processingService.prepare(eq(TENANT), eq(10L), anyString()))
            .thenThrow(new RuntimeException("model api key=sk-abc123 endpoint http://provider.example.com/v1"));

        dispatchOrdered();

        verify(processingService).fail(eq(TENANT), eq(10L), anyString(), reasonCaptor.capture(),
            nextAttemptCaptor.capture());
        assertTrue(reasonCaptor.getValue().contains("[REDACTED]"));
        assertTrue(reasonCaptor.getValue().contains("[URL_REDACTED]"));
        assertNotNull(nextAttemptCaptor.getValue());
        assertEquals(1D, eventCount("message_failed"));
    }

    @Test
    void exhaustedAttemptsExitWithoutNextAttemptAsDeadLetter() {
        NailChannelMessage message = message();
        message.setAttemptCount(3);
        message.setMaxAttempts(3);
        when(messageMapper.selectOne(any(), eq(false))).thenReturn(message);
        when(messageMapper.countEarlierUnprocessed(any(), any(), any(), any(Date.class), any())).thenReturn(0L);
        when(messageMapper.claimForProcessing(eq(TENANT), eq(10L), anyString(), any(Date.class),
            any(Date.class))).thenReturn(1);
        when(processingService.prepare(eq(TENANT), eq(10L), anyString()))
            .thenThrow(new IllegalStateException("channel send failed"));

        dispatchOrdered();

        verify(processingService).fail(eq(TENANT), eq(10L), anyString(), reasonCaptor.capture(),
            nextAttemptCaptor.capture());
        assertNull(nextAttemptCaptor.getValue());
        assertEquals(1D, eventCount("message_dead_lettered"));
    }

    @Test
    void outboundGuardRejectionDeadLettersWithoutAttemptingSend() {
        OutboundSendGuard rejectingGuard = (tenantId, channelCode, externalUserId, now) ->
            "wecom-session-window-expired";
        ReceptionProperties properties = new ReceptionProperties();
        ReceptionMetrics guardMetrics = new ReceptionMetrics(registry);
        worker = new ReceptionMessageWorker(messageMapper, processingService, adapterRouter, properties,
            directLockExecutor(), new ReceptionTenantLimiter(properties, guardMetrics), guardMetrics,
            Runnable::run, List.of(rejectingGuard));
        when(messageMapper.selectOne(any(), eq(false))).thenReturn(message());
        when(messageMapper.countEarlierUnprocessed(any(), any(), any(), any(Date.class), any())).thenReturn(0L);
        when(messageMapper.claimForProcessing(eq(TENANT), eq(10L), anyString(), any(Date.class),
            any(Date.class))).thenReturn(1);
        when(processingService.prepare(eq(TENANT), eq(10L), anyString())).thenReturn(delivery(false));

        dispatchOrdered();

        verify(processingService).fail(eq(TENANT), eq(10L), anyString(), reasonCaptor.capture(),
            nextAttemptCaptor.capture());
        verify(adapterRouter, never()).require(any());
        assertEquals("wecom-session-window-expired", reasonCaptor.getValue());
        assertNull(nextAttemptCaptor.getValue());
        assertEquals(1D, eventCount("outbound_guard_rejected"));
    }

    private static List<OutboundSendGuard> permissiveGuards() {
        return List.of((tenantId, channelCode, externalUserId, now) -> null);
    }

    private void dispatchOrdered() {
        try (MockedStatic<TenantHelper> tenantHelper = mockStatic(TenantHelper.class)) {
            tenantHelper.when(() -> TenantHelper.dynamic(anyString(), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });
            worker.dispatch(TENANT, 10L);
        }
    }

    private double eventCount(String event) {
        return registry.get("nail.reception.events").tags("event", event, "tenant", TENANT).counter().count();
    }

    private PreparedDelivery delivery(boolean alreadySent) {
        return new PreparedDelivery(60L, TENANT, "MOCK", "external-user-1", "TEXT", "好的，明天 10:00 有空档。",
            "reply-idem-key", 40L, alreadySent, alreadySent ? "channel-ext-1" : "", false);
    }

    private static NailChannelMessage message() {
        NailChannelMessage message = new NailChannelMessage();
        message.setId(10L);
        message.setTenantId(TENANT);
        message.setChannelCode("MOCK");
        message.setExternalMessageId("external-message-1");
        message.setExternalUserId("external-user-1");
        message.setDirection("INBOUND");
        message.setMessageType("TEXT");
        message.setContent("明天有空吗");
        message.setReceivedTime(new Date());
        message.setProcessedStatus("PROCESSING");
        message.setAttemptCount(1);
        message.setMaxAttempts(3);
        return message;
    }

    private static ReceptionConversationLockExecutor directLockExecutor() {
        return new ReceptionConversationLockExecutor(null, new ReceptionProperties()) {
            @Override
            public <T> T execute(String lockKey, Supplier<T> action) {
                return action.get();
            }
        };
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
