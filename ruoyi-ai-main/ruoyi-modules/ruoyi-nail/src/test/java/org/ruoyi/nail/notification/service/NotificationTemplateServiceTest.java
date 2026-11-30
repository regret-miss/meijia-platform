package org.ruoyi.nail.notification.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.notification.domain.NailNotificationTemplate;
import org.ruoyi.nail.notification.mapper.NailNotificationTemplateMapper;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 通知模板列表：事件类型/启用状态过滤保留，分页参数透传，total 回给前端。 */
@Tag("dev")
@ExtendWith(MockitoExtension.class)
class NotificationTemplateServiceTest {

    @Mock
    private NailNotificationTemplateMapper templates;
    @Mock
    private ObjectMapper json;

    @Test
    void listKeepsFiltersAndPassesPageWithTotal() {
        AtomicReference<Page<NailNotificationTemplate>> sent = new AtomicReference<>();
        when(templates.selectPage(any(), eq("tenant-a"), eq("PAID"), eq(1))).thenAnswer(invocation -> {
            Page<NailNotificationTemplate> page = invocation.getArgument(0);
            sent.set(page);
            page.setRecords(List.of(template(31L)));
            page.setTotal(4L);
            return page;
        });

        TableDataInfo<NailNotificationTemplate> result = service()
            .list("tenant-a", "PAID", true, new PageQuery(5, 2));

        assertEquals(2, sent.get().getCurrent());
        assertEquals(5, sent.get().getSize());
        assertEquals(4L, result.getTotal());
        assertEquals(31L, result.getRows().get(0).getId());
        verify(templates).selectPage(any(), eq("tenant-a"), eq("PAID"), eq(1));
    }

    /** 未传的过滤条件保持"不过滤"（null），不会被写成默认值。 */
    @Test
    void listLeavesMissingFiltersUnset() {
        when(templates.selectPage(any(), eq("tenant-a"), isNull(), isNull())).thenReturn(new Page<>());

        service().list("tenant-a", null, null, new PageQuery(20, 1));

        verify(templates).selectPage(any(), eq("tenant-a"), isNull(), isNull());
    }

    @Test
    void disabledFilterIsMappedToZero() {
        when(templates.selectPage(any(), eq("tenant-a"), isNull(), eq(0))).thenReturn(new Page<>());

        service().list("tenant-a", null, false, new PageQuery(20, 1));

        verify(templates).selectPage(any(), eq("tenant-a"), isNull(), eq(0));
    }

    @Test
    void listDoesNotClampThePageSize() {
        AtomicReference<Page<NailNotificationTemplate>> sent = new AtomicReference<>();
        when(templates.selectPage(any(), eq("tenant-a"), isNull(), isNull())).thenAnswer(invocation -> {
            Page<NailNotificationTemplate> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service().list("tenant-a", null, null, new PageQuery(500, 1));

        assertEquals(500, sent.get().getSize());
    }

    /** 缺省 pageSize 时回落到改造前的默认 100，不会退化成 PageQuery 默认的"查全部"。 */
    @Test
    void listUsesLegacyDefaultSizeWhenPageSizeOmitted() {
        AtomicReference<Page<NailNotificationTemplate>> sent = new AtomicReference<>();
        when(templates.selectPage(any(), eq("tenant-a"), isNull(), isNull())).thenAnswer(invocation -> {
            Page<NailNotificationTemplate> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service().list("tenant-a", null, null, new PageQuery(null, 1));

        assertEquals(100, sent.get().getSize());
    }

    private NotificationTemplateService service() {
        return new NotificationTemplateService(templates, json);
    }

    private static NailNotificationTemplate template(long id) {
        NailNotificationTemplate template = new NailNotificationTemplate();
        template.setId(id);
        template.setTenantId("tenant-a");
        template.setTemplateCode("ORDER_PAID");
        return template;
    }
}