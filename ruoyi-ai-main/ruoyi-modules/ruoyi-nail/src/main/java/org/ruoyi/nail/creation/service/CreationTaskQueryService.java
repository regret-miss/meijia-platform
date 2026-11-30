package org.ruoyi.nail.creation.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.creation.domain.CreationResult;
import org.ruoyi.nail.creation.domain.CreationTask;
import org.ruoyi.nail.creation.dto.CreationResultVo;
import org.ruoyi.nail.creation.dto.CreationTaskQuery;
import org.ruoyi.nail.creation.dto.CreationTaskVo;
import org.ruoyi.nail.creation.mapper.CreationResultMapper;
import org.ruoyi.nail.creation.mapper.CreationTaskMapper;
import org.ruoyi.nail.creation.media.CreationMediaStorage;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CreationTaskQueryService {

    /** 列表缺省页大小兜底：pageSize 缺省时回落 20 条（与前端分页默认一致），避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final CreationTaskMapper taskMapper;
    private final CreationResultMapper resultMapper;
    private final CreationMediaStorage mediaStorage;

    public TableDataInfo<CreationTaskVo> listTasks(String tenantId, CreationTaskQuery query,
                                                   PageQuery pageQuery) {
        LambdaQueryWrapper<CreationTask> wrapper = Wrappers.<CreationTask>lambdaQuery()
            .eq(CreationTask::getTenantId, tenantId)
            .eq(StringUtils.isNotBlank(query.getStatus()), CreationTask::getStatus, query.getStatus())
            .eq(StringUtils.isNotBlank(query.getTaskType()), CreationTask::getTaskType, query.getTaskType())
            .eq(query.getOperatorId() != null, CreationTask::getOperatorId, query.getOperatorId())
            .like(StringUtils.isNotBlank(query.getTitle()), CreationTask::getTitle, query.getTitle())
            .orderByDesc(CreationTask::getCreateTime);
        Page<CreationTask> page = taskMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(), wrapper);
        List<CreationTaskVo> rows = page.getRecords().stream().map(task -> toTaskVo(task, List.of())).toList();
        return new TableDataInfo<>(rows, page.getTotal());
    }

    public CreationTaskVo getTask(String tenantId, Long taskId) {
        CreationTask task = taskMapper.selectOne(Wrappers.<CreationTask>lambdaQuery()
            .eq(CreationTask::getTenantId, tenantId)
            .eq(CreationTask::getId, taskId)
            .last("limit 1"), false);
        if (task == null) {
            throw new NailBusinessException(NailErrorCode.CREATION_TASK_NOT_FOUND);
        }
        List<CreationResultVo> results = resultMapper.selectList(Wrappers.<CreationResult>lambdaQuery()
                .eq(CreationResult::getTenantId, tenantId)
                .eq(CreationResult::getTaskId, taskId)
                .orderByAsc(CreationResult::getSort))
            .stream().map(this::toResultVo).toList();
        return toTaskVo(task, results);
    }

    private CreationResultVo toResultVo(CreationResult result) {
        String previewUrl = null;
        try {
            previewUrl = mediaStorage.resolvePreviewUrl(result.getObjectKey());
        } catch (RuntimeException exception) {
            log.warn("Unable to resolve creation preview URL, resultId={}", result.getId());
        }
        return CreationResultVo.builder()
            .id(result.getId())
            .previewUrl(previewUrl)
            .mimeType(result.getMimeType())
            .fileSize(result.getFileSize())
            .width(result.getWidth())
            .height(result.getHeight())
            .score(result.getScore())
            .reviewStatus(result.getReviewStatus())
            .reviewNote(result.getReviewNote())
            .reviewerId(result.getReviewerId())
            .reviewTime(result.getReviewTime())
            .adoptedStyleAssetId(result.getAdoptedStyleAssetId())
            .sort(result.getSort())
            .createTime(result.getCreateTime())
            .build();
    }

    private static CreationTaskVo toTaskVo(CreationTask task, List<CreationResultVo> results) {
        return CreationTaskVo.builder()
            .id(task.getId())
            .requestId(task.getRequestId())
            .title(task.getTitle())
            .taskType(task.getTaskType())
            .status(task.getStatus())
            .prompt(task.getPromptRaw())
            .aspectRatio(task.getAspectRatio())
            .resolution(task.getResolution())
            .outputCount(task.getOutputCount())
            .seed(task.getSeed())
            .creativeMode(task.getCreativeMode())
            .nailShape(task.getNailShape())
            .finish(task.getFinish())
            .designStyle(task.getDesignStyle())
            .layoutStyle(task.getLayoutStyle())
            .trendPreset(task.getTrendPreset())
            .referenceStrategy(task.getReferenceStrategy())
            .colorPalette(task.getColorPalette())
            .operatorId(task.getOperatorId())
            .startedTime(task.getStartedTime())
            .finishedTime(task.getFinishedTime())
            .errorCode(task.getErrorCode())
            .errorMessage(task.getErrorMessage())
            .retryCount(task.getRetryCount())
            .createTime(task.getCreateTime())
            .updateTime(task.getUpdateTime())
            .results(results)
            .build();
    }
}
