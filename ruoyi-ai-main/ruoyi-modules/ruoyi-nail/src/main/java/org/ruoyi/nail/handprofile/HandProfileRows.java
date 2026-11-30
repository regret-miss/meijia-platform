package org.ruoyi.nail.handprofile;

import lombok.Data;

/** Persistence rows stay inside this domain; HTTP uses explicit projections. */
public final class HandProfileRows {
    private HandProfileRows() { }
    @Data public static class Profile {
        private Long id;
        private String tenantId;
        private Long consumerId;
        private String status;
        private Integer version;
        private Long measurementId;
        private Long candidateVersionId;
        private Long confirmedVersionId;
    }
    @Data public static class Photo {
        private Long id;
        private String tenantId;
        private Long profileId;
        private String handSide;
        private Boolean active;
        private String sha256;
        private Integer byteSize;
        private Integer width;
        private Integer height;
        private String qualityHint;
    }
    @Data public static class StoredObject {
        private Long id;
        private String tenantId;
        private Long consumerId;
        private String objectKey;
        private String status;
        private java.time.LocalDateTime expiresAt;
    }
    @Data public static class Measurement {
        private Long id;
        private String tenantId;
        private Long profileId;
        private String source;
        private Long recordedBy;
    }
    @Data public static class Calibration {
        private Long id;
        private String tenantId;
        private Long profileId;
        private Long measurementId;
        private String result;
        private String notes;
        private Long calibratedBy;
    }
    @Data public static class Version {
        private Long id;
        private String tenantId;
        private Long profileId;
        private Integer versionNumber;
        private Long measurementId;
        private Long calibrationId;
        private String snapshotJson;
        private String snapshotHash;
        private java.time.LocalDateTime confirmedTime;
    }
    @Data public static class Action {
        private Long id;
        private String payloadHash;
        private Long resourceId;
    }
}
