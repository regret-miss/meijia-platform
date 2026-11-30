package org.ruoyi.nail.trade;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.notification.service.OutboxWriter;
import org.ruoyi.nail.trade.domain.NailOrder;
import org.ruoyi.nail.trade.mapper.NailOrderMapper;
import org.ruoyi.nail.trade.mapper.TradeCatalogMapper;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.ruoyi.nail.trade.service.OrderService;
import org.ruoyi.nail.trade.service.QuoteService;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 管理端订单列表的"逾期未发货"过滤与分页：这里钉住的是状态默认值与租户透传（服务层）、
 * 分页参数透传与 total 回填，以及过滤条件的口径边界（SQL 注解原文）。判定边界必须落在 SQL 里，
 * 没有数据库时只能断言原文——口径漂移（写成小于等于、漏掉运单/取消/承诺为空的排除）会让用例失败，
 * 而不是悄悄改变语义。
 */
@ExtendWith(MockitoExtension.class)
@Tag("dev")
class AdminOrderListFilterTest {

    @Mock private NailOrderMapper orders;
    @Mock private TradeCatalogMapper catalog;
    @Mock private QuoteService quotes;
    @Mock private NailOrderStateService states;
    @Mock private OutboxWriter outbox;
    @Mock private PlatformTransactionManager transactionManager;

    private OrderService service;

    @BeforeEach
    void setUp() {
        service = new OrderService(orders, catalog, quotes, states, outbox, transactionManager);
    }

    @Test
    void returnsAllStatusesByDefaultAndPassesPageWithTotal() {
        AtomicReference<Page<NailOrder>> sent = new AtomicReference<>();
        when(orders.selectPageOrders(any(), any(), any(), anyBoolean())).thenAnswer(invocation -> {
            Page<NailOrder> page = invocation.getArgument(0);
            sent.set(page);
            page.setRecords(List.of(order(71L)));
            page.setTotal(12L);
            return page;
        });

        TableDataInfo<NailOrder> listed = service.listOrders("tenant-a", null, false, new PageQuery(50, 3));

        // 不传状态时返回全部状态订单，避免小程序已支付/制作中订单在后台默认被隐藏。
        verify(orders).selectPageOrders(any(), eq("tenant-a"), isNull(), eq(false));
        assertEquals(3, sent.get().getCurrent());
        assertEquals(50, sent.get().getSize());
        assertEquals(12L, listed.getTotal());
        assertEquals(71L, listed.getRows().get(0).getId());
    }

    /** 逾期集合跨越 CONFIRMED 等多个状态，叠加默认的 PENDING_PAYMENT 会让过滤恒为空。 */
    @Test
    void overdueFilterDropsTheDefaultStatus() {
        when(orders.selectPageOrders(any(), any(), any(), anyBoolean())).thenReturn(new Page<>());

        service.listOrders("tenant-a", "  ", true, new PageQuery(50, 1));

        verify(orders).selectPageOrders(any(), eq("tenant-a"), isNull(), eq(true));
    }

    @Test
    void explicitStatusComposesWithTheOverdueFilter() {
        when(orders.selectPageOrders(any(), any(), any(), anyBoolean())).thenReturn(new Page<>());

        service.listOrders("tenant-a", "CONFIRMED", true, new PageQuery(50, 1));

        verify(orders).selectPageOrders(any(), eq("tenant-a"), eq("CONFIRMED"), eq(true));
    }

    /** 缺省 pageSize 时回落到改造前的默认 50，不会退化成 PageQuery 默认的"查全部"。 */
    @Test
    void omittedPageSizeUsesLegacyDefault() {
        AtomicReference<Page<NailOrder>> sent = new AtomicReference<>();
        when(orders.selectPageOrders(any(), any(), any(), anyBoolean())).thenAnswer(invocation -> {
            Page<NailOrder> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service.listOrders("tenant-a", "CONFIRMED", false, new PageQuery(null, 1));

        assertEquals(50, sent.get().getSize());
    }

    /** 显式 pageSize 原样透传，不夹取（改造前的 1..100 夹取已删除）。 */
    @Test
    void explicitPageSizeIsNotClamped() {
        AtomicReference<Page<NailOrder>> sent = new AtomicReference<>();
        when(orders.selectPageOrders(any(), any(), any(), anyBoolean())).thenAnswer(invocation -> {
            Page<NailOrder> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service.listOrders("tenant-a", "CONFIRMED", false, new PageQuery(500, 1));

        assertEquals(500, sent.get().getSize());
    }

    @Test
    void overduePredicateMirrorsTheDashboardBoundary() throws Exception {
        String sql = String.join(" ", NailOrderMapper.class
            .getMethod("selectPageOrders", Page.class, String.class, String.class, boolean.class)
            .getAnnotation(Select.class).value()).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");

        // 恰好到期不算逾期；无承诺日无法判定逾期；只算仍欠交付的已收款状态（未付款/已全额退款不算）。
        // `&lt;` / `&gt;` 是 MyBatis 动态 SQL 在注解里的转义写法，这里比对的是注解原文。
        assertTrue(sql.contains("promised_ship_time is not null and promised_ship_time &lt; now(3)"),
            "逾期必须严格小于库内 NOW(3)，且承诺时间为空时不计入");
        assertTrue(sql.contains("payment_status in ('paid','part_refunded')"), "只统计仍欠交付的已收款订单");
        assertTrue(sql.contains("order_status &lt;&gt; 'cancelled'"), "已取消订单必须被排除");
        // 已发货以运单事实为准（V056 一单一运单），存在性判断必须同租户。
        assertTrue(sql.contains("not exists (select 1 from nail_shipment s"), "有运单的订单不算逾期");
        assertTrue(sql.contains("s.tenant_id = nail_order.tenant_id and s.order_id = nail_order.id"),
            "运单存在性必须同租户");
        assertTrue(sql.contains("tenant_id = #{tenantid}"), "必须带租户谓词");
        // 分页化后排序必须落在唯一主键上，翻页才不会串页。
        assertTrue(sql.contains("order by id desc"), "ORDER BY id DESC 保证翻页稳定");
    }

    private static NailOrder order(long id) {
        NailOrder order = new NailOrder();
        order.setId(id);
        order.setTenantId("tenant-a");
        return order;
    }
}