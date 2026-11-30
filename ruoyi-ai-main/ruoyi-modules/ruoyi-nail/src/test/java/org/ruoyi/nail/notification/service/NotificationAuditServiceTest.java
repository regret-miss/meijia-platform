package org.ruoyi.nail.notification.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.notification.domain.NailNotification;
import org.ruoyi.nail.notification.domain.NailNotificationDelivery;
import org.ruoyi.nail.notification.mapper.NailNotificationMapper;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 通知审计：消费者/业务类型/渠道/状态过滤保留，分页参数透传，total 回给前端。 */
@Tag("dev")
@ExtendWith(MockitoExtension.class)
class NotificationAuditServiceTest {

    @Mock
    private NailNotificationMapper notifications;

    @Test
    void notificationsKeepFiltersAndPassPageWithTotal() {
        AtomicReference<Page<NailNotification>> sent = new AtomicReference<>();
        when(notifications.selectPageByTenant(any(), eq("tenant-a"), eq(9001L), eq("ORDER")))
            .thenAnswer(invocation -> {
                Page<NailNotification> page = invocation.getArgument(0);
                sent.set(page);
                page.setRecords(List.of(notification(41L)));
                page.setTotal(9L);
                return page;
            });

        TableDataInfo<NailNotification> result = new NotificationAuditService(notifications)
            .listNotifications("tenant-a", 9001L, "ORDER", new PageQuery(50, 2));

        assertEquals(2, sent.get().getCurrent());
        assertEquals(50, sent.get().getSize());
        assertEquals(9L, result.getTotal());
        assertEquals(41L, result.getRows().get(0).getId());
        verify(notifications).selectPageByTenant(any(), eq("tenant-a"), eq(9001L), eq("ORDER"));
    }

    /** 空白过滤条件归一成 null（"不过滤"），不会被拼成空字符串条件。 */
    @Test
    void blankNotificationFiltersBecomeUnset() {
        when(notifications.selectPageByTenant(any(), eq("tenant-a"), isNull(), isNull())).thenReturn(new Page<>());

        new NotificationAuditService(notifications)
            .listNotifications("tenant-a", null, "  ", new PageQuery(50, 1));

        verify(notifications).selectPageByTenant(any(), eq("tenant-a"), isNull(), isNull());
    }

    @Test
    void deliveriesKeepFiltersAndPassPageWithTotal() {
        AtomicReference<Page<NailNotificationDelivery>> sent = new AtomicReference<>();
        when(notifications.selectPageDeliveries(any(), eq("tenant-a"), eq("SMS"), eq("FAILED"), eq(77L)))
            .thenAnswer(invocation -> {
                Page<NailNotificationDelivery> page = invocation.getArgument(0);
                sent.set(page);
                page.setRecords(List.of(delivery(51L)));
                page.setTotal(2L);
                return page;
            });

        TableDataInfo<NailNotificationDelivery> result = new NotificationAuditService(notifications)
            .listDeliveries("tenant-a", "SMS", "FAILED", 77L, new PageQuery(10, 1));

        assertEquals(1, sent.get().getCurrent());
        assertEquals(10, sent.get().getSize());
        assertEquals(2L, result.getTotal());
        assertEquals(51L, result.getRows().get(0).getId());
        verify(notifications).selectPageDeliveries(any(), eq("tenant-a"), eq("SMS"), eq("FAILED"), eq(77L));
    }

    @Test
    void blankDeliveryFiltersBecomeUnset() {
        when(notifications.selectPageDeliveries(any(), eq("tenant-a"), isNull(), isNull(), isNull()))
            .thenReturn(new Page<>());

        new NotificationAuditService(notifications)
            .listDeliveries("tenant-a", "", " ", null, new PageQuery(50, 1));

        verify(notifications).selectPageDeliveries(any(), eq("tenant-a"), isNull(), isNull(), isNull());
    }

    /** 缺省 pageSize 时回落到改造前的默认 50，不会退化成 PageQuery 默认的"查全部"。 */
    @Test
    void notificationsUseLegacyDefaultSizeWhenPageSizeOmitted() {
        AtomicReference<Page<NailNotification>> sent = new AtomicReference<>();
        when(notifications.selectPageByTenant(any(), eq("tenant-a"), isNull(), isNull())).thenAnswer(invocation -> {
            Page<NailNotification> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        new NotificationAuditService(notifications)
            .listNotifications("tenant-a", null, null, new PageQuery(null, 1));

        assertEquals(50, sent.get().getSize());
    }

    /** 缺省 pageSize 时回落到改造前的默认 50，不会退化成 PageQuery 默认的"查全部"。 */
    @Test
    void deliveriesUseLegacyDefaultSizeWhenPageSizeOmitted() {
        AtomicReference<Page<NailNotificationDelivery>> sent = new AtomicReference<>();
        when(notifications.selectPageDeliveries(any(), eq("tenant-a"), isNull(), isNull(), isNull()))
            .thenAnswer(invocation -> {
                Page<NailNotificationDelivery> page = invocation.getArgument(0);
                sent.set(page);
                return page;
            });

        new NotificationAuditService(notifications)
            .listDeliveries("tenant-a", null, null, null, new PageQuery(null, 1));

        assertEquals(50, sent.get().getSize());
    }

    private static NailNotification notification(long id) {
        NailNotification notification = new NailNotification();
        notification.setId(id);
        notification.setTenantId("tenant-a");
        return notification;
    }

    private static NailNotificationDelivery delivery(long id) {
        NailNotificationDelivery delivery = new NailNotificationDelivery();
        delivery.setId(id);
        delivery.setTenantId("tenant-a");
        delivery.setChannel("SMS");
        delivery.setStatus("FAILED");
        return delivery;
    }
}