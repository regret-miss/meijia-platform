package org.ruoyi.nail.reception.dto;

import lombok.Builder;

import java.util.Date;

@Builder
public record DataSubjectExportVo(Long requestId, String subjectHash, Date generatedTime,
                                  Date expiresTime, String evidenceHash, String dataJson) {
}
