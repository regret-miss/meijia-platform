package org.ruoyi.nail.trade.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.mapper.NailOrderMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 定时扫描超过指定时长（默认 30 分钟）仍未支付的订单，自动关单并回补 SKU 库存。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.order", name = "auto-close-enabled", havingValue = "true", matchIfMissing = true)
public class UnpaidOrderTimeoutJob {

    private final NailOrderMapper orderMapper;
    private final OrderService orderService;

    @Value("${nail.order.unpaid-timeout-minutes:30}")
    private int timeoutMinutes;

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void closeExpiredOrders() {
        List<NailOrder> expired = orderMapper.findExpiredPendingOrders(Math.max(1, timeoutMinutes), 50);
        if (expired == null || expired.isEmpty()) {
            return;
        }
        int closed = 0;
        for (NailOrder order : expired) {
            try {
                orderService.cancelExpiredUnpaid(order.getTenantId(), order.getId(), timeoutMinutes);
                closed++;
            } catch (Exception ex) {
                log.warn("Auto-close unpaid order {} failed: {}", order.getId(), ex.getMessage());
            }
        }
        if (closed > 0) {
            log.info("Auto-closed {} expired unpaid order(s) older than {} minutes and restored SKU stock", closed, timeoutMinutes);
        }
    }
}
