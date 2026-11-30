package org.ruoyi.nail.creation.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.nail.creation.domain.CreationTask;
import org.ruoyi.nail.creation.dto.CreationTaskQuery;
import org.ruoyi.nail.creation.mapper.CreationResultMapper;
import org.ruoyi.nail.creation.mapper.CreationTaskMapper;
import org.ruoyi.nail.creation.media.CreationMediaStorage;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class CreationTaskQueryServiceTest {

    @Mock
    private CreationTaskMapper taskMapper;
    @Mock
    private CreationResultMapper resultMapper;
    @Mock
    private CreationMediaStorage mediaStorage;

    @BeforeAll
    static void initializeMybatisMetadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
            new MybatisConfiguration(), "creationTaskQueryTest");
        assistant.setCurrentNamespace("creationTaskQueryTest");
        TableInfoHelper.initTableInfo(assistant, CreationTask.class);
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void taskLookupAlwaysScopesByTenantAndTaskId() {
        CreationTaskQueryService service = new CreationTaskQueryService(taskMapper, resultMapper, mediaStorage);
        ArgumentCaptor<Wrapper> wrapper = ArgumentCaptor.forClass(Wrapper.class);
        when(taskMapper.selectOne(wrapper.capture(), eq(false))).thenReturn(null);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.getTask("tenant-a", 42L));

        assertEquals(NailErrorCode.CREATION_TASK_NOT_FOUND, error.getErrorCode());
        AbstractWrapper<?, ?, ?> query = (AbstractWrapper<?, ?, ?>) wrapper.getValue();
        query.getSqlSegment();
        assertTrue(query.getParamNameValuePairs().containsValue("tenant-a"));
        assertTrue(query.getParamNameValuePairs().containsValue(42L));
        verify(taskMapper).selectOne(wrapper.getValue(), false);
    }

    /** 缺省 pageSize 时回落 20 条，避免 PageQuery 默认的"查全部"；显式 pageSize 原样透传。 */
    @Test
    void listFallsBackToDefaultPageSizeWhenOmittedAndKeepsExplicitSize() {
        CreationTaskQueryService service = new CreationTaskQueryService(taskMapper, resultMapper, mediaStorage);
        AtomicReference<Page<CreationTask>> sent = new AtomicReference<>();
        when(taskMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<CreationTask> page = invocation.getArgument(0);
            sent.set(page);
            return page;
        });

        service.listTasks("tenant-a", new CreationTaskQuery(), new PageQuery(null, 1));
        assertEquals(20, sent.get().getSize());

        service.listTasks("tenant-a", new CreationTaskQuery(), new PageQuery(50, 1));
        assertEquals(50, sent.get().getSize());
    }
}
