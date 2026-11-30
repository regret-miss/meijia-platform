package org.ruoyi.nail.reception;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.artisan.domain.NailArtisan;
import org.ruoyi.nail.artisan.mapper.NailArtisanMapper;
import org.ruoyi.nail.booking.domain.NailScheduleSlot;
import org.ruoyi.nail.booking.mapper.NailScheduleSlotMapper;
import org.ruoyi.nail.catalog.domain.NailProduct;
import org.ruoyi.nail.catalog.domain.NailProductSku;
import org.ruoyi.nail.catalog.mapper.NailProductMapper;
import org.ruoyi.nail.catalog.mapper.NailProductSkuMapper;
import org.ruoyi.nail.catalog.mapper.NailServiceMapper;
import org.ruoyi.nail.catalog.mapper.NailServiceVariantMapper;
import org.ruoyi.nail.customer.domain.NailChannelUser;
import org.ruoyi.nail.customer.mapper.NailChannelUserMapper;
import org.ruoyi.nail.fulfillment.service.FulfillmentService;
import org.ruoyi.nail.handprofile.HandProfileMapper;
import org.ruoyi.nail.handprofile.HandProfileRows;
import org.ruoyi.nail.handprofile.HandProfileTypes;
import org.ruoyi.nail.reception.ai.ConversationContextLoader;
import org.ruoyi.nail.reception.ai.ConversationSummarizer;
import org.ruoyi.nail.reception.ai.ReceptionAnswerGenerator;
import org.ruoyi.nail.reception.ai.ReceptionContextAssembler;
import org.ruoyi.nail.reception.ai.ReceptionIntentClassifier;
import org.ruoyi.nail.reception.ai.ReceptionOutputValidator;
import org.ruoyi.nail.reception.channel.ChannelOutboundMessage;
import org.ruoyi.nail.reception.channel.SendResult;
import org.ruoyi.nail.reception.channel.wechatmp.WechatMpChannelAdapter;
import org.ruoyi.nail.reception.channel.wecom.WecomHttp;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.domain.NailChannelMessage;
import org.ruoyi.nail.reception.domain.NailConversation;
import org.ruoyi.nail.reception.mapper.NailChannelMessageMapper;
import org.ruoyi.nail.reception.mapper.NailConversationMapper;
import org.ruoyi.nail.reception.mapper.NailKnowledgeEntryMapper;
import org.ruoyi.nail.reception.observability.ReceptionMetrics;
import org.ruoyi.nail.reception.observability.ReceptionTraceRecorder;
import org.ruoyi.nail.reception.policy.ReceptionPolicyEngine;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.ruoyi.nail.reception.rag.TenantKnowledgeRetriever;
import org.ruoyi.nail.reception.rag.TenantVectorSearch;
import org.ruoyi.nail.reception.runtime.ReceptionRunContext;
import org.ruoyi.nail.reception.service.AppointmentFlowOrchestrator;
import org.ruoyi.nail.reception.service.HandoffTaskService;
import org.ruoyi.nail.reception.service.ReceptionAgentExecutor;
import org.ruoyi.nail.reception.service.ReceptionDecision;
import org.ruoyi.nail.reception.service.ReceptionIntentRouter;
import org.ruoyi.nail.reception.service.ReceptionTenantModeService;
import org.ruoyi.nail.reception.tool.HandProfileQueryTool;
import org.ruoyi.nail.reception.tool.OrderQueryTool;
import org.ruoyi.nail.reception.tool.PriceQueryTool;
import org.ruoyi.nail.reception.tool.ReceptionAgentFactory;
import org.ruoyi.nail.reception.tool.ReceptionToolAdapter;
import org.ruoyi.nail.reception.tool.ReceptionToolRegistry;
import org.ruoyi.nail.reception.tool.ReceptionToolRequest;
import org.ruoyi.nail.reception.tool.ReceptionToolResult;
import org.ruoyi.nail.reception.tool.ReceptionTenantContext;
import org.ruoyi.nail.reception.tool.ScheduleQueryTool;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.service.OrderService;

import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 针对智能客服全链路 8 个代码级 Bug 修复的回归单测。
 */
@Tag("dev")
class ReceptionAuditFixesTest {

    @Test
    void bug1_agentToolHandoffRecordsContextWithoutOrphanTaskAndSwitchesToHandoffDecision() {
        ReceptionToolRegistry registry = mock(ReceptionToolRegistry.class);
        HandoffTaskService handoffTaskService = mock(HandoffTaskService.class);
        ReceptionPolicyEngine policyEngine = mock(ReceptionPolicyEngine.class);
        ReceptionToolAdapter adapter = new ReceptionToolAdapter(registry, handoffTaskService, policyEngine);

        ReceptionTenantContext.set("t1", 88L);
        try {
            String msg = adapter.createHandoffTask("需要店员确认特殊定制");
            assertTrue(msg.contains("人工"));
            assertEquals("需要店员确认特殊定制", ReceptionTenantContext.handoffReason());
            // 在完整会话上下文中不直接创建 conversationId=null 的孤儿工单
            verify(handoffTaskService, never()).createSimpleHandoff(anyString(), anyString(), anyString());
        } finally {
            ReceptionTenantContext.clear();
        }

        // ReceptionAgentExecutor 收到 handoffRequested=true 时必须返回 handoff=true 决策
        ReceptionAgentFactory factory = mock(ReceptionAgentFactory.class);
        ConversationContextLoader loader = mock(ConversationContextLoader.class);
        ConversationSummarizer summarizer = mock(ConversationSummarizer.class);
        ReceptionContextAssembler assembler = mock(ReceptionContextAssembler.class);
        ReceptionOutputValidator validator = new ReceptionOutputValidator(new ReceptionProperties());
        ReceptionMetrics metrics = mock(ReceptionMetrics.class);
        ReceptionTraceRecorder trace = mock(ReceptionTraceRecorder.class);
        ExecutorService exec = Executors.newSingleThreadExecutor();
        try {
            when(loader.loadRecentTurns("t1", 88L, 1001L)).thenReturn(List.of());
            when(factory.chatWithOutcome(anyString(), anyString(), anyString(), anyLong()))
                .thenReturn(new ReceptionAgentFactory.AgentChatOutcome(
                    "已为您转接人工店员处理。", true, "需要店员确认特殊定制", List.of()));
            ReceptionAgentExecutor executor = new ReceptionAgentExecutor(
                factory, loader, summarizer, assembler, validator, metrics, new ReceptionProperties(), exec, trace);
            ReceptionRunContext runContext = new ReceptionRunContext("t1", "req-1", 3, 3, Duration.ofSeconds(10));
            runContext.bindInboundMessageId(1001L);

            ReceptionDecision decision = executor.execute("t1", "帮我找人工", 88L, runContext);
            assertTrue(decision.handoff());
            assertEquals("AGENT_INITIATED", decision.handoffTrigger());
            assertEquals("需要店员确认特殊定制", decision.handoffReason());
        } finally {
            exec.shutdownNow();
        }
    }

    @Test
    void bug2_contextLoaderExcludesCurrentInboundMessageId() {
        NailChannelMessageMapper mapper = mock(NailChannelMessageMapper.class);
        NailChannelMessage current = new NailChannelMessage();
        current.setId(999L);
        current.setDirection("INBOUND");
        current.setContent("这单什么时候发货");
        current.setCreateTime(new Date());

        NailChannelMessage prevReply = new NailChannelMessage();
        prevReply.setId(998L);
        prevReply.setDirection("OUTBOUND");
        prevReply.setContent("您好，请问有什么可以帮您？");
        prevReply.setCreateTime(new Date());

        when(mapper.selectRecentByConversation(anyString(), anyLong(), anyInt()))
            .thenReturn(List.of(current, prevReply));

        ConversationContextLoader loader = new ConversationContextLoader(mapper, new ReceptionProperties());
        List<ConversationContextLoader.ConversationTurn> turns = loader.loadRecentTurns("t1", 10L, 999L);
        assertEquals(1, turns.size());
        assertEquals("assistant", turns.get(0).role());
    }

    @Test
    void bug3_routerContinuesActiveAppointmentSessionAndRoutesDirectBookingIntent() {
        ReceptionToolRegistry registry = mock(ReceptionToolRegistry.class);
        ReceptionAnswerGenerator answerGenerator = mock(ReceptionAnswerGenerator.class);
        ReceptionOutputValidator validator = mock(ReceptionOutputValidator.class);
        ReceptionIntentClassifier classifier = mock(ReceptionIntentClassifier.class);
        ReceptionMetrics metrics = mock(ReceptionMetrics.class);
        ReceptionAgentExecutor agentExecutor = mock(ReceptionAgentExecutor.class);
        AppointmentFlowOrchestrator orchestrator = mock(AppointmentFlowOrchestrator.class);
        ReceptionTenantModeService modeService = mock(ReceptionTenantModeService.class);
        ReceptionTraceRecorder trace = mock(ReceptionTraceRecorder.class);

        ReceptionIntentRouter router = new ReceptionIntentRouter(registry, answerGenerator, validator,
            classifier, metrics, agentExecutor, new ReceptionProperties(), orchestrator, modeService, trace);

        // 场景 A：多轮预约续接（第二轮用户只回复"法式"）
        when(orchestrator.hasActiveSession("t1", 42L)).thenReturn(true);
        when(orchestrator.continueWithText("t1", 42L, "法式", null, null))
            .thenReturn(AppointmentFlowOrchestrator.StepResult.askTime("好的，请问您想约哪天？"));

        ReceptionDecision continued = router.decide("t1", "法式", 42L);
        assertEquals("APPOINTMENT_ASK", continued.intent());
        assertFalse(continued.handoff());

        // 场景 B：首轮直接说"我想预约"不被 SCHEDULE 关键词截胡
        when(orchestrator.hasActiveSession("t1", 43L)).thenReturn(false);
        when(orchestrator.continueWithText("t1", 43L, "我想预约", null, null))
            .thenReturn(AppointmentFlowOrchestrator.StepResult.askService("请问您想做哪一款美甲呢？"));

        ReceptionDecision direct = router.decide("t1", "我想预约", 43L);
        assertEquals("APPOINTMENT_ASK", direct.intent());
    }

    @Test
    void bug4_validatorAcceptsNormalizedYuanPriceAndPriceToolQueriesNailProducts() {
        ReceptionOutputValidator validator = new ReceptionOutputValidator(new ReceptionProperties());
        List<KnowledgeEvidence> ev = List.of(
            new KnowledgeEvidence(1L, 1, "湘绣穿戴甲", "湘绣联名款售价 199元", "FAQ", 0.9D));
        assertTrue(validator.validate("这款湘绣穿戴甲价格是 ¥199 哦！", ev).accepted());
        assertFalse(validator.validate("这款湘绣穿戴甲价格是 ¥888 哦！", ev).accepted());

        NailServiceMapper serviceMapper = mock(NailServiceMapper.class);
        NailServiceVariantMapper variantMapper = mock(NailServiceVariantMapper.class);
        NailProductMapper productMapper = mock(NailProductMapper.class);
        NailProductSkuMapper skuMapper = mock(NailProductSkuMapper.class);

        when(serviceMapper.selectList(any())).thenReturn(List.of());
        NailProduct product = new NailProduct();
        product.setId(1L);
        product.setName("湘绣蝶恋穿戴甲");
        when(productMapper.selectList(any())).thenReturn(List.of(product));

        NailProductSku sku = new NailProductSku();
        sku.setId(11L);
        sku.setProductId(1L);
        sku.setName("中杏仁甲");
        sku.setPriceCent(19900);
        when(skuMapper.selectList(any())).thenReturn(List.of(sku));

        PriceQueryTool tool = new PriceQueryTool(serviceMapper, variantMapper, productMapper, skuMapper);
        ReceptionToolResult res = tool.execute(new ReceptionToolRequest("t1", "穿戴甲多少钱"));
        assertFalse(res.empty());
        assertTrue(res.content().contains("湘绣蝶恋穿戴甲"));
        assertTrue(res.content().contains("¥199"));
    }

    @Test
    void bug6_storeInfoRetrieverFallsBackToConfiguredAddressAndHours() {
        NailKnowledgeEntryMapper entryMapper = mock(NailKnowledgeEntryMapper.class);
        TenantVectorSearch vectorSearch = mock(TenantVectorSearch.class);
        ReceptionProperties props = new ReceptionProperties();
        props.setStoreAddress("长沙市天心区五一广场 LUMI 非遗美甲馆");
        props.setBusinessHours("每日 10:00 - 22:00");
        when(entryMapper.selectList(any())).thenReturn(List.of());

        TenantKnowledgeRetriever retriever = new TenantKnowledgeRetriever(entryMapper, vectorSearch, props, null, null);
        List<KnowledgeEvidence> addr = retriever.retrieveByEntryType("t1", "ADDRESS");
        List<KnowledgeEvidence> hours = retriever.retrieveByEntryType("t1", "BUSINESS_HOURS");
        assertEquals(1, addr.size());
        assertTrue(addr.get(0).content().contains("五一广场"));
        assertEquals(1, hours.size());
        assertTrue(hours.get(0).content().contains("10:00"));
    }

    @Test
    void bug7_orderQueryToolMatchesShortOrderIdAndMasksExternalChannelTracking() {
        OrderService orderService = mock(OrderService.class);
        FulfillmentService fulfillmentService = mock(FulfillmentService.class);
        NailConversationMapper convMapper = mock(NailConversationMapper.class);
        org.ruoyi.nail.customer.mapper.NailChannelUserMapper userMapper =
            mock(org.ruoyi.nail.customer.mapper.NailChannelUserMapper.class);

        NailOrder order = new NailOrder();
        order.setId(12L);
        order.setOrderNo("NO12");
        order.setOrderStatus("SHIPPED");
        order.setTotalAmount(29900L);
        when(orderService.requireTenant("t1", 12L)).thenReturn(order);
        when(fulfillmentService.consumerShipment("t1", 12L))
            .thenReturn(new FulfillmentService.ConsumerShipmentView(
                "SF", "SF1234567890123", "IN_TRANSIT", null, null, null, List.of()));

        OrderQueryTool tool = new OrderQueryTool(orderService, fulfillmentService, convMapper, userMapper);
        ReceptionToolResult res = tool.execute(new ReceptionToolRequest("t1", "帮我查一下订单 NO12"));
        assertTrue(res.content().contains("NO12"));
        assertTrue(res.content().contains("SF****0123"));
        assertFalse(res.content().contains("SF1234567890123"));
        assertFalse(res.content().contains("299"));
    }

    @Test
    void bug8_scheduleShowsArtisanNameAndWechatMpFailsWithoutAppSecret() {
        NailScheduleSlotMapper slotMapper = mock(NailScheduleSlotMapper.class);
        NailArtisanMapper artisanMapper = mock(NailArtisanMapper.class);
        NailScheduleSlot slot = new NailScheduleSlot();
        slot.setTechnicianId(101L);
        slot.setStartTime(new Date(System.currentTimeMillis() + 3_600_000L));
        when(slotMapper.selectList(any())).thenReturn(List.of(slot));

        NailArtisan artisan = new NailArtisan();
        artisan.setId(101L);
        artisan.setDisplayName("林老师");
        when(artisanMapper.find("t1", 101L)).thenReturn(artisan);

        ScheduleQueryTool scheduleTool = new ScheduleQueryTool(slotMapper, artisanMapper);
        ReceptionToolResult scheduleRes = scheduleTool.execute(new ReceptionToolRequest("t1", ""));
        assertTrue(scheduleRes.content().contains("林老师"));
        assertFalse(scheduleRes.content().contains("101"));

        ReceptionProperties props = new ReceptionProperties();
        props.setWechatMpEnabled(true);
        ReceptionProperties.WechatMpRoute route = new ReceptionProperties.WechatMpRoute();
        route.setTenantId("t1");
        route.setAppId("wx123");
        route.setAppSecret("");
        props.setWechatMpRoutes(Map.of("default", route));

        WechatMpChannelAdapter mpAdapter = new WechatMpChannelAdapter(props, mock(WecomHttp.class));
        SendResult sendRes = mpAdapter.send(new ChannelOutboundMessage(1L, "t1", "openid-1", "TEXT", "hi", "req-1"));
        assertFalse(sendRes.success());
    }

    @Test
    void upgrade_handProfileToolReturnsMeasuredSizesAndRichCard() {
        HandProfileMapper handMapper = mock(HandProfileMapper.class);
        NailConversationMapper convMapper = mock(NailConversationMapper.class);
        NailChannelUserMapper userMapper = mock(NailChannelUserMapper.class);

        NailConversation conv = new NailConversation();
        conv.setId(77L);
        conv.setChannelUserId(501L);
        when(convMapper.selectOne(any(), org.mockito.ArgumentMatchers.eq(false))).thenReturn(conv);

        NailChannelUser chUser = new NailChannelUser();
        chUser.setId(501L);
        chUser.setExternalUserId("consumer:888");
        when(userMapper.selectOne(any(), org.mockito.ArgumentMatchers.eq(false))).thenReturn(chUser);

        HandProfileRows.Profile profile = new HandProfileRows.Profile();
        profile.setId(9001L);
        profile.setStatus("CONFIRMED");
        profile.setMeasurementId(3001L);
        when(handMapper.current("t1", 888L)).thenReturn(profile);
        when(handMapper.sizes(3001L)).thenReturn(List.of(
            new HandProfileTypes.Size(HandProfileTypes.Finger.LEFT_THUMB, new java.math.BigDecimal("16.0"), new java.math.BigDecimal("18.0")),
            new HandProfileTypes.Size(HandProfileTypes.Finger.LEFT_INDEX, new java.math.BigDecimal("12.0"), new java.math.BigDecimal("15.0")),
            new HandProfileTypes.Size(HandProfileTypes.Finger.LEFT_MIDDLE, new java.math.BigDecimal("13.0"), new java.math.BigDecimal("16.0")),
            new HandProfileTypes.Size(HandProfileTypes.Finger.LEFT_RING, new java.math.BigDecimal("12.0"), new java.math.BigDecimal("15.0")),
            new HandProfileTypes.Size(HandProfileTypes.Finger.LEFT_LITTLE, new java.math.BigDecimal("9.0"), new java.math.BigDecimal("12.0"))
        ));

        HandProfileQueryTool tool = new HandProfileQueryTool(handMapper, convMapper, userMapper);
        ReceptionToolResult res = tool.execute(new ReceptionToolRequest(
            "t1", "查看我的手部档案与推荐尺码", "HAND_PROFILE", 77L, null, null, null, "", ""));
        assertFalse(res.empty());
        assertTrue(res.content().contains("M 码"));
        assertTrue(res.content().contains("16/12/13/12/9"));
        assertEquals(1, res.evidence().size());
        assertEquals("CARD_HAND_PROFILE", res.evidence().get(0).entryType());
    }
}
