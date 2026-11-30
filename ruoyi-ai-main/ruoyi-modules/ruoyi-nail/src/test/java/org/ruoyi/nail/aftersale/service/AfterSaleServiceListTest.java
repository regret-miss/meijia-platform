package org.ruoyi.nail.aftersale.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.aftersale.domain.NailAfterSale;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleActionMapper;
import org.ruoyi.nail.aftersale.mapper.NailAfterSaleMapper;
import org.ruoyi.nail.aftersale.rule.NailAfterSaleRuleService;
import org.ruoyi.nail.payment.service.PaymentService;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 售后工作台与滞留看板：状态/时间过滤保留，分页参数透传，total 回给前端。 */
@Tag("dev")
@ExtendWith(MockitoExtension.class)
class AfterSaleServiceListTest {

    private static final long HOUR_MILLIS = 3_600_000L;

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
    void listByStatusKeepsStatusFilterAndPassesPageWithTotal() {
        AtomicReference<Page<NailAfterSale>> sent = new AtomicReference<>();
        when(sales.selectPageByStatus(any(), eq("tenant-a"), eq("APPLIED"))).thenAnswer(invocation -> {
            Page<NailAfterSale> page = invocation.getArgument(0);
            sent.set(page);
            page.setRecords(List.of(afterSale(61L, "APPLIED")));
            page.setTotal(5L);
            return page;
        });

        TableDataInfo<NailAfterSale> result = service()
            .listByStatus("tenant-a", "APPLIED", new PageQuery(30, 2));

        assertEquals(2, sent.get().getCurrent());
        assertEquals(30, sent.get().getSize());
        assertEquals(5L, result.getTotal());
        assertEquals(61L, result.getRows().get(0).getId());
        verify(sales).selectPageByStatus(any(), eq("tenant-a"), eq("APPLIED"));
    }

    /** 未传状态时不加状态条件（null 过滤），与改造前一致。 */
    @Test
    void listByStatusWithoutStatusDoesNotFilter() {
        when(sales.selectPageByStatus(any(), eq("tenant-a"), isNull())).thenReturn(new Page<>());

        service().listByStatus("tenant-a", "  ", new PageQuery(30, 1));

        verify(sales).selectPageByStatus(any(), eq("tenant-a"), isNull());
    }

    @Test
    void listStaleKeepsTheHoursWindowAndPassesPageWithTotal() {
        AtomicReference<Page<NailAfterSale>> sent = new AtomicReference<>();
        AtomicReference<Date> before = new AtomicReference<>();
        when(sales.selectPageStale(any(), eq("tenant-a"), any(Date.class))).thenAnswer(invocation -> {
            Page<NailAfterSale> page = invocation.getArgument(0);
            sent.set(page);
            before.set(invocation.getArgument(2));
            page.setRecords(List.of(afterSale(62L, "PROCESSING")));
            page.setTotal(1L);
            return page;
        });

        TableDataInfo<NailAfterSale> result = service().listStale("tenant-a", 48, new PageQuery(20, 1));

        assertEquals(1, sent.get().getCurrent());
        assertEquals(20, sent.get().getSize());
        assertEquals(1L, result.getTotal());
        assertEquals(62L, result.getRows().get(0).getId());
        long expectedCutoff = System.currentTimeMillis() - 48 * HOUR_MILLIS;
        assertTrue(Math.abs(before.get().getTime() - expectedCutoff) < 10_000L, "48 小时窗口必须原样保留");
        verify(sales).selectPageStale(any(), eq("tenant-a"), any(Date.class));
    }

    /** 缺省 pageSize 时回落到改造前的默认 50，不会退化成 PageQuery 默认的"查全部"。 */
    @Test
    void listByStatusUsesLegacyDefaultSizeWhenPageSizeOmitted() {
        AtomicReference<Page<NailAfterSale>> sent = new AtomicReference<>();
        when(sales.selectPageByStatus(any(), eq("tenant-a"), isNull())).thenAnswer(invocation -> {
            Page<NailAfterSale> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service().listByStatus("tenant-a", null, new PageQuery(null, 1));

        assertEquals(50, sent.get().getSize());
    }

    /** 缺省 pageSize 时回落到改造前的默认 50，不会退化成 PageQuery 默认的"查全部"。 */
    @Test
    void listStaleUsesLegacyDefaultSizeWhenPageSizeOmitted() {
        AtomicReference<Page<NailAfterSale>> sent = new AtomicReference<>();
        when(sales.selectPageStale(any(), eq("tenant-a"), any(Date.class))).thenAnswer(invocation -> {
            Page<NailAfterSale> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service().listStale("tenant-a", 48, new PageQuery(null, 1));

        assertEquals(50, sent.get().getSize());
    }

    private AfterSaleService service() {
        return new AfterSaleService(sales, actions, states, payments, rules, transactionManager);
    }

    private static NailAfterSale afterSale(long id, String status) {
        NailAfterSale sale = new NailAfterSale();
        sale.setId(id);
        sale.setTenantId("tenant-a");
        sale.setStatus(status);
        return sale;
    }
}