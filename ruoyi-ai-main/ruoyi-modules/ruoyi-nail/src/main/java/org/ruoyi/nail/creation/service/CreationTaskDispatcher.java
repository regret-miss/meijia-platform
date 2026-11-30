package org.ruoyi.nail.creation.service;

public interface CreationTaskDispatcher {
    void dispatch(String tenantId, Long taskId);
}
