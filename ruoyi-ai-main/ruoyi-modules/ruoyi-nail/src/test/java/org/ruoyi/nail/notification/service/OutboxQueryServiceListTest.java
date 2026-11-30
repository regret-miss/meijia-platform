package org.ruoyi.nail.notification.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.notification.domain.NailOutboxEvent;
import org.ruoyi.nail.notification.mapper.NailOutboxMapper;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Outbox 异常队列：状态过滤保留，分页参数透传，total 回给前端。 */
@Tag("dev")
@ExtendWith(MockitoExtension.class)
class OutboxQueryServiceListTest {

    @Mock
    private NailOutboxMapper mapper;

    @Test
    void listRecentKeepsStatusFilterAndPassesPageWithTotal() {
        AtomicReference<Page<NailOutboxEvent>> sent = new AtomicReference<>();
        when(mapper.selectPageRecent(any(), eq("tenant-a"), eq("DEAD"))).thenAnswer(invocation -> {
            Page<NailOutboxEvent> page = invocation.getArgument(0);
            sent.set(page);
            page.setRecords(List.of(event(41L)));
            page.setTotal(9L);
            return page;
        });

        TableDataInfo<NailOutboxEvent> result = new OutboxQueryService(mapper)
            .listRecent("tenant-a", "DEAD", new PageQuery(100, 2));

        assertEquals(2, sent.get().getCurrent());
        assertEquals(100, sent.get().getSize());
        assertEquals(9L, result.getTotal());
        assertEquals(41L, result.getRows().get(0).getId());
        verify(mapper).selectPageRecent(any(), eq("tenant-a"), eq("DEAD"));
    }

    /** 空白状态归一成 null（"不过滤"），与改造前一致。 */
    @Test
    void blankStatusDoesNotFilter() {
        when(mapper.selectPageRecent(any(), eq("tenant-a"), isNull())).thenReturn(new Page<>());

        new OutboxQueryService(mapper).listRecent("tenant-a", "  ", new PageQuery(100, 1));

        verify(mapper).selectPageRecent(any(), eq("tenant-a"), isNull());
    }

    /** 缺省 pageSize 时回落到改造前的默认 50，不会退化成 PageQuery 默认的"查全部"。 */
    @Test
    void omittedPageSizeUsesLegacyDefault() {
        AtomicReference<Page<NailOutboxEvent>> sent = new AtomicReference<>();
        when(mapper.selectPageRecent(any(), eq("tenant-a"), isNull())).thenAnswer(invocation -> {
            Page<NailOutboxEvent> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        new OutboxQueryService(mapper).listRecent("tenant-a", null, new PageQuery(null, 1));

        assertEquals(50, sent.get().getSize());
    }

    /** 显式 pageSize 原样透传，不夹取（改造前的 1..500 夹取已删除）。 */
    @Test
    void explicitPageSizeIsNotClamped() {
        AtomicReference<Page<NailOutboxEvent>> sent = new AtomicReference<>();
        when(mapper.selectPageRecent(any(), eq("tenant-a"), isNull())).thenAnswer(invocation -> {
            Page<NailOutboxEvent> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        new OutboxQueryService(mapper).listRecent("tenant-a", null, new PageQuery(500, 1));

        assertEquals(500, sent.get().getSize());
    }

    private static NailOutboxEvent event(long id) {
        NailOutboxEvent event = new NailOutboxEvent();
        event.setId(id);
        event.setTenantId("tenant-a");
        event.setStatus("DEAD");
        return event;
    }
}