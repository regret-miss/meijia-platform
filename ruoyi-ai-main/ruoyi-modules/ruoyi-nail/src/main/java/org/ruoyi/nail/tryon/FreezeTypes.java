package org.ruoyi.nail.tryon;

import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;

/** §4 L2：仅视频像素和mask，没有毫米、测量确认态或订单字段。 */
public final class FreezeTypes {
    private FreezeTypes() {}
    public enum Status { QUEUED, RUNNING, DONE, FAILED_FINAL, EXPIRED }
    public record Nail(int index, double score, List<Integer> box, int maskWidth, int maskHeight, String maskBits) {}
    public record Result(int imageWidth, int imageHeight, List<Nail> nails, List<String> qualityFlags) {}
    public record View(String taskId, String assetId, Status status, int progress, String sourceSha256,
                       LocalDateTime expiresAt, Result result, String message) {}
    @Data
    public static class Task {
        private String id, tenantId, assetId, requestId, requestHash, sourceSha256, storedSha256, resultJson, errorCode;
        private Long consumerId, objectId;
        private Status status;
        private int imageWidth, imageHeight, version, progress, retryCount;
        private LocalDateTime expiresAt;
    }
}
