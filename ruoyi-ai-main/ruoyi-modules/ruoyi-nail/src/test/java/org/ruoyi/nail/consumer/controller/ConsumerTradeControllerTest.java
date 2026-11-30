package org.ruoyi.nail.consumer.controller;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.consumer.service.ConsumerOrderPromiseService;
import org.ruoyi.nail.fulfillment.service.FulfillmentService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.exception.NailExceptionHandler;
import org.ruoyi.nail.trade.controller.ConsumerTradeController;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.domain.NailOrderItem;
import org.ruoyi.nail.trade.service.OrderService;
import org.ruoyi.nail.trade.service.QuoteService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/** 消费者订单详情的两个新增字段：承诺发货时间与买家可读的覆盖原因。 */
@Tag("dev")
class ConsumerTradeControllerTest {

    private final QuoteService quotes = mock(QuoteService.class);
    private final OrderService orders = mock(OrderService.class);
    private final FulfillmentService fulfillment = mock(FulfillmentService.class);
    private final ConsumerOrderPromiseService promises = mock(ConsumerOrderPromiseService.class);
    private final ConsumerPrincipal principal = new ConsumerPrincipal(7L, "tenant-a", "h5");

    private MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(new ConsumerTradeController(quotes, orders, fulfillment, promises))
            .setControllerAdvice(new NailExceptionHandler(), new ConsumerResponseAdvice()).build();
    }

    /**
     * 顶层 promisedShipTime 与响应里既有的时间字段（order.createTime/order.promisedShipTime）
     * 同为 Date，经同一转换器序列化出同一个值；uncoveredReason 为买家文案。
     */
    @Test
    void detailCarriesThePromiseAndTheBuyerReadableReason() throws Exception {
        Date snapshot = new Date(1_700_000_000_000L);
        NailOrder order = order(snapshot);
        order.setCreateTime(snapshot);
        when(orders.requireOwned("tenant-a", 7L, 12L)).thenReturn(order);
        when(orders.view("tenant-a", 12L)).thenReturn(new OrderService.OrderView(order, List.of(item())));
        when(promises.uncoveredReason(order)).thenReturn("商家已调整发货时间：客户要求延后一周");

        String body = mvc().perform(get("/open/nail/orders/12")
                .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal)
                .requestAttr(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE, "trade-http-000001"))
            .andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.requestId").value("trade-http-000001"))
            .andExpect(jsonPath("$.data.uncoveredReason").value("商家已调整发货时间：客户要求延后一周"))
            .andExpect(jsonPath("$.data.items[0].name").value("经典款"))
            .andReturn().getResponse().getContentAsString();

        Object promised = JsonPath.read(body, "$.data.promisedShipTime");
        assertNotNull(promised);
        assertEquals(JsonPath.read(body, "$.data.order.promisedShipTime"), promised);
        assertEquals(JsonPath.read(body, "$.data.order.createTime"), promised);
        verify(orders).requireOwned("tenant-a", 7L, 12L);
        verify(orders).view("tenant-a", 12L);
    }

    /** 无承诺日（未支付/无生效承诺）是空态：promisedShipTime 为 null，原因给出"未承诺"说明。 */
    @Test
    void anOrderWithoutAPromiseSerializesTheEmptyState() throws Exception {
        NailOrder order = order(null);
        when(orders.requireOwned("tenant-a", 7L, 12L)).thenReturn(order);
        when(orders.view("tenant-a", 12L)).thenReturn(new OrderService.OrderView(order, List.of()));
        when(promises.uncoveredReason(order)).thenReturn("商家暂未承诺发货时间，发货时间以商家通知为准");

        String body = mvc().perform(get("/open/nail/orders/12")
                .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal)
                .requestAttr(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE, "trade-http-000002"))
            .andExpect(jsonPath("$.code").value(200))
            .andReturn().getResponse().getContentAsString();

        assertNull(JsonPath.read(body, "$.data.promisedShipTime"));
        assertEquals("商家暂未承诺发货时间，发货时间以商家通知为准",
            JsonPath.read(body, "$.data.uncoveredReason"));
    }

    /** 归属校验只认会话主体：请求参数里的 tenantId/consumerId 不参与，也不读任何订单内容。 */
    @Test
    void ownershipAndReadsUseTheSessionPrincipalOnly() throws Exception {
        when(orders.requireOwned("tenant-a", 7L, 12L))
            .thenThrow(new NailBusinessException(NailErrorCode.TRADE_ORDER_NOT_FOUND));

        mvc().perform(get("/open/nail/orders/12")
                .param("tenantId", "tenant-b").param("consumerId", "99")
                .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal)
                .requestAttr(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE, "trade-http-000003"))
            .andExpect(jsonPath("$.code").value(404))
            .andExpect(jsonPath("$.data.errorCode").value("NAIL_TRADE_ORDER_NOT_FOUND"));

        verify(orders).requireOwned("tenant-a", 7L, 12L);
        verify(orders, never()).view(anyString(), anyLong());
        verifyNoInteractions(promises);
    }

    /** 列表保持既有结构（本次只加详情字段），且不为列表逐单读覆盖审计。 */
    @Test
    void theListKeepsItsExistingShape() throws Exception {
        when(orders.listByConsumer("tenant-a", 7L, 20)).thenReturn(List.of(order(new Date(1_700_000_000_000L))));

        String body = mvc().perform(get("/open/nail/orders")
                .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal))
            .andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.data[0].order.orderNo").value("NO12"))
            .andReturn().getResponse().getContentAsString();

        assertFalse(body.contains("uncoveredReason"));
        assertNull(JsonPath.read(body, "$.data[0].items"));
        verifyNoInteractions(promises);
    }

    private NailOrder order(Date promisedShipTime) {
        NailOrder order = new NailOrder();
        order.setId(12L);
        order.setTenantId("tenant-a");
        order.setConsumerId(7L);
        order.setOrderNo("NO12");
        order.setOrderStatus("CONFIRMED");
        order.setPromisedShipTime(promisedShipTime);
        order.setPromisedShipSource(promisedShipTime == null ? null : "SLA");
        return order;
    }

    private NailOrderItem item() {
        NailOrderItem item = new NailOrderItem();
        item.setName("经典款");
        item.setQuantity(1);
        return item;
    }
}