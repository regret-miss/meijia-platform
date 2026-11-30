package org.ruoyi.nail.trade.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.dto.ConsumerOrderDetail;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.consumer.service.ConsumerOrderPromiseService;
import org.ruoyi.nail.fulfillment.domain.NailShipment;
import org.ruoyi.nail.fulfillment.service.FulfillmentService;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.service.OrderService;
import org.ruoyi.nail.trade.service.QuoteService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Consumer order endpoints; the principal always wins over any client-supplied identity. */
@SaIgnore
@RestController
@RequestMapping("/open/nail")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerTradeController {

    private final QuoteService quotes;
    private final OrderService orders;
    private final FulfillmentService fulfillment;
    private final ConsumerOrderPromiseService promises;

    @PostMapping("/quotes")
    public R<QuoteService.QuoteView> quote(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody QuoteRequestBody body) {
        return R.ok(quotes.create(principal.tenantId(), principal.consumerId(),
            new QuoteService.QuoteRequest(body.items())));
    }

    @PostMapping("/orders")
    public R<OrderService.CreatedOrder> create(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId,
        @Valid @RequestBody CreateOrderBody body) {
        return R.ok(orders.create(principal.tenantId(), principal.consumerId(),
            new OrderService.CreateRequest(body.quoteId(), body.designVersionId(), body.handProfileVersionId(),
                body.addressId()), requestId));
    }

    @GetMapping("/orders")
    public R<List<OrderService.OrderView>> list(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestParam(defaultValue = "20") int limit) {
        return R.ok(orders.listByConsumer(principal.tenantId(), principal.consumerId(), limit)
            .stream().map(order -> new OrderService.OrderView(order, null)).toList());
    }

    /** 订单详情：在既有 order/items 之上，顶层下发承诺发货时间与买家可读的覆盖原因。 */
    @GetMapping("/orders/{orderId}")
    public R<ConsumerOrderDetail> detail(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long orderId) {
        NailOrder owned = orders.requireOwned(principal.tenantId(), principal.consumerId(), orderId);
        return R.ok(ConsumerOrderDetail.of(orders.view(principal.tenantId(), orderId),
            promises.uncoveredReason(owned)));
    }

    @PostMapping("/orders/{orderId}/cancel")
    public R<Map<String, Object>> cancel(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId,
        @PathVariable long orderId, @Valid @RequestBody(required = false) CancelBody body) {
        var order = orders.cancel(principal.tenantId(), principal.consumerId(), orderId, requestId,
            body == null ? null : body.reason());
        return R.ok(Map.of("orderId", order.getId(), "orderStatus", order.getOrderStatus()));
    }

    @PostMapping("/orders/{orderId}/confirm-receive")
    public R<NailShipment> confirmReceive(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestHeader("X-Request-Id") String requestId,
        @PathVariable long orderId) {
        orders.requireOwned(principal.tenantId(), principal.consumerId(), orderId);
        return R.ok(fulfillment.confirmReceive(principal.tenantId(), orderId, requestId));
    }

    @GetMapping("/orders/{orderId}/timeline")
    public R<List<org.ruoyi.nail.trade.domain.NailOrderTransition>> timeline(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long orderId) {
        orders.requireOwned(principal.tenantId(), principal.consumerId(), orderId);
        return R.ok(orders.timeline(principal.tenantId(), orderId));
    }

    /**
     * 物流轨迹。订单发货前返回 null（空态），不作为错误；返回体只含承运商、运单号与节点，
     * 不含操作人、发货幂等号与事件哈希。
     */
    @GetMapping("/orders/{orderId}/shipment")
    public R<FulfillmentService.ConsumerShipmentView> shipment(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long orderId) {
        orders.requireOwned(principal.tenantId(), principal.consumerId(), orderId);
        return R.ok(fulfillment.consumerShipment(principal.tenantId(), orderId));
    }

    /**
     * 制作进度。美甲师开始制作前返回 null（空态）；返回当前轮次与质检结果，
     * 不含美甲师、派单、操作人 ID 与进度图片对象键。
     */
    @GetMapping("/orders/{orderId}/production")
    public R<FulfillmentService.ConsumerProductionView> production(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long orderId) {
        orders.requireOwned(principal.tenantId(), principal.consumerId(), orderId);
        return R.ok(fulfillment.consumerProduction(principal.tenantId(), orderId));
    }

    public record QuoteRequestBody(@NotNull List<QuoteService.QuoteLine> items) {}
    public record CreateOrderBody(@NotNull Long quoteId, @NotNull Long designVersionId,
        @NotNull Long handProfileVersionId, @NotNull Long addressId) {}
    public record CancelBody(String reason) {}
}
