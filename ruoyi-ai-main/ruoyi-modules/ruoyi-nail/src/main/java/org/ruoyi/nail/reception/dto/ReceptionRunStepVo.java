package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;

@Builder
public record ReceptionRunStepVo(Long id, Integer stepNo, String stepType, String capability,
                                 String toolName, String inputSummary, String outputSummary,
                                 String evidenceJson, String status, Long latencyMs,
                                 String failureCode, Date createTime) {
}
