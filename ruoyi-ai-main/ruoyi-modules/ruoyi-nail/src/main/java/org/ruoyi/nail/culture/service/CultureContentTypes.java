package org.ruoyi.nail.culture.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.ruoyi.nail.culture.domain.LicenseTerms;
import java.util.List;

public final class CultureContentTypes {
    private CultureContentTypes() { }
    public enum AssetKind { IMAGE, LICENSE_FILE }
    public enum State { DRAFT, REVIEW, PUBLISHED, REJECTED, RETIRED }
    public enum Decision { APPROVE, REJECT }
    public record ElementInput(@NotNull @Positive Long ipId,
        @NotBlank @Pattern(regexp="[A-Za-z0-9_-]{1,64}") String code) { }
    public record Story(@NotBlank @Size(max=120) String title, @NotBlank @Size(max=10000) String body,
        @NotBlank @Size(max=1000) String sourceReference, @NotBlank @Size(max=1000) String attribution) { }
    public record RevisionInput(@NotBlank @Size(max=120) String name, @NotBlank @Size(max=2000) String description,
        @NotBlank @Size(max=2000) String craftNotes, @NotNull @Positive Long licenseId,
        @NotNull @Positive Long assetId, @NotNull @Positive Long evidenceAssetId,
        @NotBlank @Pattern(regexp="[A-Z]{2}(-[A-Z0-9]{1,6})?") String region,
        @NotNull LicenseTerms.Channel channel, @NotNull @Valid Story story) { }
    public record Review(@Min(0) int version, @NotNull Decision decision, @NotBlank @Size(max=500) String reason) { }
    public record VersionCommand(@Min(0) int version, @NotBlank @Size(max=500) String reason) { }
    public record AssetReview(@NotNull Decision decision, @NotBlank @Size(max=500) String reason) { }
    public record ElementView(String id, String ipId, String code) { }
    public record RevisionView(String id, String elementId, int revision, int version, State state,
        RevisionInput content, String contentHash, String reviewReason) { }
    public record AssetView(String id, String ipId, AssetKind kind, String sha256, int bytes,
        String mimeType, String status, String reviewReason) { }
    /** Public projection deliberately omits contracts, original assets, editor IDs and object keys. */
    public record PublicCard(String id, String elementId, String name, String description,
        Story story, String contentHash) { }
    public record CatalogPage(List<PublicCard> items, String nextAfterId) { }
}
