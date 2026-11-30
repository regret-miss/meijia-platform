package org.ruoyi.nail.measure;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Data;
import org.ruoyi.nail.handprofile.HandProfileTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 测量任务链的对外词汇表（方案 §5.2/§5.3）。ID 为字符串，口径与 experience 一致。
 *
 * <p>AI 结果永远 advisory：{@code result_json} 只是建议值，必须经 {@code confirm}
 * 人工确认才进入确认态；本域不做任何订单写入（§5.3 业务红线）。
 */
public final class MeasureTypes {
    private MeasureTypes() {}

    /**
     * 测量模式（§5.2）。FAST 的毫米换算走端侧身体比例（P1，§5.5），后端只产出几何；
     * HIGH_PRECISION 的 A4 四角自动标定属后续增强，未提供 calibration 时与 MANUAL
     * 共用"用户拖线标定"管线，返回 needsCalibration 提示。
     */
    public enum Mode { HIGH_PRECISION, MANUAL, FAST }
    public enum Status { QUEUED, RUNNING, DONE, FAILED_FINAL;
        public boolean terminal() { return this == DONE || this == FAILED_FINAL; }
    }

    /**
     * 用户在照片上拖出的已知长度线段（后端是 pixelsPerMM 的唯一来源，§5.3 红线）。
     * 坐标为应用 EXIF 方向后的原图像素坐标（与后端 readImage 的输出同一坐标系）。
     */
    public record Calibration(@NotNull @Positive double x1, @NotNull @Positive double y1,
                              @NotNull @Positive double x2, @NotNull @Positive double y2,
                              @NotNull @DecimalMin("1") @DecimalMax("300") double knownMm) {}

    public record Create(@NotNull @Positive Long photoId, @NotNull Mode mode, @Valid Calibration calibration) {}

    /** 确认输入：甲面枚举直接复用手部档案域的 Finger，保证与下单尺寸快照同源。 */
    public record SizeInput(@NotNull HandProfileTypes.Finger finger,
                            @NotNull @DecimalMin("1") @DecimalMax("50") @Digits(integer = 2, fraction = 2) BigDecimal widthMm,
                            @NotNull @DecimalMin("1") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal lengthMm) {}

    public record Confirm(@NotBlank @Size(max = 36) String taskId,
                          @NotEmpty @Size(max = 10) List<@Valid SizeInput> sizes) {}

    public record Owner(String tenantId, Long consumerId, long sessionEpoch) {}

    @Data
    public static class Task {
        private String id, tenantId, requestId, requestHash, configJson, resultJson, confirmedJson, errorCode;
        private Long consumerId, photoId;
        private Mode mode;
        private Status status;
        private int version, progress, retryCount;
        private LocalDateTime confirmedAt, startedAt, updatedAt;
    }

    /** 单枚检出的投影（result_json.nails[]）。mask 是框内 64×64 位图，客户端按 box 缩放回去。 */
    public record NailView(int index, double score, List<Double> box,
                           double widthPx, double lengthPx, double angleDeg,
                           Double widthMm, Double lengthMm,
                           int maskWidth, int maskHeight, String maskBits, long maskAreaPx) {}

    public record ResultView(int imageWidth, int imageHeight, Double pixelsPerMm,
                             boolean needsCalibration, List<String> flags, List<NailView> nails) {}

    public record TaskView(String taskId, Long photoId, Mode mode, Status status, int progress,
                           String resultJson, String confirmedJson, LocalDateTime confirmedAt,
                           boolean canRetry, String message, LocalDateTime createdAt) {}

    /** §5.4 防作弊口径的单甲宽合理区间，检出越界只打标不拒绝（advisory）。 */
    public static final double NAIL_WIDTH_MIN_MM = 8, NAIL_WIDTH_MAX_MM = 20;
}
