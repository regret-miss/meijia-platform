package org.ruoyi.nail.creation.consumer;

import lombok.Data;
import java.time.LocalDateTime;

/** Persistence-only rows. HTTP responses never expose these objects or storage keys. */
public final class DesignRows {
    private DesignRows() { }
    @Data public static class Session {
        private Long id;
        private String tenantId;
        private Long consumerId;
        private String siteKey;
        private Long handProfileVersionId;
        private Long cultureElementVersionId;
        private String promptText;
        private String inputSnapshot;
        private String inputHash;
        private String status;
        private Long taskId;
        private Integer version;
        private Long confirmedVersionId;
        private String taskStatus;
        private String errorCode;
        private Integer attemptNumber;
        private LocalDateTime updateTime;
    }
    @Data public static class Attempt {
        private Long taskId;
        private String tenantId;
        private Long sessionId;
        private Integer attemptNumber;
        private String siteKey;
        private Long handProfileVersionId;
        private Long cultureElementVersionId;
        private String inputSnapshot;
        private String inputHash;
        private String reason;
        private String taskStatus;
        private String promptRaw;
        private String handoffState;
        private String handoffReason;
        private Long invocationCount;
        private Long estimatedCostCent;
    }
    @Data public static class Result {
        private Long id;
        private Long taskId;
        private String objectKey;
        private String sha256;
        private String mimeType;
        private Long fileSize;
        private Integer width;
        private Integer height;
        private String cultureReview;
        private String craftReview;
        private Integer lockVersion;
        private LocalDateTime confirmedTime;
        private String providerCode;
        private String modelCode;
        private String promptCompiled;
        private String promptTemplateVersion;
        private String aspectRatio;
        private String resolution;
    }
    @Data public static class Version {
        private Long id;
        private Long sessionId;
        private Long taskId;
        private String resultSnapshot;
        private String snapshotHash;
        private Integer lockVersion;
        private String cultureReview;
        private String craftReview;
        private LocalDateTime confirmedTime;
    }
    @Data public static class ReviewReceipt {
        private Long versionId;
        private String requestHash;
        private String reviewKind;
        private String decision;
    }
}
