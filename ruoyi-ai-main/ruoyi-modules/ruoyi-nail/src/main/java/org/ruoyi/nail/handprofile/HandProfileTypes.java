package org.ruoyi.nail.handprofile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;

public final class HandProfileTypes {
    private HandProfileTypes() { }
    public enum Side { LEFT, RIGHT }
    public enum Finger { LEFT_THUMB, LEFT_INDEX, LEFT_MIDDLE, LEFT_RING, LEFT_LITTLE, RIGHT_THUMB, RIGHT_INDEX, RIGHT_MIDDLE, RIGHT_RING, RIGHT_LITTLE }
    public enum CalibrationResult { PASS, RETAKE_PHOTO, REMEASURE }
    /** 测量来源：KIT=用户自测套件，STORE=门店技师测量。对应 nail_hand_measurement.source。 */
    public enum MeasurementSource { KIT, STORE }
    public record Size(@NotNull Finger finger,
        @NotNull @DecimalMin("1") @DecimalMax("50") @Digits(integer=2,fraction=2) BigDecimal widthMm,
        @NotNull @DecimalMin("1") @DecimalMax("100") @Digits(integer=3,fraction=2) BigDecimal lengthMm) { }
    public record MeasurementInput(@Min(0) int version, @NotNull MeasurementSource source,
        @NotNull @jakarta.validation.constraints.Size(min=10,max=10) List<@Valid Size> sizes) { }
    public record VersionCommand(@Min(0) int version) { }
    public record CalibrationInput(@Min(0) int version, @NotNull Long measurementId,
        @NotNull CalibrationResult result, @NotBlank @jakarta.validation.constraints.Size(max=1000) String notes) { }
    public record PhotoView(String id, Side side, String sha256, int bytes, int width, int height, String qualityHint) { }
    public record ProfileView(String id, String status, int version, String measurementId, List<Size> sizes,
        String candidateVersionId, String confirmedVersionId, List<PhotoView> photos) { }
    public record Snapshot(String profileId, String measurementId, String calibrationId, String source, List<Size> sizes, List<String> photoIds) { }
    public record VersionView(String id, int revision, boolean confirmed, String snapshotHash, Snapshot snapshot) { }
}