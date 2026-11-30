package org.ruoyi.nail.reception.service;

public interface ReceptionMessageDispatcher {
    void dispatch(String tenantId, Long messageId);
}

