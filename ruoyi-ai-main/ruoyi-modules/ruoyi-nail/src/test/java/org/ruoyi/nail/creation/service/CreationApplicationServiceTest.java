package org.ruoyi.nail.creation.service;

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
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.common.satoken.utils.LoginHelper;
import org.ruoyi.nail.catalog.domain.NailStyleAsset;
import org.ruoyi.nail.catalog.mapper.NailStyleAssetMapper;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.domain.CreationReference;
import org.ruoyi.nail.creation.domain.CreationTask;
import org.ruoyi.nail.creation.domain.StyleReference;
import org.ruoyi.nail.creation.domain.enums.CreationTaskStatus;
import org.ruoyi.nail.creation.domain.enums.CreationTaskType;
import org.ruoyi.nail.creation.domain.enums.CreativeMode;
import org.ruoyi.nail.creation.dto.CreateCreationTaskRequest;
import org.ruoyi.nail.creation.dto.CreationTaskVo;
import org.ruoyi.nail.creation.mapper.CreationTaskMapper;
import org.ruoyi.nail.creation.mapper.StyleReferenceMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class CreationApplicationServiceTest {

    private static final String REQUEST_ID = "req_20260831_0001";

    @Mock
    private CreationTaskMapper taskMapper;
    @Mock
    private NailStyleAssetMapper styleAssetMapper;
    @Mock
    private StyleReferenceMapper styleReferenceMapper;
    @Mock
    private CreationPersistenceService persistenceService;
    @Mock
    private CreationTaskQueryService queryService;
    @Mock
    private CreationTaskDispatcher dispatcher;
    @Mock
    private TenantFeatureGuard featureGuard;

    private CreationProperties properties;
    private CreationApplicationService service;

    @BeforeAll
    static void initializeMybatisMetadata() {
        initTableInfo(CreationTask.class, "creationApplicationTaskTest");
        initTableInfo(NailStyleAsset.class, "creationApplicationAssetTest");
        initTableInfo(StyleReference.class, "creationApplicationStyleReferenceTest");
    }

    @BeforeEach
    void setUp() {
        properties = new CreationProperties();
        properties.setEnabled(true);
        when(featureGuard.requireFeature("nail.creation")).thenReturn("tenant-a");
        service = new CreationApplicationService(taskMapper,
            new org.ruoyi.nail.creation.service.CreationPromptCompiler(properties), styleAssetMapper,
            styleReferenceMapper, persistenceService, queryService, dispatcher, featureGuard, properties);
    }

    @Test
    void sameRequestIdAndPayloadReturnsOriginalTask() {
        CreateCreationTaskRequest request = request(CreationTaskType.TEXT_TO_IMAGE);
        CreationTask existing = new CreationTask();
        existing.setId(101L);
        existing.setRequestHash(CreationRequestHasher.hash(request));
        CreationTaskVo expected = CreationTaskVo.builder().id(101L).build();
        when(taskMapper.selectOne(any(), eq(false))).thenReturn(existing);
        when(queryService.getTask("tenant-a", 101L)).thenReturn(expected);

        CreationTaskVo actual = service.createTask(REQUEST_ID, request);

        assertSame(expected, actual);
        verify(taskMapper, never()).selectCount(any());
        verify(persistenceService, never()).insertTask(any(), any());
        verify(dispatcher, never()).dispatch(any(), any());
    }

    @Test
    void sameRequestIdAndDifferentPayloadIsRejected() {
        CreationTask existing = new CreationTask();
        existing.setId(101L);
        existing.setRequestHash("different-hash");
        when(taskMapper.selectOne(any(), eq(false))).thenReturn(existing);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.createTask(REQUEST_ID, request(CreationTaskType.TEXT_TO_IMAGE)));

        assertEquals(NailErrorCode.REQUEST_ID_CONFLICT, error.getErrorCode());
        verify(persistenceService, never()).insertTask(any(), any());
    }

    @Test
    void fullTenantQueueRejectsBeforeCreatingTask() {
        stubAvailableRequestId();
        when(taskMapper.selectCount(any())).thenReturn((long) properties.getQueueMaxPerTenant());

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.createTask(REQUEST_ID, request(CreationTaskType.TEXT_TO_IMAGE)));

        assertEquals(NailErrorCode.CREATION_QUEUE_FULL, error.getErrorCode());
        verify(persistenceService, never()).insertTask(any(), any());
    }

    @Test
    void imageToImageRequiresReferenceAsset() {
        stubAvailableQueueSlot();

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.createTask(REQUEST_ID, request(CreationTaskType.IMAGE_TO_IMAGE)));

        assertEquals(NailErrorCode.CREATION_INPUT_INVALID, error.getErrorCode());
        verify(persistenceService, never()).insertTask(any(), any());
    }

    @Test
    void unauthorizedReferenceAssetIsRejected() {
        stubAvailableQueueSlot();
        CreateCreationTaskRequest request = request(CreationTaskType.IMAGE_TO_IMAGE);
        request.setReferenceAssetId(55L);
        NailStyleAsset asset = new NailStyleAsset();
        asset.setId(55L);
        asset.setAiUsable(true);
        asset.setCopyrightStatus("UNKNOWN");
        when(styleAssetMapper.selectOne(any(), eq(false))).thenReturn(asset);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.createTask(REQUEST_ID, request));

        assertEquals(NailErrorCode.CREATION_INPUT_INVALID, error.getErrorCode());
        verify(persistenceService, never()).insertTask(any(), any());
    }

    @Test
    void validReferenceIsSnapshottedAndTaskIsDispatched() {
        stubAvailableQueueSlot();
        CreateCreationTaskRequest request = request(CreationTaskType.IMAGE_TO_IMAGE);
        request.setReferenceAssetId(55L);
        NailStyleAsset asset = new NailStyleAsset();
        asset.setId(55L);
        asset.setObjectKey("tenant/tenant-a/style/55.png");
        asset.setAiUsable(true);
        asset.setCopyrightStatus("AUTHORIZED");
        when(styleAssetMapper.selectOne(any(), eq(false))).thenReturn(asset);
        doAnswer(invocation -> {
            CreationTask task = invocation.getArgument(0);
            task.setId(202L);
            return null;
        }).when(persistenceService).insertTask(any(), any());
        CreationTaskVo expected = CreationTaskVo.builder().id(202L).build();
        when(queryService.getTask("tenant-a", 202L)).thenReturn(expected);

        try (MockedStatic<LoginHelper> login = mockStatic(LoginHelper.class)) {
            login.when(LoginHelper::getUserId).thenReturn(7L);
            assertSame(expected, service.createTask(REQUEST_ID, request));
        }

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<CreationReference>> references = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<CreationTask> task = ArgumentCaptor.forClass(CreationTask.class);
        verify(persistenceService).insertTask(task.capture(), references.capture());
        assertEquals("tenant-a", task.getValue().getTenantId());
        assertEquals(7L, task.getValue().getOperatorId());
        assertEquals(CreationTaskStatus.QUEUED.name(), task.getValue().getStatus());
        assertEquals(1, references.getValue().size());
        assertEquals("tenant/tenant-a/style/55.png", references.getValue().get(0).getObjectKeySnapshot());
        assertEquals("AUTHORIZED", references.getValue().get(0).getCopyrightStatusSnapshot());
        verify(dispatcher).dispatch("tenant-a", 202L);
    }

    private void stubAvailableRequestId() {
        when(taskMapper.selectOne(any(), eq(false))).thenReturn(null);
    }

    @Test
    void singleNailTaskRecordsCompiledRevisionBeforeDispatch() {
        stubAvailableQueueSlot();
        properties.setPromptTemplateVersion("custom-template");
        CreateCreationTaskRequest request = request(CreationTaskType.TEXT_TO_IMAGE);
        request.setCreativeMode(CreativeMode.SINGLE_NAIL);
        doAnswer(invocation -> {
            CreationTask task = invocation.getArgument(0);
            task.setId(203L);
            return null;
        }).when(persistenceService).insertTask(any(), any());
        when(queryService.getTask("tenant-a", 203L)).thenReturn(CreationTaskVo.builder().id(203L).build());

        try (MockedStatic<LoginHelper> login = mockStatic(LoginHelper.class)) {
            login.when(LoginHelper::getUserId).thenReturn(7L);
            service.createTask(REQUEST_ID, request);
        }

        ArgumentCaptor<CreationTask> task = ArgumentCaptor.forClass(CreationTask.class);
        verify(persistenceService).insertTask(task.capture(), any());
        assertEquals("custom-template-single-nail-v2", task.getValue().getPromptTemplateVersion());
        assertTrue(task.getValue().getPromptCompiled().contains("approximately 90 percent"));
        assertEquals(request.getPrompt(), task.getValue().getPromptRaw());
        verify(dispatcher).dispatch("tenant-a", 203L);
    }

    private void stubAvailableQueueSlot() {
        stubAvailableRequestId();
        when(taskMapper.selectCount(any())).thenReturn(0L);
    }

    private static CreateCreationTaskRequest request(CreationTaskType taskType) {
        CreateCreationTaskRequest request = new CreateCreationTaskRequest();
        request.setTaskType(taskType);
        request.setTitle("春日款式");
        request.setPrompt("春日法式美甲");
        return request;
    }

    private static void initTableInfo(Class<?> entityType, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, entityType);
    }
}
