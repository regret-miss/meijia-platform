package org.ruoyi.nail.culture.domain;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.Set;

/** Explicit scopes; CN applies to all domestic regions, otherwise use ISO country/subdivision codes. */
public record LicenseTerms(
    @NotBlank @Size(max = 160) String contractReference,
    @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String evidenceSha256,
    @NotNull Instant validFrom, @NotNull Instant validUntil,
    boolean allowSale, boolean allowAiAdaptation, boolean allowTraining, boolean allowCrossBorder,
    @NotBlank @Size(max = 1000) String attributionRule,
    @Min(0) @Max(10000) int royaltyBasisPoints,
    @NotEmpty @Size(max = 100) Set<@NotBlank @Pattern(regexp = "[A-Z]{2}(-[A-Z0-9]{1,6})?") String> regions,
    @NotEmpty @Size(max = 20) Set<@NotNull Channel> channels) {
    public enum Channel { H5, WECHAT_MINI, STORE }
    public enum Purpose { DISPLAY, SELL, AI_ADAPT, TRAIN }
    public enum Subject { ELEMENT, DESIGN, ORDER, TRAINING_TASK }
}
