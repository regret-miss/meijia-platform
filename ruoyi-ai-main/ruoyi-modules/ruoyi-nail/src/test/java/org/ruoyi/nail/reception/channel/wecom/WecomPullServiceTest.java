package org.ruoyi.nail.reception.channel.wecom;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.organization.service.TenantFeatureService;
import org.ruoyi.nail.reception.channel.ChannelMessage;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.service.AcceptedInbound;
import org.ruoyi.nail.reception.service.ReceptionInboxPersistence;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class WecomPullServiceTest {

    private static final String ROUTE_KEY = "shop-main";

    @Mock
    private WecomCustomerServiceClient client;
    @Mock
    private WecomCursorStore cursorStore;
    @Mock
    private ReceptionInboxPersistence inboxPersistence;
    @Mock
    private org.ruoyi.nail.reception.service.ReceptionMessageDispatcher dispatcher;
    @Mock
    private TenantFeatureService featureService;

    private ReceptionProperties properties;
    private SimpleMeterRegistry registry;
    private WecomPullService pullService;

    @BeforeEach
    void setUp() {
        properties = new ReceptionProperties();
        properties.setWecomEnabled(true);
        ReceptionProperties.WecomRoute route = new ReceptionProperties.WecomRoute();
        route.setTenantId("tenant-a");
        route.setCorpId("wwcorp");
        route.setToken("t");
        route.setEncodingAesKey("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ");
        route.setKfSecret("s");
        properties.getWecomRoutes().put(ROUTE_KEY, route);
        registry = new SimpleMeterRegistry();
        pullService = new WecomPullService(properties, client, cursorStore, inboxPersistence, dispatcher,
            featureService, new ReceptionMetrics(registry));
    }

    @AfterEach
    void tearDown() {
        registry.clear();
    }

    @Test
    void cursorAdvancesOnlyAfterWholeBatchIsPersisted() {
        WecomCustomerServiceClient.KfMessage message =
            new WecomCustomerServiceClient.KfMessage("kf-msg-1", "wo-1", "明天有空吗", "TEXT", 1700000000L);
        when(cursorStore.get(ROUTE_KEY)).thenReturn("cursor-1");
        when(client.syncMessages(any(), anyString(), eq("cursor-1"))).thenReturn(new WecomCustomerServiceClient
            .SyncResult(List.of(message), "cursor-2", false));
        when(inboxPersistence.persistInbound(eq("tenant-a"), anyString(), any(ChannelMessage.class)))
            .thenReturn(new AcceptedInbound(900L, true));
        when(featureService.isEnabled("tenant-a", "nail.reception")).thenReturn(true);

        inTenantContext(() -> pullService.pull("tenant-a", ROUTE_KEY, "event-token"));

        verify(inboxPersistence).persistInbound(eq("tenant-a"), eq("WECOM"), any(ChannelMessage.class));
        verify(dispatcher).dispatch("tenant-a", 900L);
        verify(cursorStore).set(ROUTE_KEY, "cursor-2");
        assertTrue(registry.find("nail.reception.events").counters().isEmpty(),
            "拉取路径不伪造 worker 指标");
    }

    @Test
    void persistFailureKeepsCursorUnchangedForRePull() {
        when(cursorStore.get(ROUTE_KEY)).thenReturn("cursor-1");
        when(client.syncMessages(any(), anyString(), eq("cursor-1"))).thenReturn(new WecomCustomerServiceClient
            .SyncResult(List.of(new WecomCustomerServiceClient.KfMessage("kf-msg-1", "wo-1", "hi", "TEXT",
                1700000000L)), "cursor-2", false));
        when(inboxPersistence.persistInbound(anyString(), anyString(), any(ChannelMessage.class)))
            .thenThrow(new IllegalStateException("db down"));
        when(featureService.isEnabled("tenant-a", "nail.reception")).thenReturn(true);

        assertThrows(IllegalStateException.class,
            () -> inTenantContext(() -> pullService.pull("tenant-a", ROUTE_KEY, "event-token")));

        verify(cursorStore, never()).set(anyString(), anyString());
        verify(dispatcher, never()).dispatch(anyString(), any());
    }

    @Test
    void paginationFollowsHasMoreUntilDrained() {
        when(cursorStore.get(ROUTE_KEY)).thenReturn("cursor-1");
        when(client.syncMessages(any(), anyString(), eq("cursor-1"))).thenReturn(new WecomCustomerServiceClient
            .SyncResult(List.of(msg("kf-msg-1")), "cursor-2", true));
        when(client.syncMessages(any(), anyString(), eq("cursor-2"))).thenReturn(new WecomCustomerServiceClient
            .SyncResult(List.of(msg("kf-msg-2")), "cursor-3", false));
        when(inboxPersistence.persistInbound(anyString(), anyString(), any(ChannelMessage.class)))
            .thenReturn(new AcceptedInbound(1L, true));
        when(featureService.isEnabled("tenant-a", "nail.reception")).thenReturn(true);

        inTenantContext(() -> pullService.pull("tenant-a", ROUTE_KEY, "event-token"));

        verify(client, times(2)).syncMessages(any(), anyString(), anyString());
        verify(cursorStore).set(ROUTE_KEY, "cursor-3");
    }

    @Test
    void duplicateInboundIsSkippedWithoutDispatch() {
        when(cursorStore.get(ROUTE_KEY)).thenReturn("cursor-1");
        when(client.syncMessages(any(), anyString(), anyString())).thenReturn(new WecomCustomerServiceClient
            .SyncResult(List.of(msg("kf-msg-1")), "cursor-2", false));
        when(inboxPersistence.persistInbound(anyString(), anyString(), any(ChannelMessage.class)))
            .thenReturn(new AcceptedInbound(1L, false));
        when(featureService.isEnabled("tenant-a", "nail.reception")).thenReturn(true);

        inTenantContext(() -> pullService.pull("tenant-a", ROUTE_KEY, "event-token"));

        verify(dispatcher, never()).dispatch(anyString(), any());
    }

    @Test
    void dispatchRejectionIsToleratedBecauseRecoveryJobReplays() {
        when(cursorStore.get(ROUTE_KEY)).thenReturn("cursor-1");
        when(client.syncMessages(any(), anyString(), anyString())).thenReturn(new WecomCustomerServiceClient
            .SyncResult(List.of(msg("kf-msg-1")), "cursor-2", false));
        when(inboxPersistence.persistInbound(anyString(), anyString(), any(ChannelMessage.class)))
            .thenReturn(new AcceptedInbound(1L, true));
        when(featureService.isEnabled("tenant-a", "nail.reception")).thenReturn(true);
        org.mockito.Mockito.doThrow(new java.util.concurrent.RejectedExecutionException("full"))
            .when(dispatcher).dispatch(anyString(), any());

        inTenantContext(() -> pullService.pull("tenant-a", ROUTE_KEY, "event-token"));

        verify(cursorStore).set(ROUTE_KEY, "cursor-2");
    }

    private static WecomCustomerServiceClient.KfMessage msg(String id) {
        return new WecomCustomerServiceClient.KfMessage(id, "wo-1", "你好", "TEXT", 1700000000L);
    }

    private void inTenantContext(Runnable action) {
        try (MockedStatic<TenantHelper> tenantHelper = mockStatic(TenantHelper.class)) {
            tenantHelper.when(() -> TenantHelper.dynamic(anyString(), any(Supplier.class)))
                .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(1)).get());
            tenantHelper.when(() -> TenantHelper.dynamic(anyString(), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });
            action.run();
        }
    }
}
