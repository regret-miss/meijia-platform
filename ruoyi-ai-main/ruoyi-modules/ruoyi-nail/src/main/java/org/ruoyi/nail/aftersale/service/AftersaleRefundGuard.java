package org.ruoyi.nail.aftersale.service;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleMapper;
import org.ruoyi.nail.payment.service.RefundAfterSaleGuard;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Blocks admin-initiated direct refunds while the order still carries an open after-sale case:
 * such a case could never close afterwards (its settlement linkage only exists on refunds born
 * from the resolution flow), so the operator is routed back to the after-sale flow instead.
 */
@Component
@RequiredArgsConstructor
public class AftersaleRefundGuard implements RefundAfterSaleGuard {

    private final NailAfterSaleMapper sales;

    @Override
    public String blockingReason(String tenantId, Long orderId) {
        List<org.ruoyi.nail.aftersale.domain.NailAfterSale> open = sales.listOpenByOrder(tenantId, orderId);
        if (open.isEmpty()) {
            return null;
        }
        return "售后单 " + open.get(0).getId() + " 尚未办结（" + open.get(0).getStatus() + "）";
    }
}