package org.ruoyi.nail.creation.job;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.domain.CreationReference;
import org.ruoyi.nail.creation.domain.CreationResult;
import org.ruoyi.nail.creation.domain.CreationTask;
import org.ruoyi.nail.creation.domain.enums.CreationResultReviewStatus;
import org.ruoyi.nail.creation.domain.enums.CreationTaskStatus;
import org.ruoyi.nail.creation.mapper.CreationReferenceMapper;
import org.ruoyi.nail.creation.mapper.CreationResultMapper;
import org.ruoyi.nail.creation.mapper.CreationTaskMapper;
import org.ruoyi.nail.creation.media.CreationImagePostProcessor;
import org.ruoyi.nail.creation.media.CreationMediaStorage;
import org.ruoyi.nail.creation.media.StoredCreationMedia;
import org.ruoyi.nail.creation.provider.GeneratedImage;
import org.ruoyi.nail.creation.provider.GenerationCommand;
import org.ruoyi.nail.creation.provider.ImageGenerationProvider;
import org.ruoyi.nail.creation.service.CreationTaskDispatcher;
import org.ruoyi.nail.creation.service.CreationInvocationPolicy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
public class CreationGenerationWorker implements CreationTaskDispatcher {

    private static final long MAX_REFERENCE_BYTES = 8L * 1024 * 1024;

    private final CreationTaskMapper taskMapper;
    private final CreationResultMapper resultMapper;
    private final CreationReferenceMapper referenceMapper;
    private final List<ImageGenerationProvider> providers;
    private final CreationMediaStorage mediaStorage;
    private final CreationProperties properties;
    private final CreationImagePostProcessor postProcessor;
    private final List<CreationInvocationPolicy> invocationPolicies;
    private final Map<String, Semaphore> tenantPermits = new ConcurrentHashMap<>();

    public CreationGenerationWorker(CreationTaskMapper taskMapper,
                                    CreationResultMapper resultMapper,
                                    List<ImageGenerationProvider> providers,
                                    CreationMediaStorage mediaStorage,
                                    CreationProperties properties,
                                    CreationImagePostProcessor postProcessor,
                                    List<CreationInvocationPolicy> invocationPolicies) {
        this(taskMapper, resultMapper, (CreationReferenceMapper) null, providers, mediaStorage, properties,
            postProcessor, invocationPolicies);
    }

    @Autowired
    public CreationGenerationWorker(CreationTaskMapper taskMapper,
                                    CreationResultMapper resultMapper,
                                    ObjectProvider<CreationReferenceMapper> referenceMapperProvider,
                                    List<ImageGenerationProvider> providers,
                                    CreationMediaStorage mediaStorage,
                                    CreationProperties properties,
                                    CreationImagePostProcessor postProcessor,
                                    List<CreationInvocationPolicy> invocationPolicies) {
        this(taskMapper, resultMapper, referenceMapperProvider.getIfAvailable(), providers, mediaStorage, properties,
            postProcessor, invocationPolicies);
    }

    CreationGenerationWorker(CreationTaskMapper taskMapper,
                             CreationResultMapper resultMapper,
                             CreationReferenceMapper referenceMapper,
                             List<ImageGenerationProvider> providers,
                             CreationMediaStorage mediaStorage,
                             CreationProperties properties,
                             CreationImagePostProcessor postProcessor,
                             List<CreationInvocationPolicy> invocationPolicies) {
        this.taskMapper = taskMapper;
        this.resultMapper = resultMapper;
        this.referenceMapper = referenceMapper;
        this.providers = providers;
        this.mediaStorage = mediaStorage;
        this.properties = properties;
        this.postProcessor = postProcessor;
        this.invocationPolicies = invocationPolicies;
    }

    @Override
    @Async("nailCreationExecutor")
    public void dispatch(String tenantId, Long taskId) {
        if (tenantId == null || tenantId.isBlank()) {
            log.error("Creation dispatch rejected because tenant context is missing, taskId={}", taskId);
            return;
        }
        Semaphore permits = tenantPermits.computeIfAbsent(tenantId,
            ignored -> new Semaphore(Math.max(1, properties.getWorkerConcurrencyPerTenant())));
        if (!permits.tryAcquire()) {
            log.debug("Creation task remains queued because tenant concurrency is full, tenantId={}, taskId={}",
                tenantId, taskId);
            return;
        }
        try {
            TenantHelper.dynamic(tenantId, () -> executeClaimed(tenantId, taskId));
        } finally {
            permits.release();
        }
    }

    private void executeClaimed(String tenantId, Long taskId) {
        if (taskMapper.claimQueuedTask(tenantId, taskId, new Date()) == 0) {
            return;
        }
        CreationTask task = taskMapper.selectOne(Wrappers.<CreationTask>lambdaQuery()
            .eq(CreationTask::getTenantId, tenantId)
            .eq(CreationTask::getId, taskId)
            .last("limit 1"), false);
        if (task == null) {
            return;
        }
        Map<String, ImageGenerationProvider> providerMap = providers.stream()
            .collect(Collectors.toMap(ImageGenerationProvider::providerCode, Function.identity(), (left, right) -> left));
        ImageGenerationProvider provider = providerMap.get(task.getProviderCode());
        if (provider == null) {
            finish(task, CreationTaskStatus.FAILED, "NAIL_CREATION_PROVIDER_UNAVAILABLE",
                "未配置任务所需的图片生成服务");
            return;
        }

        Set<Integer> completedSorts = resultMapper.selectList(Wrappers.<CreationResult>lambdaQuery()
                .select(CreationResult::getSort)
                .eq(CreationResult::getTenantId, tenantId)
                .eq(CreationResult::getTaskId, taskId))
            .stream().map(CreationResult::getSort).collect(Collectors.toSet());
        List<String> referenceDataUris = loadReferenceDataUris(tenantId, taskId);
        String lastFailure = "";
        for (int index = 0; index < task.getOutputCount(); index++) {
            if (completedSorts.contains(index)) {
                continue;
            }
            try {
                persistGeneratedResult(task, provider, index, referenceDataUris);
                completedSorts.add(index);
            } catch (RuntimeException failure) {
                lastFailure = safeMessage(failure);
                log.warn("Creation output failed, tenantId={}, taskId={}, outputIndex={}, type={}",
                    tenantId, taskId, index, failure.getClass().getSimpleName());
            }
        }
        int completed = completedSorts.size();
        if (completed == task.getOutputCount()) {
            finish(task, CreationTaskStatus.SUCCEEDED, "", "");
        } else if (completed > 0) {
            finish(task, CreationTaskStatus.PARTIAL_SUCCEEDED, "NAIL_CREATION_PARTIAL_FAILURE", lastFailure);
        } else {
            finish(task, CreationTaskStatus.FAILED, "NAIL_CREATION_PROVIDER_UNAVAILABLE", lastFailure);
        }
    }

    private void persistGeneratedResult(CreationTask task, ImageGenerationProvider provider, int outputIndex,
                                        List<String> referenceDataUris) {
        GenerationCommand command = new GenerationCommand(task.getId(), task.getTenantId(),
            task.getPromptCompiled(), task.getModelCode(), task.getAspectRatio(), task.getResolution(),
            task.getSeed(), outputIndex, (providerCode, model, call) -> {
                java.util.function.Supplier<GeneratedImage> guarded = call;
                for (CreationInvocationPolicy policy : invocationPolicies) {
                    var next = guarded;
                    guarded = () -> policy.invoke(task, outputIndex, providerCode, model, next);
                }
                return guarded.get();
            }, referenceDataUris);
        GeneratedImage image = postProcessor.apply(provider.generate(command), properties.getSharpenAmount());
        Long resultId = IdWorker.getId();
        StoredCreationMedia stored = mediaStorage.storeResult(task.getTenantId(), task.getId(), resultId, image);
        CreationResult result = new CreationResult();
        result.setId(resultId);
        result.setTenantId(task.getTenantId());
        result.setTaskId(task.getId());
        result.setObjectKey(stored.objectKey());
        result.setThumbnailObjectKey(stored.thumbnailObjectKey());
        result.setSha256(sha256(image.bytes()));
        result.setMimeType(image.mimeType());
        result.setFileSize((long) image.bytes().length);
        result.setWidth(image.width());
        result.setHeight(image.height());
        result.setReviewStatus(CreationResultReviewStatus.PENDING.name());
        result.setReviewNote("");
        result.setSort(outputIndex);
        result.setDelFlag("0");
        try {
            resultMapper.insert(result);
        } catch (RuntimeException persistenceFailure) {
            try {
                mediaStorage.delete(stored.objectKey());
            } catch (RuntimeException cleanupFailure) {
                log.error("Failed to clean orphaned creation object, resultId={}", resultId);
            }
            throw persistenceFailure;
        }
    }

    private void finish(CreationTask task, CreationTaskStatus target, String errorCode, String errorMessage) {
        if (!CreationTaskStatus.RUNNING.canTransitionTo(target)) {
            throw new IllegalArgumentException("Invalid creation task transition RUNNING -> " + target);
        }
        taskMapper.update(null, Wrappers.<CreationTask>lambdaUpdate()
            .eq(CreationTask::getTenantId, task.getTenantId())
            .eq(CreationTask::getId, task.getId())
            .eq(CreationTask::getStatus, CreationTaskStatus.RUNNING.name())
            .set(CreationTask::getStatus, target.name())
            .set(CreationTask::getFinishedTime, new Date())
            .set(CreationTask::getErrorCode, errorCode)
            .set(CreationTask::getErrorMessage,
                target == CreationTaskStatus.SUCCEEDED ? "" : safeMessage(errorMessage))
            .set(CreationTask::getUpdateTime, new Date()));
    }

    static String safeMessage(Throwable throwable) {
        return safeMessage(throwable == null ? "" : throwable.getMessage());
    }

    static String safeMessage(String raw) {
        if (raw == null || raw.isBlank()) {
            return "图片生成未返回可用结果";
        }
        String sanitized = raw
            .replaceAll("(?i)(api[-_ ]?key|token|authorization)\\s*[:=]\\s*\\S+", "$1=[REDACTED]")
            .replaceAll("https?://\\S+", "[URL_REDACTED]");
        return sanitized.length() <= 500 ? sanitized : sanitized.substring(0, 500);
    }

    private List<String> loadReferenceDataUris(String tenantId, Long taskId) {
        if (referenceMapper == null) {
            return List.of();
        }
        List<CreationReference> references = referenceMapper.selectList(Wrappers.<CreationReference>lambdaQuery()
            .eq(CreationReference::getTenantId, tenantId)
            .eq(CreationReference::getTaskId, taskId)
            .orderByAsc(CreationReference::getSort, CreationReference::getId));
        if (references == null || references.isEmpty()) {
            return List.of();
        }
        List<String> uris = new ArrayList<>(references.size());
        for (CreationReference reference : references) {
            String key = reference.getObjectKeySnapshot();
            if (key == null || key.isBlank()) {
                continue;
            }
            try {
                byte[] bytes = mediaStorage.readResult(key, MAX_REFERENCE_BYTES);
                if (bytes == null || bytes.length == 0) {
                    continue;
                }
                String mime = detectReferenceMime(bytes, key);
                uris.add("data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes));
            } catch (RuntimeException failure) {
                log.warn("Failed to load creation reference image, tenantId={}, taskId={}, refId={}, type={}",
                    tenantId, taskId, reference.getId(), failure.getClass().getSimpleName());
            }
        }
        return uris;
    }

    private static String detectReferenceMime(byte[] bytes, String key) {
        if (bytes.length >= 8
            && (bytes[0] & 0xff) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4e && bytes[3] == 0x47) {
            return "image/png";
        }
        if (bytes.length >= 12
            && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
            && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8) {
            return "image/jpeg";
        }
        String lower = key.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        return "image/jpeg";
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
