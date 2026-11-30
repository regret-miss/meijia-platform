package org.ruoyi.nail.fulfillment.sla;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 履约承诺列表：分页参数与租户过滤原样透传，total 回给前端，不再有硬编码条数上限。 */
@Tag("dev")
@ExtendWith(MockitoExtension.class)
class NailFulfillmentSlaServiceTest {

    @Mock
    private NailFulfillmentSlaMapper slas;

    @Test
    void listPassesPageAndTenantAndReturnsTotal() {
        AtomicReference<Page<NailFulfillmentSla>> sent = new AtomicReference<>();
        when(slas.selectPage(any(), eq("tenant-a"))).thenAnswer(invocation -> {
            Page<NailFulfillmentSla> page = invocation.getArgument(0);
            sent.set(page);
            page.setRecords(List.of(sla(21L)));
            page.setTotal(3L);
            return page;
        });

        TableDataInfo<NailFulfillmentSla> result = new NailFulfillmentSlaService(slas)
            .list("tenant-a", new PageQuery(10, 2));

        assertEquals(2, sent.get().getCurrent());
        assertEquals(10, sent.get().getSize());
        assertEquals(3L, result.getTotal());
        assertEquals(1, result.getRows().size());
        assertEquals(21L, result.getRows().get(0).getId());
        verify(slas).selectPage(any(), eq("tenant-a"));
    }

    @Test
    void listDoesNotClampThePageSize() {
        AtomicReference<Page<NailFulfillmentSla>> sent = new AtomicReference<>();
        when(slas.selectPage(any(), eq("tenant-a"))).thenAnswer(invocation -> {
            Page<NailFulfillmentSla> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        new NailFulfillmentSlaService(slas).list("tenant-a", new PageQuery(500, 1));

        assertEquals(500, sent.get().getSize());
    }

    /** 缺省 pageSize 时回落到改造前的默认 50，不会退化成 PageQuery 默认的"查全部"。 */
    @Test
    void listUsesLegacyDefaultSizeWhenPageSizeOmitted() {
        AtomicReference<Page<NailFulfillmentSla>> sent = new AtomicReference<>();
        when(slas.selectPage(any(), eq("tenant-a"))).thenAnswer(invocation -> {
            Page<NailFulfillmentSla> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        new NailFulfillmentSlaService(slas).list("tenant-a", new PageQuery(null, 1));

        assertEquals(50, sent.get().getSize());
    }

    private static NailFulfillmentSla sla(long id) {
        NailFulfillmentSla sla = new NailFulfillmentSla();
        sla.setId(id);
        sla.setTenantId("tenant-a");
        sla.setPromiseDays(3);
        return sla;
    }
}