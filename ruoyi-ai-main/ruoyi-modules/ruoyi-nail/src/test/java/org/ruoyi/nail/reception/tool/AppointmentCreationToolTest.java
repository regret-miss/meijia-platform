package org.ruoyi.nail.reception.tool;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.booking.dto.AppointmentVo;
import org.ruoyi.nail.booking.dto.CreateAppointmentRequest;
import org.ruoyi.nail.booking.service.AppointmentService;
import org.ruoyi.nail.reception.config.ReceptionProperties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
class AppointmentCreationToolTest {

    /** 关闭自动预约时，工具连创建都不允许发生，更不能出现已确认预约；结果是"需人工确认"而非失败。 */
    @Test
    void autoAppointmentDisabledNeverCreatesOrConfirms() {
        AppointmentService appointmentService = mock(AppointmentService.class);
        AppointmentCreationTool tool = new AppointmentCreationTool(appointmentService,
            new ReceptionProperties());

        ReceptionToolResult result = tool.execute(ReceptionToolRequest.appointment("tenant-a", 1L, 2L,
            3L, 4L, "备注", "draft-book-0000000000000000"));

        assertTrue(result.manualConfirmationRequired(), "开关关闭必须回报人工确认语义，供调用方转人工");
        assertNull(result.resourceId());
        assertTrue(result.content().contains("人工确认"));
        verify(appointmentService, never()).createWithWaitlistFallback(any(), any());
        verify(appointmentService, never()).confirm(any(), any());
    }

    /** 开启开关后只登记待确认预约；确认必须留给人工确认后的领域服务。 */
    @Test
    void autoAppointmentEnabledCreatesPendingButNeverConfirms() {
        AppointmentService appointmentService = mock(AppointmentService.class);
        AppointmentVo pending = AppointmentVo.builder().id(88L).status("PENDING_CONFIRM").build();
        when(appointmentService.createWithWaitlistFallback(eq("draft-book-0000000000000000-create"),
            any(CreateAppointmentRequest.class)))
            .thenReturn(new AppointmentService.AppointmentOutcome(true, pending, null));
        ReceptionProperties properties = new ReceptionProperties();
        properties.setAutoAppointmentEnabled(true);
        AppointmentCreationTool tool = new AppointmentCreationTool(appointmentService, properties);

        ReceptionToolResult result = tool.execute(ReceptionToolRequest.appointment("tenant-a", 1L, 2L,
            3L, 4L, "备注", "draft-book-0000000000000000"));

        assertEquals(88L, result.resourceId());
        assertFalse(result.manualConfirmationRequired());
        verify(appointmentService, never()).confirm(any(), any());
    }

    @Test
    void fallsBackToWaitlistWhenSlotFull() {
        AppointmentService appointmentService = mock(AppointmentService.class);
        when(appointmentService.createWithWaitlistFallback(any(), any(CreateAppointmentRequest.class)))
            .thenReturn(new AppointmentService.AppointmentOutcome(false, null, null));
        ReceptionProperties properties = new ReceptionProperties();
        properties.setAutoAppointmentEnabled(true);
        AppointmentCreationTool tool = new AppointmentCreationTool(appointmentService, properties);

        ReceptionToolResult result = tool.execute(ReceptionToolRequest.appointment("tenant-a", 1L, 2L,
            3L, 4L, "备注", "draft-book-0000000000000001"));

        assertNull(result.resourceId());
        assertEquals("该时段已约满，已为您登记候补，有空位会第一时间通知您。", result.content());
        verify(appointmentService, never()).confirm(any(), any());
    }
}