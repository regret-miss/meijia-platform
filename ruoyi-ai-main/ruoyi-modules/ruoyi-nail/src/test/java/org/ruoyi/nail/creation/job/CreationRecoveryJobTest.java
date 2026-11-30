package org.ruoyi.nail.creation.job;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.domain.CreationTask;
import org.ruoyi.nail.creation.mapper.CreationTaskMapper;
import org.ruoyi.nail.creation.service.CreationTaskDispatcher;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class CreationRecoveryJobTest {

    @Mock
    private CreationTaskMapper taskMapper;
    @Mock
    private CreationTaskDispatcher dispatcher;

    private CreationProperties properties;
    private CreationRecoveryJob recoveryJob;

    @BeforeEach
    void setUp() {
        properties = new CreationProperties();
        properties.setRetryMax(2);
        recoveryJob = new CreationRecoveryJob(taskMapper, dispatcher, properties);
    }

    @Test
    void staleTaskWithinRetryBudgetIsRequeuedAndDispatched() {
        CreationTask task = task();
        when(taskMapper.requeueStaleTask(eq("tenant-a"), eq(99L), any(), eq(2), any())).thenReturn(1);

        ReflectionTestUtils.invokeMethod(recoveryJob, "recoverTask", task, new Date(1L), new Date(2L));

        verify(dispatcher).dispatch("tenant-a", 99L);
        verify(taskMapper, never()).failExhaustedStaleTask(any(), any(), any(), eq(2), any());
    }

    @Test
    void staleTaskWithExhaustedRetryBudgetIsFailed() {
        CreationTask task = task();
        when(taskMapper.requeueStaleTask(eq("tenant-a"), eq(99L), any(), eq(2), any())).thenReturn(0);

        ReflectionTestUtils.invokeMethod(recoveryJob, "recoverTask", task, new Date(1L), new Date(2L));

        verify(taskMapper).failExhaustedStaleTask(eq("tenant-a"), eq(99L), any(), eq(2), any());
        verify(dispatcher, never()).dispatch(any(), any());
    }

    private static CreationTask task() {
        CreationTask task = new CreationTask();
        task.setId(99L);
        task.setTenantId("tenant-a");
        task.setStatus("RUNNING");
        return task;
    }
}
