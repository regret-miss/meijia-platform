package org.ruoyi.nail.creation.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.ruoyi.nail.creation.domain.enums.CreationTaskType;
import org.ruoyi.nail.creation.domain.enums.CreativeMode;

@Data
public class CreateCreationTaskRequest {

    @NotNull(message = "请选择生成模式")
    private CreationTaskType taskType;

    @NotBlank(message = "请输入创作描述")
    @Size(min = 2, max = 1000, message = "创作描述长度需为2到1000个字符")
    private String prompt;

    @NotBlank(message = "请输入任务标题")
    @Size(max = 160, message = "任务标题不能超过160个字符")
    private String title;

    @Pattern(regexp = "1:1|16:9|9:16|4:3|3:4|3:2|2:3|21:9", message = "不支持的图片比例")
    private String aspectRatio = "1:1";

    @Pattern(regexp = "1\\.5K|2K|4K", message = "清晰度仅支持1.5K、2K或4K")
    private String resolution = "2K";

    @Min(value = 1, message = "至少生成1张")
    @Max(value = 2, message = "试点阶段一次最多生成2张")
    private Integer outputCount = 1;

    private Long referenceAssetId;
    private Long styleReferenceId;

    @Min(value = 1, message = "随机种子必须为正整数")
    private Long seed;

    @NotNull(message = "请选择呈现方式")
    private CreativeMode creativeMode = CreativeMode.DESIGN_BOARD;

    @Pattern(regexp = "SHORT_ALMOND|SHORT_SQUOVAL|ALMOND|SQUARE|COFFIN|ROUND|STILETTO|LIPSTICK", message = "不支持的甲型")
    private String nailShape = "SHORT_ALMOND";

    @Pattern(regexp = "VELVET_CAT_EYE|JELLY|CHROME|MICRO_FRENCH|AURA|SCULPTED_GEL|GLOSSY_GEL|FRENCH_TIP|MILK_BATH|OMBRE|GLITTER|PEARL", message = "不支持的材质工艺")
    private String finish = "GLOSSY_GEL";

    @Pattern(regexp = "QUIET_LUXURY|KOREAN_CLEAR|RUNWAY|FUTURISTIC|ROMANTIC|SWEET_COOL|MINIMALIST|Y2K|COQUETTE|OLD_MONEY|DOPAMINE|MORANDI", message = "不支持的设计风格")
    private String designStyle = "QUIET_LUXURY";

    @Pattern(regexp = "UNIFIED|TWO_ACCENTS|MICRO_FRENCH_LAYOUT|MISMATCHED", message = "不支持的甲面排版")
    private String layoutStyle = "TWO_ACCENTS";

    @Pattern(regexp = "ROSE_VELVET|SEA_GLASS|BUTTER_MICRO_FRENCH|MIXED_METAL|AURORA_MAGNETIC|KOREAN_SYRUP|JADE_CAT_EYE|MINT_FRENCH|LACE_NAILS|REVERSE_FRENCH|LEOPARD_PRINT|METALLIC_FRENCH|MILKY_WHITE|SUNSET_OMBRE|CUSTOM", message = "不支持的趋势预设")
    private String trendPreset = "CUSTOM";

    @Pattern(regexp = "REINTERPRET|KEEP_PALETTE|KEEP_LAYOUT|KEEP_TEXTURE", message = "不支持的参考图改款方式")
    private String referenceStrategy = "REINTERPRET";

    @Size(max = 120, message = "配色描述不能超过120个字符")
    private String colorPalette = "";
}
