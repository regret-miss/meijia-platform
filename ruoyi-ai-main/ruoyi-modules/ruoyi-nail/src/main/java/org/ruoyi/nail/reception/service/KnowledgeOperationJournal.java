package org.ruoyi.nail.reception.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.domain.NailKnowledgeGovernanceTransition;
import org.ruoyi.nail.reception.mapper.NailKnowledgeGovernanceTransitionMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.NailOperatorProvider;
import org.springframework.stereotype.Component;

import java.util.Date;

@Component
@RequiredArgsConstructor
public class KnowledgeOperationJournal {
    private final NailKnowledgeGovernanceTransitionMapper transitionMapper;
    private final NailOperatorProvider operatorProvider;

    public NailKnowledgeGovernanceTransition find(String tenantId, String requestId) {
        return transitionMapper.selectOne(Wrappers.<NailKnowledgeGovernanceTransition>lambdaQuery()
            .eq(NailKnowledgeGovernanceTransition::getTenantId, tenantId)
            .eq(NailKnowledgeGovernanceTransition::getRequestId, requestId).last("limit 1"), false);
    }

    public void requireReplay(NailKnowledgeGovernanceTransition replay, String resourceType, Long resourceId,
                              String action, String requestHash) {
        if (!resourceType.equals(replay.getResourceType()) || !resourceId.equals(replay.getResourceId())
            || !action.equals(replay.getAction()) || !requestHash.equals(replay.getRequestHash())) {
            throw new NailBusinessException(NailErrorCode.KNOWLEDGE_REQUEST_CONFLICT);
        }
    }

    public void record(String tenantId, String resourceType, Long resourceId, String requestId,
                       String requestHash, String action, String fromStatus, String toStatus,
                       int resourceVersion, String reason) {
        NailKnowledgeGovernanceTransition transition = new NailKnowledgeGovernanceTransition();
        transition.setTenantId(tenantId);
        transition.setResourceType(resourceType);
        transition.setResourceId(resourceId);
        transition.setRequestId(requestId);
        transition.setRequestHash(requestHash);
        transition.setAction(action);
        transition.setFromStatus(fromStatus);
        transition.setToStatus(toStatus);
        transition.setResourceVersion(resourceVersion);
        transition.setOperatorId(operatorProvider.currentUserId());
        transition.setReason(reason);
        transition.setExpiresTime((Date) null);
        transitionMapper.insert(transition);
    }
}
