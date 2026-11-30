package org.ruoyi.nail.aftersale.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.aftersale.domain.NailAfterSale;
import org.ruoyi.nail.aftersale.domain.NailAfterSaleAction;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleActionMapper;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleMapper;
import org.ruoyi.nail.payment.domain.NailRefundOrder;
import org.ruoyi.nail.payment.service.RefundSettlementListener;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Closes the linked after-sale case when its refund settles. Invoked by the payment domain AFTER
 * the settlement transaction has committed (never inside it: a closure failure must not be able
 * to undo money the channel has already returned), and runs the closure in its own compensated
 * transaction with a deterministic refundNo-derived request key so both the admin happy path and
 * the recovery scheduler produce identical transition history. A failure leaves the case at its
 * prior status — self-consistent, closed later by an operator — and only logs; it never rethrows
 * into the settlement path.
 */
@Slf4j
@Component
public class AftersaleRefundSettlementListener implements RefundSettlementListener {

    private static final Set<String> RESOLVABLE_STATUSES = Set.of("PROCESSING", "WAITING_CUSTOMER");

    private final NailAfterSaleMapper sales;
    private final NailAfterSaleActionMapper actions;
    private final NailOrderStateService states;
    private final TransactionTemplate tx;

    public AftersaleRefundSettlementListener(NailAfterSaleMapper sales, NailAfterSaleActionMapper actions,
        NailOrderStateService states, PlatformTransactionManager transactionManager) {
        this.sales = sales;
        this.actions = actions;
        this.states = states;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Override
    public void onRefundSettled(String tenantId, NailRefundOrder refund) {
        if (refund.getAfterSaleId() == null) {
            return;
        }
        Long afterSaleId = refund.getAfterSaleId();
        try {
            tx.executeWithoutResult(status -> closeCase(tenantId, refund, afterSaleId));
        } catch (RuntimeException closureFailure) {
            // Defense in depth: this standalone transaction may still fail (lock timeout etc.);
            // the refund stays settled and the case waits for operator resolution.
            log.error("Refund settled but after-sale closure failed, tenantId={}, afterSaleId={}, refundNo={}; "
                + "manual resolution required", tenantId, afterSaleId, refund.getRefundNo(), closureFailure);
        }
    }

    private void closeCase(String tenantId, NailRefundOrder refund, Long afterSaleId) {
        NailAfterSale sale = sales.find(tenantId, afterSaleId);
        if (sale == null) {
            log.warn("Refund settled but its after-sale is missing, tenantId={}, afterSaleId={}, refundNo={}",
                tenantId, afterSaleId, refund.getRefundNo());
            return;
        }
        if ("RESOLVED".equals(sale.getStatus())) {
            return; // already closed (replay-safe)
        }
        if (!RESOLVABLE_STATUSES.contains(sale.getStatus())) {
            // An operator moved the case elsewhere while the refund was in flight: do not touch it.
            log.warn("Refund settled but after-sale is not resolvable, tenantId={}, afterSaleId={}, status={}",
                tenantId, afterSaleId, sale.getStatus());
            return;
        }
        String fromStatus = sale.getStatus();
        String closeRequestId = "RF" + refund.getRefundNo() + "-CLOSE";
        if (sales.casStatus(tenantId, afterSaleId, fromStatus, "RESOLVED", new Date()) != 1) {
            return; // concurrent closer won; its outcome stands
        }
        recordAction(tenantId, afterSaleId, closeRequestId, fromStatus, "RESOLVED", refund);
        states.apply(tenantId, sale.getOrderId(),
            new NailOrderStateService.Expect(null, null, null, fromStatus),
            NailOrderStateService.Change.afterSale("RESOLVED"),
            "AFTERSALE_RESOLVE", closeRequestId, "退款结算自动办结",
            NailOrderStateService.OPERATOR_SYSTEM, refund.getOperatorId(),
            List.of(new NailOrderStateService.OutboxEvent("AFTERSALE_RESOLVED", String.valueOf(afterSaleId),
                Map.of("orderId", sale.getOrderId(), "afterSaleId", afterSaleId, "amount", refund.getAmount(),
                    "refundNo", refund.getRefundNo()))));
    }

    private void recordAction(String tenantId, Long afterSaleId, String requestId, String fromStatus,
        String toStatus, NailRefundOrder refund) {
        NailAfterSaleAction action = new NailAfterSaleAction();
        action.setId(IdWorker.getId());
        action.setTenantId(tenantId);
        action.setAfterSaleId(afterSaleId);
        action.setRequestId(requestId);
        action.setOperation("EXECUTE_REFUND");
        action.setFromStatus(fromStatus);
        action.setToStatus(toStatus);
        action.setNote("退款结算自动办结");
        action.setOperatorType(NailOrderStateService.OPERATOR_SYSTEM);
        action.setOperatorId(refund.getOperatorId());
        try {
            actions.insert(action);
        } catch (DuplicateKeyException replayed) {
            // The same settlement replayed: the first write is authoritative.
        }
    }
}