package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;

@Builder
public record AppointmentDraftVo(Long id, Long conversationId, Long customerId,
                                 Long serviceVariantId, Long technicianId, Long slotId,
                                 String serviceName, String variantName, Integer priceCent,
                                 Date appointmentStartTime, Date appointmentEndTime, String remark,
                                 String status, Integer version, String confirmationToken,
                                 Date expiresTime, Long appointmentId, String abandonReason,
                                 Date createTime, Date updateTime) {
}
