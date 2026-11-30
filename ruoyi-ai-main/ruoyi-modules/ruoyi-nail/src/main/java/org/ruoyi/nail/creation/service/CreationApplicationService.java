package org.ruoyi.nail.creation.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.satoken.utils.LoginHelper;
import org.ruoyi.nail.catalog.domain.NailStyleAsset;
import org.ruoyi.nail.catalog.mapper.NailStyleAssetMapper;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.domain.CreationReference;
import org.ruoyi.nail.creation.domain.CreationTask;
import org.ruoyi.nail.creation.domain.StyleReference;
import org.ruoyi.nail.creation.domain.enums.CreationTaskStatus;
import org.ruoyi.nail.creation.domain.enums.CreationTaskType;
import org.ruoyi.nail.creation.dto.CreateCreationTaskRequest;
import org.ruoyi.nail.creation.dto.CreationTaskVo;
import org.ruoyi.nail.creation.mapper.CreationTaskMapper;
import org.ruoyi.nail.creation.mapper.StyleReferenceMapper;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

@Slf4j
@Service
@RequiredArgsConstructor
public class CreationApplicationService {

    private static final int LOCK_STRIPES = 64;
    private static final ReentrantLock[] TENANT_LOCKS = createLocks();

    private final CreationTaskMapper taskMapper;
    private final CreationPromptCompiler promptCompiler;
    private final NailStyleAssetMapper styleAssetMapper;
    private final StyleReferenceMapper styleReferenceMapper;
    private final CreationPersistenceService persistenceService;
    private final CreationTaskQueryService queryService;
    private final CreationTaskDispatcher dispatcher;
    private final TenantFeatureGuard featureGuard;
    private final CreationProperties properties;

    public CreationTaskVo createTask(String requestId, CreateCreationTaskRequest request) {
        String tenantId = featureGuard.requireFeature(NailConstants.FEATURE_CREATION);
        if (!properties.isEnabled()) {
            throw new NailBusinessException(NailErrorCode.FEATURE_DISABLED, "AI创作当前处于灰度关闭状态");
        }
        String validRequestId = NailRequestIds.requireValid(requestId);
        normalize(request);
        String requestHash = CreationRequestHasher.hash(request);

        ReentrantLock lock = lockFor(tenantId);
        lock.lock();
        try {
            CreationTask existing = findByRequestId(tenantId, validRequestId);
            if (existing != null) {
                ensureSameRequest(existing, requestHash);
                return queryService.getTask(tenantId, existing.getId());
            }
            enforceQueueCapacity(tenantId);
            List<CreationReference> references = validateAndSnapshotReferences(tenantId, request);
            CreationTask task = newTask(tenantId, validRequestId, requestHash, request, !references.isEmpty());
            try {
                persistenceService.insertTask(task, references);
            } catch (DuplicateKeyException duplicate) {
                CreationTask concurrent = findByRequestId(tenantId, validRequestId);
                if (concurrent == null) {
                    throw duplicate;
                }
                ensureSameRequest(concurrent, requestHash);
                return queryService.getTask(tenantId, concurrent.getId());
            }
            try {
                dispatcher.dispatch(tenantId, task.getId());
            } catch (RuntimeException dispatchFailure) {
                log.warn("Creation task remains queued after dispatch rejection, tenantId={}, taskId={}",
                    tenantId, task.getId());
            }
            return queryService.getTask(tenantId, task.getId());
        } finally {
            lock.unlock();
        }
    }

    private CreationTask findByRequestId(String tenantId, String requestId) {
        return taskMapper.selectOne(Wrappers.<CreationTask>lambdaQuery()
            .eq(CreationTask::getTenantId, tenantId)
            .eq(CreationTask::getRequestId, requestId)
            .last("limit 1"), false);
    }

    private void ensureSameRequest(CreationTask task, String requestHash) {
        if (!requestHash.equals(task.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.REQUEST_ID_CONFLICT);
        }
    }

    private void enforceQueueCapacity(String tenantId) {
        long queueDepth = taskMapper.selectCount(Wrappers.<CreationTask>lambdaQuery()
            .eq(CreationTask::getTenantId, tenantId)
            .in(CreationTask::getStatus, CreationTaskStatus.QUEUED.name(), CreationTaskStatus.RUNNING.name()));
        if (queueDepth >= properties.getQueueMaxPerTenant()) {
            throw new NailBusinessException(NailErrorCode.CREATION_QUEUE_FULL);
        }
    }

    private List<CreationReference> validateAndSnapshotReferences(String tenantId,
                                                                   CreateCreationTaskRequest request) {
        List<CreationReference> references = new ArrayList<>(2);
        if (request.getTaskType() == CreationTaskType.IMAGE_TO_IMAGE && request.getReferenceAssetId() == null) {
            throw new NailBusinessException(NailErrorCode.CREATION_INPUT_INVALID, "图生图必须选择一张可用于AI的款式资产");
        }
        if (request.getReferenceAssetId() != null) {
            NailStyleAsset asset = styleAssetMapper.selectOne(Wrappers.<NailStyleAsset>lambdaQuery()
                .eq(NailStyleAsset::getTenantId, tenantId)
                .eq(NailStyleAsset::getId, request.getReferenceAssetId())
                .eq(NailStyleAsset::getStatus, "ACTIVE")
                .last("limit 1"), false);
            if (asset == null || !Boolean.TRUE.equals(asset.getAiUsable())
                || !isCopyrightAllowed(asset.getCopyrightStatus())) {
                throw new NailBusinessException(NailErrorCode.CREATION_INPUT_INVALID,
                    "参考款式不存在、不可用于AI或缺少有效版权授权");
            }
            references.add(reference(tenantId, "STYLE_ASSET", asset.getId(), asset.getObjectKey(),
                asset.getCopyrightStatus(), 0));
        }
        if (request.getStyleReferenceId() != null) {
            StyleReference style = styleReferenceMapper.selectOne(Wrappers.<StyleReference>lambdaQuery()
                .eq(StyleReference::getTenantId, tenantId)
                .eq(StyleReference::getId, request.getStyleReferenceId())
                .eq(StyleReference::getStatus, "ACTIVE")
                .last("limit 1"), false);
            if (style == null || !isCopyrightAllowed(style.getCopyrightStatus())) {
                throw new NailBusinessException(NailErrorCode.CREATION_INPUT_INVALID,
                    "风格母版不存在或缺少有效版权授权");
            }
            references.add(reference(tenantId, "STYLE_REFERENCE", style.getId(), style.getObjectKey(),
                style.getCopyrightStatus(), 1));
        }
        return references;
    }

    private CreationTask newTask(String tenantId, String requestId, String requestHash,
                                 CreateCreationTaskRequest request, boolean hasReference) {
        CreationTask task = new CreationTask();
        task.setTenantId(tenantId);
        task.setRequestId(requestId);
        task.setRequestHash(requestHash);
        task.setTitle(request.getTitle());
        task.setTaskType(request.getTaskType().name());
        task.setStatus(CreationTaskStatus.QUEUED.name());
        task.setProviderCode(properties.getProvider());
        task.setModelCode(properties.getModel());
        task.setPromptRaw(request.getPrompt());
        task.setPromptCompiled(promptCompiler.compile(task.getModelCode(), request.getCreativeMode().name(),
            request.getPrompt(), hasReference, request.getReferenceStrategy(), request.getNailShape(),
            request.getFinish(), request.getDesignStyle(), request.getLayoutStyle(), request.getTrendPreset(),
            request.getColorPalette()));
        task.setPromptTemplateVersion(promptCompiler.templateVersion(request.getCreativeMode().name()));
        task.setAspectRatio(request.getAspectRatio());
        task.setResolution(request.getResolution());
        task.setOutputCount(request.getOutputCount());
        task.setSeed(request.getSeed());
        task.setCreativeMode(request.getCreativeMode().name());
        task.setNailShape(request.getNailShape());
        task.setFinish(request.getFinish());
        task.setDesignStyle(request.getDesignStyle());
        task.setLayoutStyle(request.getLayoutStyle());
        task.setTrendPreset(request.getTrendPreset());
        task.setReferenceStrategy(request.getReferenceStrategy());
        task.setColorPalette(request.getColorPalette());
        task.setOperatorId(LoginHelper.getUserId());
        task.setErrorCode("");
        task.setErrorMessage("");
        task.setTokenUsage(0);
        task.setEstimatedCostCent(0);
        task.setRetryCount(0);
        task.setDelFlag("0");
        return task;
    }

    private static CreationReference reference(String tenantId, String type, Long assetId,
                                                String objectKey, String copyrightStatus, int sort) {
        CreationReference reference = new CreationReference();
        reference.setTenantId(tenantId);
        reference.setReferenceType(type);
        reference.setAssetId(assetId);
        reference.setObjectKeySnapshot(objectKey);
        reference.setCopyrightStatusSnapshot(copyrightStatus);
        reference.setSort(sort);
        return reference;
    }

    private static boolean isCopyrightAllowed(String status) {
        return "ORIGINAL".equals(status) || "AUTHORIZED".equals(status);
    }

    private static void normalize(CreateCreationTaskRequest request) {
        request.setPrompt(CreationInputNormalizer.text(request.getPrompt()));
        request.setTitle(CreationInputNormalizer.text(request.getTitle()));
        request.setColorPalette(CreationInputNormalizer.text(request.getColorPalette()));
        if (request.getPrompt().length() < 2 || request.getTitle().isBlank()) {
            throw new NailBusinessException(NailErrorCode.CREATION_INPUT_INVALID);
        }
    }

    private static ReentrantLock lockFor(String tenantId) {
        return TENANT_LOCKS[Math.floorMod(tenantId.hashCode(), LOCK_STRIPES)];
    }

    private static ReentrantLock[] createLocks() {
        ReentrantLock[] locks = new ReentrantLock[LOCK_STRIPES];
        for (int index = 0; index < locks.length; index++) {
            locks[index] = new ReentrantLock();
        }
        return locks;
    }
}
