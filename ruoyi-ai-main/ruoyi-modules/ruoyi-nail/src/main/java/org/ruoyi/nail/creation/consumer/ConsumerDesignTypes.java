package org.ruoyi.nail.creation.consumer;

import jakarta.validation.constraints.*;
import org.ruoyi.nail.creation.domain.enums.*;

public final class ConsumerDesignTypes {
    private ConsumerDesignTypes() { }
    public enum Finish { VELVET_CAT_EYE, JELLY, CHROME, MICRO_FRENCH, AURA, SCULPTED_GEL, GLOSSY_GEL, FRENCH_TIP, MILK_BATH, OMBRE, GLITTER, PEARL }
    public enum DesignStyle { QUIET_LUXURY, KOREAN_CLEAR, RUNWAY, FUTURISTIC, ROMANTIC, SWEET_COOL, MINIMALIST, Y2K, COQUETTE, OLD_MONEY, DOPAMINE, MORANDI }
    public enum Palette {
        JADE("玉绿、米白"), INDIGO("靛蓝、银白"), VERMILION("朱红、金色"), NEUTRAL("裸色、奶白");
        private final String label;
        Palette(String label) { this.label = label; }
        public String label() { return label; }
    }
    public record Create(@NotNull @Positive Long handProfileVersionId, @Positive Long cultureElementVersionId,
        @NotBlank @Size(min=2,max=1000) String prompt, @NotNull CreativeMode creativeMode,
        @NotBlank @Pattern(regexp="SHORT_ALMOND|SHORT_SQUOVAL|ALMOND|SQUARE|COFFIN|ROUND|STILETTO|LIPSTICK") String nailShape,
        @NotBlank @Pattern(regexp="1:1|16:9|9:16|4:3|3:4|3:2|2:3|21:9") String aspectRatio,
        @NotBlank @Pattern(regexp="1\\.5K|2K|4K") String resolution,
        Finish finish, DesignStyle designStyle, Palette palette) {
    }
    public record Command(@Min(0) int version) { }
    public record Revision(@Min(0) int version, @NotNull @jakarta.validation.Valid Create input,
                           @NotBlank @Size(max=500) String reason) { }
    public record SessionView(String id, String status, int version, String prompt, Long handProfileVersionId,
                              Long cultureElementVersionId, Long taskId, String taskStatus,
                              String failureHint, java.util.List<Candidate> candidates,
                              int attemptsRemaining, java.util.List<TaskView> history) { }
    /** 轻量列表项：列表只展示最新任务状态，详情走 GET /{id}。 */
    public record SessionListItem(String id, String status, Long taskId, String taskStatus,
                                  Long confirmedVersionId, String prompt, java.time.LocalDateTime updateTime) { }
    public record TaskView(String sessionId, String taskId, int attemptNumber, boolean current,
                           String status, String prompt, String reason, Long handProfileVersionId,
                           Long cultureElementVersionId, String failureHint, java.util.List<Candidate> candidates,
                           String handoffState, String handoffReason) { }
    public record Candidate(String id, int version, String cultureReview, String craftReview,
                            boolean confirmable, boolean confirmed, String previewUrl, String availability) { }
    public enum ReviewKind { CULTURE, CRAFT }
    public enum Decision { APPROVE, REJECT }
    public record Review(@Min(0) int version, @NotNull Decision decision, @NotBlank @Size(max=500) String reason) { }
}
