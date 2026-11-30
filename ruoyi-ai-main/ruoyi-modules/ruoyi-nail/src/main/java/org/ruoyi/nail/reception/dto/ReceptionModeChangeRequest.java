package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReceptionModeChangeRequest(@NotBlank @Size(max = 500) String reason,
                                         /**
                                          * 可选：同时配置接管首响超时的升级对象（租户维度员工ID）。
                                          * null = 不变更；0 = 清除回退全局配置；正数 = 指定员工。
                                          */
                                         @Min(0) Long escalationAssigneeId) {
}
