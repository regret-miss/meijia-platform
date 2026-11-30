package org.ruoyi.nail.consumer.service;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.domain.NailOrderTransition;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.ruoyi.nail.trade.service.OrderService;

import java.util.List;

/**
 * 承诺发货时间对买家的解释文案。
 *
 * <p>承诺时间本身是订单快照（支付成功时按当期 SLA 首次写入，或管理端人工覆盖），这里只做只读翻译：
 * 订单里的来源码（SLA/MANUAL）与审计 operation 码（PROMISE_SHIP_OVERRIDE）都不下发，
 * 只给出买家能读的句子。订单归属由调用方在进入本服务前校验（消费者端走
 * {@link OrderService#requireOwned}），本服务不接收任何客户端参数，因此不能借它扩大可见范围。
 */
@RequiredArgsConstructor
public class ConsumerOrderPromiseService {

    /** 没有承诺时间时对买家的说明：未支付，或该租户当时没有生效的履约承诺。 */
    static final String NO_PROMISE_REASON = "商家暂未承诺发货时间，发货时间以商家通知为准";
    /** 人工覆盖但审计里取不到原因时的兜底（正常写入路径要求原因必填）。 */
    static final String ADJUSTED_WITHOUT_REASON = "商家已调整发货时间，具体以商家通知为准";
    /** 人工覆盖且有原因时的前缀，与上面的兜底文案保持同一口径。 */
    static final String ADJUSTED_PREFIX = "商家已调整发货时间：";
    private static final String SOURCE_MANUAL = "MANUAL";

    private final OrderService orders;

    /**
     * 承诺发货时间被覆盖/调整（或根本没有承诺）时给买家的原因文案；无法判断或无需解释时返回 null。
     * 自动快照（SLA）就是标准承诺本身，没有被覆盖这回事，因此不给文案。
     */
    public String uncoveredReason(NailOrder order) {
        if (order.getPromisedShipTime() == null) return NO_PROMISE_REASON;
        if (!SOURCE_MANUAL.equals(order.getPromisedShipSource())) return null;
        String reason = latestOverrideReason(order);
        return reason == null || reason.isBlank() ? ADJUSTED_WITHOUT_REASON : ADJUSTED_PREFIX + reason.trim();
    }

    private String latestOverrideReason(NailOrder order) {
        String reason = null;
        List<NailOrderTransition> timeline = orders.timeline(order.getTenantId(), order.getId());
        for (NailOrderTransition transition : timeline) {
            if (NailOrderStateService.OPERATION_PROMISE_OVERRIDE.equals(transition.getOperation())) {
                reason = transition.getReason();
            }
        }
        return reason;
    }
}