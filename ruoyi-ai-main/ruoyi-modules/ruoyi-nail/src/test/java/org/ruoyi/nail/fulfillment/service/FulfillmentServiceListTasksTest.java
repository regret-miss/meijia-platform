package org.ruoyi.nail.fulfillment.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.artisan.mapper.NailArtisanMapper;
import org.ruoyi.nail.artisan.mapper.NailAssignmentMapper;
import org.ruoyi.nail.fulfillment.config.FulfillmentProperties;
import org.ruoyi.nail.fulfillment.domain.NailProductionTask;
import org.ruoyi.nail.fulfillment.mapper.NailFulfillmentMapper;
import org.ruoyi.nail.fulfillment.mapper.NailShipmentMapper;
import org.ruoyi.nail.notification.service.OutboxWriter;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 履约生产队列：状态过滤保留，分页参数透传，total 回给前端。 */
@Tag("dev")
@ExtendWith(MockitoExtension.class)
class FulfillmentServiceListTasksTest {

    @Mock
    private NailFulfillmentMapper tasks;
    @Mock
    private NailShipmentMapper shipments;
    @Mock
    private NailArtisanMapper artisans;
    @Mock
    private NailAssignmentMapper assignments;
    @Mock
    private NailOrderStateService states;
    @Mock
    private OutboxWriter outbox;
    @Mock
    private ObjectMapper json;
    @Mock
    private FulfillmentProperties properties;
    @Mock
    private PlatformTransactionManager transactionManager;

    @Test
    void listTasksKeepsStatusFilterAndPassesPageWithTotal() {
        AtomicReference<Page<NailProductionTask>> sent = new AtomicReference<>();
        when(tasks.selectPageTasks(any(), eq("tenant-a"), eq("PRODUCING"))).thenAnswer(invocation -> {
            Page<NailProductionTask> page = invocation.getArgument(0);
            sent.set(page);
            page.setRecords(List.of(task(71L, "PRODUCING")));
            page.setTotal(12L);
            return page;
        });

        TableDataInfo<NailProductionTask> result = new FulfillmentService(tasks, shipments, artisans, assignments,
            states, outbox, json, properties, transactionManager)
            .listTasks("tenant-a", "PRODUCING", new PageQuery(50, 3));

        assertEquals(3, sent.get().getCurrent());
        assertEquals(50, sent.get().getSize());
        assertEquals(12L, result.getTotal());
        assertEquals(71L, result.getRows().get(0).getId());
        verify(tasks).selectPageTasks(any(), eq("tenant-a"), eq("PRODUCING"));
    }

    /** 未传状态时不加状态条件（null 过滤），与改造前一致。 */
    @Test
    void listTasksWithoutStatusDoesNotFilter() {
        when(tasks.selectPageTasks(any(), eq("tenant-a"), isNull())).thenReturn(new Page<>());

        service().listTasks("tenant-a", null, new PageQuery(50, 1));

        verify(tasks).selectPageTasks(any(), eq("tenant-a"), isNull());
    }

    @Test
    void listTasksDoesNotClampThePageSize() {
        AtomicReference<Page<NailProductionTask>> sent = new AtomicReference<>();
        when(tasks.selectPageTasks(any(), eq("tenant-a"), isNull())).thenAnswer(invocation -> {
            Page<NailProductionTask> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service().listTasks("tenant-a", null, new PageQuery(500, 1));

        assertEquals(500, sent.get().getSize());
    }

    /** 缺省 pageSize 时回落到改造前的默认 50，不会退化成 PageQuery 默认的"查全部"。 */
    @Test
    void listTasksUsesLegacyDefaultSizeWhenPageSizeOmitted() {
        AtomicReference<Page<NailProductionTask>> sent = new AtomicReference<>();
        when(tasks.selectPageTasks(any(), eq("tenant-a"), isNull())).thenAnswer(invocation -> {
            Page<NailProductionTask> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service().listTasks("tenant-a", null, new PageQuery(null, 1));

        assertEquals(50, sent.get().getSize());
    }

    private FulfillmentService service() {
        return new FulfillmentService(tasks, shipments, artisans, assignments, states, outbox, json, properties,
            transactionManager);
    }

    private static NailProductionTask task(long id, String status) {
        NailProductionTask task = new NailProductionTask();
        task.setId(id);
        task.setTenantId("tenant-a");
        task.setStatus(status);
        return task;
    }
}