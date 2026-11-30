package org.ruoyi.nail.consumer.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Failure evidence survives a rejected identity transaction. Never accepts provider payloads or credentials. */
@RequiredArgsConstructor
public class ConsumerAuthAuditService {
    public enum Action { SESSION_LOGIN, SMS_SEND, BIND_SMS_SEND, BIND, REFRESH, LOGOUT, SITE_REJECTED, MERGE_SMS_SEND, MERGE_PROOF }
    public enum Method { PHONE, WECHAT, SESSION }
    private final ConsumerIdentityMapper mapper;

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void append(Long owner, String tenantId, Action action, Method method, String requestId,
                       String networkHash, RuntimeException failure) {
        String outcome = failure == null ? "SUCCESS" : failure instanceof NailBusinessException business
            ? business.getErrorCode().getCode() : "INTERNAL_ERROR";
        mapper.auditOutcome(IdWorker.getId(), owner, tenantId, action.name(), method.name(), requestId, networkHash, outcome);
    }
}
