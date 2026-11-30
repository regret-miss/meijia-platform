package org.ruoyi.nail.touch.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.utils.StringUtils;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.nail.touch.domain.NailTouchTask;
import org.ruoyi.nail.touch.domain.NailTouchTaskTransition;
import org.ruoyi.nail.touch.domain.TouchTaskStatus;
import org.ruoyi.nail.touch.domain.TouchTaskType;
import org.ruoyi.nail.touch.dto.TouchTaskQuery;
import org.ruoyi.nail.touch.dto.TouchTaskVo;
import org.ruoyi.nail.touch.mapper.NailTouchTaskMapper;
import org.ruoyi.nail.touch.mapper.NailTouchTaskTransitionMapper;
import org.ruoyi.nail.touch.lock.TouchTaskLockExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

@Service
@RequiredArgsConstructor
public class TouchTaskService {

    /** 列表缺省页大小兜底：pageSize 缺省时回落 20 条（与前端分页默认一致），避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NailTouchTaskMapper taskMapper;
    private final NailTouchTaskTransitionMapper transitionMapper;
    private final TenantFeatureGuard featureGuard;
    private final NailOperatorProvider operatorProvider;
    private final TouchTaskLockExecutor lockExecutor;

    public TableDataInfo<TouchTaskVo> list(TouchTaskQuery query, PageQuery pageQuery) {
        String tenantId = requireTouch();
        validateFilter(query);
        Page<NailTouchTask> page = taskMapper.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(),
            Wrappers.<NailTouchTask>lambdaQuery()
                .eq(NailTouchTask::getTenantId, tenantId)
                .eq(query.getCustomerId() != null, NailTouchTask::getCustomerId, query.getCustomerId())
                .eq(StringUtils.isNotBlank(query.getTaskType()), NailTouchTask::getTaskType, query.getTaskType())
                .eq(StringUtils.isNotBlank(query.getStatus()), NailTouchTask::getStatus, query.getStatus())
                .ge(query.getScheduledFrom() != null, NailTouchTask::getScheduledTime, query.getScheduledFrom())
                .lt(query.getScheduledTo() != null, NailTouchTask::getScheduledTime, query.getScheduledTo())
                .orderByDesc(NailTouchTask::getScheduledTime)
                .orderByDesc(NailTouchTask::getId));
        return TableDataInfo.build(page.convert(this::toVo));
    }

    public TouchTaskVo get(Long taskId) {
        return toVo(requireTask(requireTouch(), taskId));
    }

    @Transactional(rollbackFor = Exception.class)
    public TouchTaskVo retry(Long taskId, String requestId) {
        String tenantId = requireTouch();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String requestHash = TouchRequestHasher.action(taskId, "RETRY", "");
        return lockExecutor.execute(lockKey(tenantId, taskId),
            () -> retryLocked(tenantId, taskId, validRequestId, requestHash));
    }

    private TouchTaskVo retryLocked(String tenantId, Long taskId, String validRequestId, String requestHash) {
        NailTouchTaskTransition repeated = findTransition(tenantId, validRequestId);
        if (repeated != null) {
            return repeated(repeated, taskId, "RETRY", requestHash, tenantId);
        }
        NailTouchTask task = requireTask(tenantId, taskId);
        if (taskMapper.retryFailedTask(tenantId, taskId, new Date()) != 1) {
            throw new NailBusinessException(NailErrorCode.TOUCH_TASK_STATE_INVALID);
        }
        insertTransition(tenantId, taskId, validRequestId, requestHash, "RETRY",
            task.getStatus(), TouchTaskStatus.PENDING.name(), "人工重试");
        return toVo(requireTask(tenantId, taskId));
    }

    @Transactional(rollbackFor = Exception.class)
    public TouchTaskVo cancel(Long taskId, String requestId, String reason) {
        String tenantId = requireTouch();
        String validRequestId = NailRequestIds.requireValid(requestId);
        String cleanReason = reason.trim();
        String requestHash = TouchRequestHasher.action(taskId, "CANCEL", cleanReason);
        return lockExecutor.execute(lockKey(tenantId, taskId),
            () -> cancelLocked(tenantId, taskId, validRequestId, requestHash, cleanReason));
    }

    private TouchTaskVo cancelLocked(String tenantId, Long taskId, String validRequestId,
                                     String requestHash, String cleanReason) {
        NailTouchTaskTransition repeated = findTransition(tenantId, validRequestId);
        if (repeated != null) {
            return repeated(repeated, taskId, "CANCEL", requestHash, tenantId);
        }
        NailTouchTask task = requireTask(tenantId, taskId);
        if (taskMapper.cancelOpenTask(tenantId, taskId, cleanReason, new Date()) != 1) {
            throw new NailBusinessException(NailErrorCode.TOUCH_TASK_STATE_INVALID);
        }
        insertTransition(tenantId, taskId, validRequestId, requestHash, "CANCEL",
            task.getStatus(), TouchTaskStatus.CANCELLED.name(), cleanReason);
        return toVo(requireTask(tenantId, taskId));
    }

    private NailTouchTaskTransition findTransition(String tenantId, String requestId) {
        return transitionMapper.selectOne(Wrappers.<NailTouchTaskTransition>lambdaQuery()
            .eq(NailTouchTaskTransition::getTenantId, tenantId)
            .eq(NailTouchTaskTransition::getRequestId, requestId)
            .last("limit 1"), false);
    }

    private TouchTaskVo repeated(NailTouchTaskTransition transition, Long taskId, String operation,
                                 String requestHash, String tenantId) {
        if (!taskId.equals(transition.getTaskId()) || !operation.equals(transition.getOperation())
            || !requestHash.equals(transition.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.TOUCH_REQUEST_CONFLICT);
        }
        return toVo(requireTask(tenantId, taskId));
    }

    private void insertTransition(String tenantId, Long taskId, String requestId, String requestHash,
                                  String operation, String from, String to, String reason) {
        NailTouchTaskTransition transition = new NailTouchTaskTransition();
        transition.setTenantId(tenantId);
        transition.setTaskId(taskId);
        transition.setRequestId(requestId);
        transition.setRequestHash(requestHash);
        transition.setOperation(operation);
        transition.setFromStatus(from);
        transition.setToStatus(to);
        transition.setReason(reason);
        transition.setOperatorId(operatorProvider.currentUserId());
        transitionMapper.insert(transition);
    }

    private NailTouchTask requireTask(String tenantId, Long taskId) {
        NailTouchTask task = taskMapper.selectOne(Wrappers.<NailTouchTask>lambdaQuery()
            .eq(NailTouchTask::getTenantId, tenantId)
            .eq(NailTouchTask::getId, taskId)
            .last("limit 1"), false);
        if (task == null) {
            throw new NailBusinessException(NailErrorCode.TOUCH_TASK_NOT_FOUND);
        }
        return task;
    }

    private void validateFilter(TouchTaskQuery query) {
        if (StringUtils.isNotBlank(query.getStatus())) {
            try {
                TouchTaskStatus.valueOf(query.getStatus());
            } catch (IllegalArgumentException exception) {
                throw new NailBusinessException(NailErrorCode.TOUCH_INPUT_INVALID, "触达状态不正确");
            }
        }
        if (StringUtils.isNotBlank(query.getTaskType())) {
            try {
                TouchTaskType.valueOf(query.getTaskType());
            } catch (IllegalArgumentException exception) {
                throw new NailBusinessException(NailErrorCode.TOUCH_INPUT_INVALID, "触达任务类型不正确");
            }
        }
    }

    private TouchTaskVo toVo(NailTouchTask task) {
        return TouchTaskVo.builder()
            .id(task.getId()).customerId(task.getCustomerId()).channelCode(task.getChannelCode())
            .taskType(task.getTaskType()).scheduledTime(task.getScheduledTime()).status(task.getStatus())
            .attemptCount(task.getAttemptCount()).maxAttempts(task.getMaxAttempts())
            .nextAttemptTime(task.getNextAttemptTime()).deliveredTime(task.getDeliveredTime())
            .failureReason(task.getFailureReason()).cancelReason(task.getCancelReason())
            .createTime(task.getCreateTime()).updateTime(task.getUpdateTime()).build();
    }

    private String requireTouch() {
        return featureGuard.requireFeature(NailConstants.FEATURE_TOUCH);
    }

    private static String lockKey(String tenantId, Long taskId) {
        return "nail:touch:task:" + tenantId + ":" + taskId;
    }
}
