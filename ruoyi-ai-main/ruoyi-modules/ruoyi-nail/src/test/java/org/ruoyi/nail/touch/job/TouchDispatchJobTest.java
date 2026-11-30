package org.ruoyi.nail.touch.job;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.touch.config.TouchProperties;
import org.ruoyi.nail.touch.domain.NailTouchTask;
import org.ruoyi.nail.touch.gateway.TouchDeliveryCommand;
import org.ruoyi.nail.touch.gateway.TouchDeliveryGatewayRouter;
import org.ruoyi.nail.touch.mapper.NailTouchTaskMapper;

import java.time.Duration;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class TouchDispatchJobTest {
    @Mock private NailTouchTaskMapper taskMapper;
    @Mock private TouchDeliveryGatewayRouter gatewayRouter;

    private TouchDispatchJob job;

    @BeforeAll
    static void metadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "touchDispatch");
        assistant.setCurrentNamespace("touchDispatch");
        TableInfoHelper.initTableInfo(assistant, NailTouchTask.class);
    }

    @BeforeEach
    void setUp() {
        TouchProperties properties = new TouchProperties();
        properties.setEnabled(true);
        properties.setSendingTimeout(Duration.ofMinutes(5));
        properties.setDispatchBatchSize(20);
        properties.setMaxAttempts(3);
        job = new TouchDispatchJob(taskMapper, gatewayRouter, properties);
    }

    @Test
    void successfulClaimDeliversAndMarksTask() {
        NailTouchTask candidate = task("PENDING", 0, 3);
        NailTouchTask claimed = task("SENDING", 1, 3);
        when(taskMapper.selectDispatchCandidates(any(), any(), eq(20))).thenReturn(List.of(candidate));
        when(taskMapper.claimForSending(eq("tenant-a"), eq(100L), any())).thenReturn(1);
        when(taskMapper.selectOne(any(), eq(false))).thenReturn(claimed);
        when(taskMapper.markDelivered(eq("tenant-a"), eq(100L), any())).thenReturn(1);

        job.dispatchDueTasks();

        verify(gatewayRouter).deliver(any(TouchDeliveryCommand.class));
        verify(taskMapper).markDelivered(eq("tenant-a"), eq(100L), any());
        verify(taskMapper, never()).markFailed(any(), any(), any(), any(), any());
    }

    @Test
    void firstFailureUsesOneMinuteBackoff() {
        NailTouchTask candidate = task("PENDING", 0, 3);
        NailTouchTask claimed = task("SENDING", 1, 3);
        when(taskMapper.selectDispatchCandidates(any(), any(), eq(20))).thenReturn(List.of(candidate));
        when(taskMapper.claimForSending(eq("tenant-a"), eq(100L), any())).thenReturn(1);
        when(taskMapper.selectOne(any(), eq(false))).thenReturn(claimed);
        when(taskMapper.markFailed(any(), any(), any(), any(), any())).thenReturn(1);
        doThrow(new IllegalStateException("token=secret https://provider.invalid"))
            .when(gatewayRouter).deliver(any());

        long before = System.currentTimeMillis();
        job.dispatchDueTasks();

        ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Date> next = ArgumentCaptor.forClass(Date.class);
        verify(taskMapper).markFailed(eq("tenant-a"), eq(100L), reason.capture(), next.capture(), any());
        assertTrue(reason.getValue().contains("[REDACTED]"));
        assertTrue(next.getValue().getTime() >= before + Duration.ofSeconds(59).toMillis());
    }

    @Test
    void thirdFailureIsTerminal() {
        NailTouchTask candidate = task("FAILED", 2, 3);
        NailTouchTask claimed = task("SENDING", 3, 3);
        when(taskMapper.selectDispatchCandidates(any(), any(), eq(20))).thenReturn(List.of(candidate));
        when(taskMapper.claimForSending(eq("tenant-a"), eq(100L), any())).thenReturn(1);
        when(taskMapper.selectOne(any(), eq(false))).thenReturn(claimed);
        when(taskMapper.markFailed(any(), any(), any(), any(), any())).thenReturn(1);
        doThrow(new IllegalStateException("channel unavailable")).when(gatewayRouter).deliver(any());

        job.dispatchDueTasks();

        ArgumentCaptor<Date> next = ArgumentCaptor.forClass(Date.class);
        verify(taskMapper).markFailed(eq("tenant-a"), eq(100L), any(), next.capture(), any());
        assertNull(next.getValue());
        assertEquals(Duration.ofMinutes(30), TouchDispatchJob.retryDelay(3));
    }

    private static NailTouchTask task(String status, int attempts, int maxAttempts) {
        NailTouchTask task = new NailTouchTask();
        task.setId(100L);
        task.setTenantId("tenant-a");
        task.setIdempotencyKey("appointment:10:24h");
        task.setCustomerId(12L);
        task.setChannelCode("WECOM");
        task.setTaskType("APPOINTMENT_24H");
        task.setPayloadJson("{}");
        task.setStatus(status);
        task.setAttemptCount(attempts);
        task.setMaxAttempts(maxAttempts);
        return task;
    }
}

