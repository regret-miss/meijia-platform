package org.ruoyi.nail.consumer.dto;

import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.domain.NailOrderItem;
import org.ruoyi.nail.trade.service.OrderService;

import java.util.Date;
import java.util.List;

/**
 * 消费者订单详情的对外投影：{@code order}/{@code items} 保持原样，另把买家该看到的
 * "承诺发货时间"与"覆盖原因"提到顶层——前端展示文案时不必自己把审计 operation 码翻成文案。
 * 内嵌的 {@code order} 仍会序列化订单内部来源码 {@code promisedShipSource}（SLA/MANUAL）：
 * 该粗粒度来源码为兼容管理端 {@code ruoyi-admin-web} 的既有字段依赖而保留，买家侧应以上述
 * 顶层字段为准。
 * 时间字段与响应中既有时间字段同为 {@link Date}，序列化格式由全局 Jackson 配置决定。
 */
public record ConsumerOrderDetail(NailOrder order, List<NailOrderItem> items, Date promisedShipTime,
    String uncoveredReason) {

    public static ConsumerOrderDetail of(OrderService.OrderView view, String uncoveredReason) {
        return new ConsumerOrderDetail(view.order(), view.items(), view.order().getPromisedShipTime(),
            uncoveredReason);
    }
}