package org.ruoyi.nail.touch.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.nail.touch.domain.NailTouchTask;
import org.ruoyi.nail.touch.domain.NailTouchTaskTransition;
import org.ruoyi.nail.touch.dto.TouchTaskQuery;
import org.ruoyi.nail.touch.lock.TouchTaskLockExecutor;
import org.ruoyi.nail.touch.mapper.NailTouchTaskMapper;
import org.ruoyi.nail.touch.mapper.NailTouchTaskTransitionMapper;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class TouchTaskServiceTest {
    private static final String RETRY_REQUEST = "touch-retry-0001";

    @Mock private NailTouchTaskMapper taskMapper;
    @Mock private NailTouchTaskTransitionMapper transitionMapper;
    @Mock private TenantFeatureGuard featureGuard;
    @Mock private NailOperatorProvider operatorProvider;
    @Mock private TouchTaskLockExecutor lockExecutor;

    private TouchTaskService service;

    @BeforeAll
    static void metadata() {
        init(NailTouchTask.class, "touchServiceTask");
        init(NailTouchTaskTransition.class, "touchServiceTransition");
    }

    @BeforeEach
    void setUp() {
        when(featureGuard.requireFeature("nail.touch")).thenReturn("tenant-a");
        // 列表类用例不经过锁执行器，宽限该桩避免严格模式把未使用桩判为失败
        lenient().when(lockExecutor.execute(anyString(), any())).thenAnswer(invocation ->
            ((Supplier<?>) invocation.getArgument(1)).get());
        service = new TouchTaskService(taskMapper, transitionMapper, featureGuard, operatorProvider, lockExecutor);
    }

    @Test
    void retryResetsFailedTaskAndAuditsRequest() {
        NailTouchTask failed = task("FAILED");
        NailTouchTask pending = task("PENDING");
        when(taskMapper.selectOne(any(), eq(false))).thenReturn(failed, pending);
        when(taskMapper.retryFailedTask(eq("tenant-a"), eq(100L), any())).thenReturn(1);
        when(operatorProvider.currentUserId()).thenReturn(7L);

        assertEquals("PENDING", service.retry(100L, RETRY_REQUEST).getStatus());

        verify(taskMapper).retryFailedTask(eq("tenant-a"), eq(100L), any());
        verify(transitionMapper).insert(any(NailTouchTaskTransition.class));
    }

    @Test
    void sameRequestWithDifferentActionIsRejected() {
        NailTouchTaskTransition existing = new NailTouchTaskTransition();
        existing.setTenantId("tenant-a");
        existing.setTaskId(100L);
        existing.setRequestId(RETRY_REQUEST);
        existing.setOperation("CANCEL");
        existing.setRequestHash(TouchRequestHasher.action(100L, "CANCEL", "reason"));
        when(transitionMapper.selectOne(any(), eq(false))).thenReturn(existing);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.retry(100L, RETRY_REQUEST));

        assertEquals(NailErrorCode.TOUCH_REQUEST_CONFLICT, error.getErrorCode());
    }

    /** 缺省 pageSize 时回落 20 条，避免 PageQuery 默认的"查全部"；显式 pageSize 原样透传。 */
    @Test
    void listFallsBackToDefaultPageSizeWhenOmittedAndKeepsExplicitSize() {
        AtomicReference<Page<NailTouchTask>> sent = new AtomicReference<>();
        when(taskMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<NailTouchTask> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service.list(new TouchTaskQuery(), new PageQuery(null, 1));
        assertEquals(20, sent.get().getSize());

        service.list(new TouchTaskQuery(), new PageQuery(100, 1));
        assertEquals(100, sent.get().getSize());
    }

    private static NailTouchTask task(String status) {
        NailTouchTask task = new NailTouchTask();
        task.setId(100L);
        task.setTenantId("tenant-a");
        task.setStatus(status);
        task.setAttemptCount(3);
        task.setMaxAttempts(3);
        return task;
    }

    private static void init(Class<?> type, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, type);
    }
}
