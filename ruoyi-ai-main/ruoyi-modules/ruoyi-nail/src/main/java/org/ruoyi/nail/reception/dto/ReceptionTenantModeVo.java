package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;

@Builder
public record ReceptionTenantModeVo(String mode, String reason, Boolean automatic,
                                    Integer consecutiveModelFailures, Date failureWindowStart,
                                    Integer consecutiveQualityFailures, Date qualityWindowStart,
                                    Long escalationAssigneeId,
                                    Date triggeredTime, Date recoveredTime, Integer version,
                                    Date updateTime) {
}
