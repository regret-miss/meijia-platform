package org.ruoyi.nail.creation.consumer;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

/** The same integrity checks protect review, consumer previews and confirmation. */
@RequiredArgsConstructor
public class DesignSnapshots {
    private final DesignSupport support;

    public record ResultSnapshot(int schemaVersion, Long sessionId, Long taskId, String inputHash,
                                 Long resultId, String objectKey, String sha256, String mimeType,
                                 Long fileSize, Integer width, Integer height, String provider, String model,
                                 String compiledPromptHash, String promptTemplateVersion, String aspectRatio, String resolution) { }

    public DesignBriefService.InputSnapshot input(DesignRows.Attempt attempt) {
        if (attempt == null || attempt.getSiteKey() == null) invalid();
        var input = support.decode(attempt.getInputSnapshot(), DesignBriefService.InputSnapshot.class);
        if (input == null || input.input() == null) invalid();
        if (!attempt.getInputHash().equals(support.hash(input))) invalid();
        if (!attempt.getSiteKey().equals(input.siteKey())
            || !attempt.getHandProfileVersionId().equals(input.input().handProfileVersionId())
            || !java.util.Objects.equals(attempt.getCultureElementVersionId(), input.input().cultureElementVersionId())) invalid();
        return input;
    }

    public String capture(DesignRows.Attempt attempt, DesignRows.Result result) {
        input(attempt);
        if (!attempt.getTaskId().equals(result.getTaskId())) invalid();
        return support.encode(new ResultSnapshot(1, attempt.getSessionId(), result.getTaskId(), attempt.getInputHash(), result.getId(),
            result.getObjectKey(), result.getSha256(), result.getMimeType(), result.getFileSize(), result.getWidth(), result.getHeight(),
            result.getProviderCode(), result.getModelCode(), DesignSupport.digest(result.getPromptCompiled()),
            result.getPromptTemplateVersion(), result.getAspectRatio(), result.getResolution()));
    }

    public void verify(DesignRows.Version version, String snapshot) {
        if (version == null) invalid();
        String persistedHash = support.hash(support.decode(version.getResultSnapshot(), ResultSnapshot.class));
        if (!version.getSnapshotHash().equals(DesignSupport.digest(snapshot)) || !version.getSnapshotHash().equals(persistedHash)) invalid();
    }

    private static void invalid() { throw new NailBusinessException(NailErrorCode.CREATION_RESULT_INTEGRITY_FAILED); }
}
