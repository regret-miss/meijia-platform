package org.ruoyi.nail.creation.job;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.domain.CreationReference;
import org.ruoyi.nail.creation.domain.CreationResult;
import org.ruoyi.nail.creation.domain.CreationTask;
import org.ruoyi.nail.creation.domain.enums.CreationTaskStatus;
import org.ruoyi.nail.creation.mapper.CreationReferenceMapper;
import org.ruoyi.nail.creation.mapper.CreationResultMapper;
import org.ruoyi.nail.creation.mapper.CreationTaskMapper;
import org.ruoyi.nail.creation.media.CreationMediaStorage;
import org.ruoyi.nail.creation.media.StoredCreationMedia;
import org.ruoyi.nail.creation.provider.GeneratedImage;
import org.ruoyi.nail.creation.provider.GenerationCommand;
import org.ruoyi.nail.creation.provider.ImageGenerationProvider;
import org.ruoyi.nail.creation.provider.MockImageGenerationProvider;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class CreationGenerationWorkerTest {

    @Mock
    private CreationTaskMapper taskMapper;
    @Mock
    private CreationResultMapper resultMapper;
    @Mock
    private CreationReferenceMapper referenceMapper;
    @Mock
    private CreationMediaStorage mediaStorage;

    private CreationProperties properties;

    @BeforeAll
    static void initializeMybatisMetadata() {
        initTableInfo(CreationTask.class, "creationTaskTest");
        initTableInfo(CreationResult.class, "creationResultTest");
        initTableInfo(CreationReference.class, "creationReferenceTest");
    }

    @BeforeEach
    void setUp() {
        properties = new CreationProperties();
    }

    @Test
    void successPersistsEveryOutputAndCompletesTask() {
        run(CreationProperties.MockMode.SUCCESS);

        verify(resultMapper, times(2)).insert(any(CreationResult.class));
        assertFinalStatus(CreationTaskStatus.SUCCEEDED);
    }

    @Test
    void partialPersistsAvailableOutputAndMarksPartial() {
        run(CreationProperties.MockMode.PARTIAL);

        verify(resultMapper, times(1)).insert(any(CreationResult.class));
        assertFinalStatus(CreationTaskStatus.PARTIAL_SUCCEEDED);
    }

    @Test
    void failurePersistsNoOutputAndMarksFailed() {
        run(CreationProperties.MockMode.FAILURE);

        verify(resultMapper, times(0)).insert(any(CreationResult.class));
        assertFinalStatus(CreationTaskStatus.FAILED);
    }

    @Test
    void errorMessagesRemoveSecretsAndUrls() {
        String sanitized = CreationGenerationWorker.safeMessage(
            "token=secret https://provider.example/path?apiKey=secret");

        assertTrue(sanitized.contains("[REDACTED]"));
        assertTrue(sanitized.contains("[URL_REDACTED]"));
    }

    @Test
    void workerLoadsReferenceImagesAndForwardsDataUrisToProvider() {
        byte[] png = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        CreationReference ref = new CreationReference();
        ref.setId(9L);
        ref.setTenantId("tenant-a");
        ref.setTaskId(100L);
        ref.setObjectKeySnapshot("tenant/tenant-a/ref.png");
        ref.setSort(0);

        CreationTask singleOutputTask = task();
        singleOutputTask.setOutputCount(1);
        when(taskMapper.claimQueuedTask(anyString(), anyLong(), any())).thenReturn(1);
        when(taskMapper.selectOne(any(), org.mockito.ArgumentMatchers.eq(false))).thenReturn(singleOutputTask);
        when(resultMapper.selectList(any())).thenReturn(List.of());
        when(referenceMapper.selectList(any())).thenReturn(List.of(ref));
        when(mediaStorage.readResult("tenant/tenant-a/ref.png", 8L * 1024 * 1024)).thenReturn(png);
        when(mediaStorage.storeResult(anyString(), anyLong(), anyLong(), any()))
            .thenReturn(new StoredCreationMedia("tenant/tenant-a/out.png", ""));

        AtomicReference<GenerationCommand> captured = new AtomicReference<>();
        ImageGenerationProvider spyProvider = new ImageGenerationProvider() {
            @Override
            public String providerCode() {
                return "mock";
            }

            @Override
            public GeneratedImage generate(GenerationCommand command) {
                captured.set(command);
                return new GeneratedImage(png, "image/png", 1, 1);
            }
        };

        CreationGenerationWorker worker = new CreationGenerationWorker(
            taskMapper, resultMapper, referenceMapper, List.of(spyProvider), mediaStorage, properties,
            new org.ruoyi.nail.creation.media.CreationImagePostProcessor(), List.of());
        ReflectionTestUtils.invokeMethod(worker, "executeClaimed", "tenant-a", 100L);

        assertEquals(1, captured.get().referenceDataUris().size());
        assertTrue(captured.get().referenceDataUris().get(0).startsWith("data:image/png;base64,"));
        assertFinalStatus(CreationTaskStatus.SUCCEEDED);
    }

    private void run(CreationProperties.MockMode mode) {
        properties.setMockMode(mode);
        when(taskMapper.claimQueuedTask(anyString(), anyLong(), any())).thenReturn(1);
        when(resultMapper.selectList(any())).thenReturn(List.of());
        if (mode != CreationProperties.MockMode.FAILURE) {
            when(mediaStorage.storeResult(anyString(), anyLong(), anyLong(), any()))
                .thenAnswer(invocation -> new StoredCreationMedia("tenant/tenant-a/result.png", ""));
        }
        ImageGenerationProvider provider = new MockImageGenerationProvider(properties);
        CreationTask task = task();
        when(taskMapper.selectOne(any(), org.mockito.ArgumentMatchers.eq(false))).thenReturn(task);
        CreationGenerationWorker worker = new CreationGenerationWorker(
            taskMapper, resultMapper, List.of(provider), mediaStorage, properties,
            new org.ruoyi.nail.creation.media.CreationImagePostProcessor(), List.of());

        ReflectionTestUtils.invokeMethod(worker, "executeClaimed", "tenant-a", 100L);
    }

    private static void initTableInfo(Class<?> entityType, String namespace) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), namespace);
        assistant.setCurrentNamespace(namespace);
        TableInfoHelper.initTableInfo(assistant, entityType);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void assertFinalStatus(CreationTaskStatus expected) {
        ArgumentCaptor<Wrapper> wrapper = ArgumentCaptor.forClass(Wrapper.class);
        verify(taskMapper).update(isNull(), wrapper.capture());
        AbstractWrapper<?, ?, ?> update = (AbstractWrapper<?, ?, ?>) wrapper.getValue();
        assertTrue(update.getParamNameValuePairs().containsValue(expected.name()));
    }

    private static CreationTask task() {
        CreationTask task = new CreationTask();
        task.setId(100L);
        task.setTenantId("tenant-a");
        task.setProviderCode("mock");
        task.setPromptCompiled("春日法式美甲");
        task.setAspectRatio("1:1");
        task.setResolution("2K");
        task.setOutputCount(2);
        return task;
    }
}
