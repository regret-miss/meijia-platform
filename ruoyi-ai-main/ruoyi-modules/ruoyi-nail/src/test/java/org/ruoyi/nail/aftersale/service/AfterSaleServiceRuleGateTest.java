package org.ruoyi.nail.aftersale.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.aftersale.domain.NailAfterSale;
import org.ruoyi.nail.aftersale.domain.NailAfterSaleAction;
import org.ruoyi.nail.aftersale.domain.NailAfterSaleEvidence;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleActionMapper;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleMapper;
import org.ruoyi.nail.aftersale.rule.NailAfterSaleRuleService;
import org.ruoyi.nail.payment.service.PaymentService;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 申请落库时两条规则的生效路径：证据随申请一起落库并把条数交给闸门，金额命中阈值时只把领域状态
 * 推进到"审核通过"（PROCESSING）并在追加式审计里写下当时的规则快照；退款不在这里发生。
 */
@Tag("dev")
@ExtendWith(MockitoExtension.class)
class AfterSaleServiceRuleGateTest {

    private static final String TENANT = "tenant-a";
    private static final long ORDER = 7_001L;
    private static final long ITEM = 8_001L;
    private static final long CONSUMER = 9_001L;
    private static final long TOTAL = 39_800L;
    private static final long LINE = 3_200L;

    @Mock
    private NailAfterSaleMapper sales;
    @Mock
    private NailAfterSaleActionMapper actions;
    @Mock
    private NailOrderStateService states;
    @Mock
    private PaymentService payments;
    @Mock
    private NailAfterSaleRuleService rules;
    @Mock
    private PlatformTransactionManager transactionManager;

    @Test
    void applyHandsTheEvidenceCountToTheGateAndStoresTheEvidence() {
        prepareEligibleOrder();
        when(rules.gate(eq(TENANT), any(Date.class), eq(LINE), eq(TOTAL), eq(1)))
            .thenReturn(new NailAfterSaleRuleService.Gate("V2-EVIDENCE", 0L));

        aftersaleService().apply(TENANT, CONSUMER, ORDER, "PART_REFUND", "断裂了一只",
            List.of(new AfterSaleService.ApplyItem(ITEM, 1, LINE)),
            List.of(new AfterSaleService.ApplyEvidence("nail/aftersale/tenant-a/20260101/proof.jpg", "image/jpeg")),
            "as-apply-1");

        ArgumentCaptor<NailAfterSale> sale = ArgumentCaptor.forClass(NailAfterSale.class);
        verify(sales).insert(sale.capture());
        ArgumentCaptor<NailAfterSaleEvidence> evidence = ArgumentCaptor.forClass(NailAfterSaleEvidence.class);
        verify(sales).insertEvidence(evidence.capture());
        assertEquals(sale.getValue().getId(), evidence.getValue().getAfterSaleId(), "证据必须挂在本单上");
        assertEquals(CONSUMER, evidence.getValue().getUploadedBy());
        assertEquals("CONSUMER", evidence.getValue().getUploadedByType());
        assertEquals("V2-EVIDENCE", sale.getValue().getRulesVersion(), "规则版本照旧冻结到售后单");
        verify(sales, never()).casStatus(any(), anyLong(), any(), any(), any());
        verify(actions, never()).insert(any());
    }

    /** 阈值为 0（默认关）时申请留在 APPLIED 等人工审核；闸门拿到的证据条数仍是 0。 */
    @Test
    void thresholdZeroKeepsTheCaseManual() {
        prepareEligibleOrder();
        when(rules.gate(eq(TENANT), any(Date.class), eq(LINE), eq(TOTAL), eq(0)))
            .thenReturn(new NailAfterSaleRuleService.Gate("V2-MANUAL", 0L));

        aftersaleService().apply(TENANT, CONSUMER, ORDER, "PART_REFUND", "断裂了一只",
            List.of(new AfterSaleService.ApplyItem(ITEM, 1, LINE)), List.of(), "as-apply-2");

        verify(sales, never()).casStatus(any(), anyLong(), any(), any(), any());
        verify(actions, never()).insert(any());
        verify(states, times(1)).apply(any(), anyLong(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    /** 金额恰好等于阈值即命中（≤ 阈值）：状态推进到 PROCESSING，审计里留下当时的规则快照。 */
    @Test
    void amountEqualToThresholdIsAutoApprovedWithTheRuleSnapshot() {
        prepareEligibleOrder();
        when(rules.gate(eq(TENANT), any(Date.class), eq(LINE), eq(TOTAL), eq(0)))
            .thenReturn(new NailAfterSaleRuleService.Gate("V3-2K", LINE));
        // casStatus 是领域状态唯一的写入口：命中阈值时必须成功推进 APPLIED -> PROCESSING（返回 1）。
        when(sales.casStatus(eq(TENANT), anyLong(), eq("APPLIED"), eq("PROCESSING"), isNull())).thenReturn(1);

        aftersaleService().apply(TENANT, CONSUMER, ORDER, "PART_REFUND", "断裂了一只",
            List.of(new AfterSaleService.ApplyItem(ITEM, 1, LINE)), List.of(), "as-apply-3");

        ArgumentCaptor<NailAfterSale> sale = ArgumentCaptor.forClass(NailAfterSale.class);
        verify(sales).insert(sale.capture());
        long caseId = sale.getValue().getId();
        verify(sales).casStatus(TENANT, caseId, "APPLIED", "PROCESSING", null);

        ArgumentCaptor<NailAfterSaleAction> action = ArgumentCaptor.forClass(NailAfterSaleAction.class);
        verify(actions).insert(action.capture());
        NailAfterSaleAction audit = action.getValue();
        assertEquals("AUTO_APPROVE", audit.getOperation());
        assertEquals("APPLIED", audit.getFromStatus());
        assertEquals("PROCESSING", audit.getToStatus());
        assertEquals(NailOrderStateService.OPERATOR_SYSTEM, audit.getOperatorType());
        assertEquals("as-apply-3", audit.getRequestId());
        assertTrue(audit.getNote().contains("V3-2K"), "审计要记住当时的规则版本");
        assertTrue(audit.getNote().contains(String.valueOf(LINE)), "审计要记住当时生效的阈值与申请金额");

        // 只推进领域状态：自动通过不执行打款/结算，也不写退款申请。
        verify(states).apply(eq(TENANT), eq(ORDER), any(NailOrderStateService.Expect.class),
            any(NailOrderStateService.Change.class), eq("AFTERSALE_APPROVE"), eq("as-apply-3"), any(),
            eq(NailOrderStateService.OPERATOR_SYSTEM), isNull(), any());
        verifyNoInteractions(payments);
    }

    /** 超阈值走人工：申请照常落库，但状态停在 APPLIED。 */
    @Test
    void amountAboveTheThresholdStaysManual() {
        prepareEligibleOrder();
        when(rules.gate(eq(TENANT), any(Date.class), eq(LINE + 1), eq(TOTAL), eq(0)))
            .thenReturn(new NailAfterSaleRuleService.Gate("V3-2K", LINE));

        aftersaleService().apply(TENANT, CONSUMER, ORDER, "PART_REFUND", "断裂了一只",
            List.of(new AfterSaleService.ApplyItem(ITEM, 1, LINE + 1)), List.of(), "as-apply-4");

        verify(sales, never()).casStatus(any(), anyLong(), any(), any(), any());
        verify(actions, never()).insert(any());
        verify(states, times(1)).apply(any(), anyLong(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    /** 同 requestId 重放：直接返回已落库的售后单，不重复自动通过（不写审计、不重复推进状态）。 */
    @Test
    void replayedRequestIdDoesNotAutoApproveAgain() {
        NailAfterSaleMapper.OrderContext order = new NailAfterSaleMapper.OrderContext();
        order.setId(ORDER);
        order.setConsumerId(CONSUMER);
        when(sales.findOrderContext(TENANT, ORDER)).thenReturn(order);
        when(sales.findByRequest(TENANT, ORDER, "as-apply-5")).thenReturn(new NailAfterSale());

        aftersaleService().apply(TENANT, CONSUMER, ORDER, "PART_REFUND", "断裂了一只",
            List.of(new AfterSaleService.ApplyItem(ITEM, 1, LINE)), List.of(), "as-apply-5");

        verify(sales, never()).insert(any());
        verify(sales, never()).casStatus(any(), anyLong(), any(), any(), any());
        verify(actions, never()).insert(any());
        verifyNoInteractions(states);
    }

    private void prepareEligibleOrder() {
        NailAfterSaleMapper.OrderContext order = new NailAfterSaleMapper.OrderContext();
        order.setId(ORDER);
        order.setConsumerId(CONSUMER);
        order.setOrderStatus("CONFIRMED");
        order.setPaymentStatus("PAID");
        order.setFulfillmentStatus("SHIPPED");
        order.setAfterSaleStatus("NONE");
        order.setTotalAmount(TOTAL);
        order.setPaidTime(new Date());
        when(sales.findOrderContext(TENANT, ORDER)).thenReturn(order);
        when(sales.findOrderItem(TENANT, ORDER, ITEM)).thenReturn(ITEM);
    }

    private AfterSaleService aftersaleService() {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        return new AfterSaleService(sales, actions, states, payments, rules, transactionManager);
    }
}